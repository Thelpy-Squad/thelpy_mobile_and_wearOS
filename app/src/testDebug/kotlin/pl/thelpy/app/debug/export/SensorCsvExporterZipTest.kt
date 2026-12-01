package pl.thelpy.app.debug.export

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.debug.model.modelVerdict
import pl.thelpy.core.data.repository.RawSensorSamples
import pl.thelpy.core.model.BatterySample
import pl.thelpy.core.model.IbiSample
import pl.thelpy.core.model.Moment
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.RawWatchFile
import pl.thelpy.core.model.SensorWindow
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import pl.thelpy.core.testing.fakes.repository.FakeArousalTestRepository
import pl.thelpy.core.testing.fakes.repository.FakeMomentRepository
import pl.thelpy.core.testing.fakes.repository.FakeSensorRepository
import pl.thelpy.core.testing.jvm.TestClock
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Collections
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/** Arousal test on (zip export): the entries, headers and cell formats of `docs/test-export-format.md`. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
internal class SensorCsvExporterZipTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val repository = FakeSensorRepository()
    private val clock = TestClock()
    private val arousalTest = FakeArousalTestRepository(enabled = true)
    private val moments = FakeMomentRepository(clock)
    private val exportDirectory = DebugExportFileProvider.exportDirectory(context)
    private val rawDirectory = File(context.filesDir, "arousal-raw")

    private val fileId = "0f6c1a2b-3c4d-4e5f-8a9b-0c1d2e3f4a5b"
    private val missingId = "1a7d2b3c-4d5e-4f60-9b0c-1d2e3f4a5b6c"
    private val rawContent = "stream,ts,v0,v1,v2,v3,v4,v5,v6,v7,v8,v9,v10,v11,v12,v13,v14,v15\nacc,1,0.1\n"

    @Test
    fun zipHoldsTheDocumentedEntriesAndNothingElse() =
        runTest {
            seedAll()

            val export = requireNotNull(exporter().export())

            assertEquals(listOf(zipFile().name), export.files.map { it.fileName })
            assertEquals("application/zip", export.mimeType)
            assertEquals(
                listOf(
                    "manifest.csv",
                    "sensor_windows.csv",
                    "ibi.csv",
                    "eda.csv",
                    "motion.csv",
                    "moments.csv",
                    "survey_responses.csv",
                    "phone_battery.csv",
                    "raw_files.csv",
                    "model_verdicts.csv",
                    rawEntry(),
                ),
                entries().map { it.name },
            )
        }

    @Test
    fun modelVerdictsAreWrittenWithTheirFlags() =
        runTest {
            seedAll()
            val step = clock.instant().minusSeconds(900).truncatedTo(ChronoUnit.MINUTES)
            arousalTest.verdicts.value =
                mapOf(
                    step to modelVerdict(step, fired = true).copy(hrBpm = 72.4),
                    step.plusSeconds(30) to modelVerdict(step.plusSeconds(30), onWrist = false),
                )
            exporter().export()

            assertEquals(ArousalCsv.MODEL_VERDICTS_HEADER, firstLine("model_verdicts.csv"))
            val written = rows("model_verdicts.csv")
            assertEquals(2, written.size)
            assertEquals(step.toString(), written[0][0])
            assertEquals("true", written[0][2]) // fired
            assertEquals("true", written[0][4]) // on_wrist
            assertEquals("false", written[1][4]) // off the wrist, still written
            assertEquals("72.4", written[0].last()) // hr_bpm
            assertEquals("", written[1].last()) // no heart rate
        }

    @Test
    fun headersMatchTheFormatDocument() =
        runTest {
            seedAll()
            exporter().export()

            assertEquals("exported_at,app_version,branch_flag,install_at,raw_retention_days", firstLine("manifest.csv"))
            assertEquals(SensorWindowCsv.HEADER, firstLine("sensor_windows.csv"))
            assertEquals("ts,ibi_ms,status", firstLine("ibi.csv"))
            assertEquals("ts,value", firstLine("eda.csv"))
            assertEquals("ts,variance", firstLine("motion.csv"))
            assertEquals("id,started_at,source,status,detector_version", firstLine("moments.csv"))
            assertEquals(
                "id,trigger,moment_id,scheduled_at,prompted_at,answered_at,updated_at,arousal,valence",
                firstLine("survey_responses.csv"),
            )
            assertEquals("ts,level,charging", firstLine("phone_battery.csv"))
            assertEquals("file_id,window_start,received_at,source_node,bytes,path", firstLine("raw_files.csv"))
        }

    @Test
    fun cellsFollowTheFormat_isoInstantsBooleansAndEmptyNulls() =
        runTest {
            seedAll()
            exporter().export()

            val manifest = rows("manifest.csv").single()
            assertEquals("true", manifest[2])
            assertEquals("30", manifest[4])
            assertTrue(manifest[0].matches(ISO_MILLIS))

            val unanswered = rows("survey_responses.csv").single { it[0] == "random-2026-03-02-0" }
            assertEquals("", unanswered[2]) // moment_id is empty for RANDOM
            assertEquals("", unanswered[5]) // answered_at is empty when nothing was answered
            assertEquals("", unanswered[7]) // arousal is empty for null
            assertEquals("", unanswered[8]) // valence is empty for null
            val answered = rows("survey_responses.csv").single { it[0] == "random-2026-03-02-1" }
            assertTrue(answered[5].matches(ISO_MILLIS))
            assertEquals("40", answered[7])
            assertEquals("60", answered[8])
            assertTrue(answered[3].matches(ISO_MILLIS))

            val battery = rows("phone_battery.csv").single()
            assertEquals("80", battery[1])
            assertEquals("true", battery[2])
        }

    @Test
    fun rawEntryIsStoredAndByteIdenticalToTheFile() =
        runTest {
            seedAll()
            exporter().export()

            val zip = zipFile()
            val entry = ZipFile(zip).use { it.getEntry(rawEntry()) }
            assertEquals(ZipEntry.STORED, entry.method)
            val stored = File(rawDirectory, "${windowStart().toEpochMilli()}_$fileId.csv.gz").readBytes()
            assertArrayEquals(stored, ZipFile(zip).use { it.getInputStream(entry).readBytes() })
            assertEquals(stored.size.toLong(), entry.size)
        }

    @Test
    fun missingRawFileIsListedWithoutAnEntry() =
        runTest {
            seedAll()
            exporter().export()

            val row = rows("raw_files.csv").single { it[0] == missingId }
            assertEquals("1234", row[4])
            assertEquals("", row[5])
            assertFalse(entries().any { it.name.contains(missingId) })
        }

    @Test
    fun privateMomentTextIsNotExported() =
        runTest {
            seedAll()
            exporter().export()

            assertFalse(text("moments.csv").contains(PRIVATE_TEXT))
            assertTrue(rows("moments.csv").single().contains("WATCH"))
        }

    @Test
    fun nothingToExportWritesNoZip() =
        runTest {
            assertNull(exporter().export())
            assertTrue(exportDirectory.listFiles().isNullOrEmpty())
        }

    private fun TestScope.exporter() =
        SensorCsvExporter(context, repository, arousalTest, moments, clock, StandardTestDispatcher(testScheduler))

    private fun windowStart(): Instant = clock.instant().minus(Duration.ofHours(2)).truncatedTo(ChronoUnit.MINUTES)

    private fun rawEntry(): String = "raw/${windowStart().toEpochMilli()}_$fileId.csv.gz"

    private fun seedAll() {
        val now = clock.instant()
        repository.windowsFlow.value = listOf(SensorWindow(now.minusSeconds(3600), 37.2, 74.9, 2.0, 0.02, valid = true))
        repository.rawSamples =
            RawSensorSamples(
                ibi = listOf(IbiSample(now.minusSeconds(60), 812, 0)),
                eda = emptyList(),
                motion = emptyList(),
            )
        moments.momentsFlow.value =
            listOf(
                Moment(
                    id = "moment-1",
                    startedAt = now.minusSeconds(1800),
                    source = MomentSource.WATCH,
                    status = MomentStatus.DESCRIBED,
                    description = PRIVATE_TEXT,
                    feelings = setOf("radość"),
                    takeToSession = false,
                    detectorVersion = "naive-1",
                ),
            )
        arousalTest.responses.value =
            mapOf(
                "random-2026-03-02-0" to
                    SurveyResponse(
                        id = "random-2026-03-02-0",
                        trigger = SurveyTrigger.RANDOM,
                        momentId = null,
                        scheduledAt = now.minusSeconds(7200),
                        promptedAt = now.minusSeconds(7200),
                        answeredAt = null,
                        updatedAt = null,
                        arousal = null,
                        valence = null,
                    ),
                "random-2026-03-02-1" to
                    SurveyResponse(
                        id = "random-2026-03-02-1",
                        trigger = SurveyTrigger.RANDOM,
                        momentId = null,
                        scheduledAt = now.minusSeconds(3600),
                        promptedAt = now.minusSeconds(3600),
                        answeredAt = now.minusSeconds(3500),
                        updatedAt = now.minusSeconds(3500),
                        arousal = 40,
                        valence = 60,
                    ),
            )
        arousalTest.batteries += BatterySample(now.minusSeconds(120), 80, charging = true)
        val stored = File(rawDirectory, "${windowStart().toEpochMilli()}_$fileId.csv.gz")
        stored.parentFile?.mkdirs()
        stored.writeBytes(gzip(rawContent))
        arousalTest.rawFiles +=
            listOf(
                RawWatchFile(fileId, windowStart(), now, "node-a", stored.length(), stored.absolutePath),
                RawWatchFile(missingId, windowStart().minusSeconds(60), now, "node-a", 1234, "/no/such/file.csv.gz"),
            )
    }

    private fun gzip(text: String): ByteArray =
        ByteArrayOutputStream()
            .also { out -> GZIPOutputStream(out).use { it.write(text.encodeToByteArray()) } }
            .toByteArray()

    private fun zipFile(): File = exportDirectory.listFiles().orEmpty().single { it.name.endsWith(".zip") }

    private fun entries(): List<ZipEntry> = ZipFile(zipFile()).use { zip -> Collections.list(zip.entries()) }

    private fun text(name: String): String =
        ZipFile(zipFile()).use { zip ->
            zip.getInputStream(zip.getEntry(name)).bufferedReader().readText()
        }

    private fun firstLine(name: String): String = text(name).lineSequence().first()

    private fun rows(name: String): List<List<String>> =
        text(name)
            .lines()
            .drop(1)
            .filter { it.isNotEmpty() }
            .map { it.split(",") }

    private companion object {
        const val PRIVATE_TEXT = "prywatny opis"

        /** `Instant.toString` of a millisecond-truncated instant: the fraction is left out when it is zero. */
        val ISO_MILLIS = Regex("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d{3})?Z")
    }
}
