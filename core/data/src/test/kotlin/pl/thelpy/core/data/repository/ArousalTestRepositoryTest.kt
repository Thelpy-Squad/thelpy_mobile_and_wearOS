package pl.thelpy.core.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.database.model.MomentEntity
import pl.thelpy.core.database.model.RawWatchFileEntity
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.BatterySample
import pl.thelpy.core.model.Consents
import pl.thelpy.core.model.MomentSource
import pl.thelpy.core.model.MomentStatus
import pl.thelpy.core.model.RawWatchFileTotals
import pl.thelpy.core.model.SurveyResponse
import pl.thelpy.core.model.SurveyTrigger
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import java.io.File
import java.time.Duration
import java.time.Instant

/** The arousal test's rows, rules and battery log on the in-memory database (the clock starts at 2026-03-02 09:00). */
class ArousalTestRepositoryTest : DataTest() {
    private val start = Instant.parse("2026-03-02T13:00:00Z")
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val repo by lazy { LocalArousalTestRepository(context, db, true, clock, io) }

    /** The store the eraser uses: the same files directory and index, with the consent on. */
    private fun rawStore() =
        RawWatchFileStore(
            context = context,
            database = db,
            isEnabled = true,
            settingsRepository = FakeSettingsRepository(AppSettings(consents = Consents(sensorData = true))),
            phoneBatteryLog = PhoneBatteryLog(context, repo, io),
            clock = clock,
            ioDispatcher = io,
        )

    private suspend fun moment(
        id: String,
        source: MomentSource,
    ) {
        db.momentDao().save(
            MomentEntity(
                id = id,
                startedAt = start,
                source = source,
                status = MomentStatus.TO_DESCRIBE,
                description = null,
                takeToSession = false,
                detectorVersion = null,
            ),
            emptySet(),
        )
    }

    private suspend fun assertRejected(block: suspend () -> Unit) {
        try {
            block()
            fail("expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }

    @Test
    fun randomPrompt_isStoredOnce_andTheFirstAnswerKeepsItsTime() =
        runTest {
            val id = repo.onRandomPrompted("random-2026-03-02-0", start)
            val prompted = clock.instant()
            assertEquals(
                SurveyResponse(id, SurveyTrigger.RANDOM, null, start, prompted, null, null, null, null),
                repo.observeResponse(id).first(),
            )

            clock.advanceBy(Duration.ofMinutes(2))
            repo.answer(id, arousal = 40, valence = 60)
            val answered = clock.instant()
            clock.advanceBy(Duration.ofMinutes(3))
            repo.answer(id, arousal = 70, valence = 20)

            assertEquals(
                SurveyResponse(id, SurveyTrigger.RANDOM, null, start, prompted, answered, clock.instant(), 70, 20),
                repo.observeResponse(id).first(),
            )
            // A second prompt for the same row changes nothing.
            repo.onRandomPrompted(id, start.plusSeconds(1))
            assertEquals(prompted, repo.observeResponse(id).first()?.promptedAt)
            assertEquals(1, repo.allResponses().size)
        }

    @Test
    fun answerToAMissingRandomRow_createsNothing() =
        runTest {
            repo.answer("random-2026-03-02-9", arousal = 10, valence = 10)
            assertTrue(repo.allResponses().isEmpty())
        }

    @Test
    fun alertPrompt_isAnAlertRow_andTheMomentAnswerKeepsThatTrigger() =
        runTest {
            moment("m-watch", MomentSource.WATCH)
            repo.onAlertPrompted("m-watch", start)

            val row = requireNotNull(repo.responseForMoment("m-watch"))
            assertEquals("moment-m-watch", row.id)
            assertEquals(SurveyTrigger.ALERT, row.trigger)
            assertEquals(start, row.scheduledAt)
            assertEquals(clock.instant(), row.promptedAt)
            assertNull(row.answeredAt)

            repo.answerForMoment("m-watch", arousal = 55, valence = 45)
            val answered = requireNotNull(repo.responseForMoment("m-watch"))
            assertEquals(SurveyTrigger.ALERT, answered.trigger)
            assertEquals(55, answered.arousal)
            assertEquals(45, answered.valence)
            assertEquals(clock.instant(), answered.answeredAt)
        }

    @Test
    fun aMomentWithoutAPrompt_isManual_withTheMomentsStartAndNoPromptTime() =
        runTest {
            moment("m-manual", MomentSource.MANUAL)
            repo.answerForMoment("m-manual", arousal = 10, valence = 90)

            assertEquals(
                SurveyResponse(
                    id = "moment-m-manual",
                    trigger = SurveyTrigger.MANUAL,
                    momentId = "m-manual",
                    scheduledAt = start,
                    promptedAt = null,
                    answeredAt = clock.instant(),
                    updatedAt = clock.instant(),
                    arousal = 10,
                    valence = 90,
                ),
                repo.responseForMoment("m-manual"),
            )
        }

    @Test
    fun slidersTakeZeroToHundred_andNothingElse() =
        runTest {
            val id = repo.onRandomPrompted("random-2026-03-02-1", start)
            repo.answer(id, arousal = 0, valence = 100)
            assertEquals(0 to 100, repo.observeResponse(id).first()?.let { it.arousal to it.valence })
            assertRejected { repo.answer(id, arousal = -1, valence = 50) }
            assertRejected { repo.answer(id, arousal = 50, valence = 101) }
            moment("m-range", MomentSource.MANUAL)
            assertRejected { repo.answerForMoment("m-range", arousal = 101, valence = 0) }
        }

    @Test
    fun batteryIsStoredOnChange_andAtMostOncePerMinuteOtherwise() =
        runTest {
            // Readings are keyed by their millisecond, so each stored one gets its own instant.
            repo.recordBattery(80, charging = false)
            clock.advanceBy(Duration.ofSeconds(30))
            repo.recordBattery(80, charging = false) // 30 s later, same level: skipped
            clock.advanceBy(Duration.ofSeconds(30))
            repo.recordBattery(80, charging = false) // a minute later: stored
            clock.advanceBy(Duration.ofSeconds(1))
            repo.recordBattery(79, charging = false) // level changed: stored
            clock.advanceBy(Duration.ofSeconds(1))
            repo.recordBattery(79, charging = true) // charging changed: stored

            assertEquals(
                listOf(80 to false, 80 to false, 79 to false, 79 to true),
                repo.batteryBetween(Instant.EPOCH, clock.instant().plusSeconds(1)).map { it.level to it.charging },
            )
        }

    @Test
    fun batteryLevelOutsideZeroToHundred_isRejected() =
        runTest {
            assertRejected { repo.recordBattery(101, charging = false) }
            assertRejected { repo.recordBattery(-1, charging = true) }
        }

    @Test
    fun shouldStoreBattery_firstChangeOrAMinuteLater() {
        val latest = BatterySample(start, 80, false)
        assertTrue(shouldStoreBattery(null, start, 80, false))
        assertFalse(shouldStoreBattery(latest, start.plusSeconds(59), 80, false))
        assertTrue(shouldStoreBattery(latest, start.plusSeconds(60), 80, false))
        assertTrue(shouldStoreBattery(latest, start.plusSeconds(1), 79, false))
        assertTrue(shouldStoreBattery(latest, start.plusSeconds(1), 80, true))
    }

    @Test
    fun disabled_writesNothing() =
        runTest {
            val off = LocalArousalTestRepository(context, db, false, clock, io)
            moment("m-off", MomentSource.WATCH)
            off.onAlertPrompted("m-off", start)
            off.onRandomPrompted("random-off", start)
            off.answerForMoment("m-off", 1, 2)
            off.answer("random-off", 1, 2)
            off.recordBattery(50, charging = false)

            assertTrue(off.allResponses().isEmpty())
            assertTrue(off.batteryBetween(Instant.EPOCH, start.plusSeconds(1)).isEmpty())
            assertEquals(0, off.deleteDataBefore(start))
        }

    @Test
    fun deleteDataBefore_removesOldBatteryAndRawFilesWithTheirFiles_butKeepsSurveys() =
        runTest {
            val oldFile = java.io.File.createTempFile("raw-old", ".csv.gz")
            val newFile = java.io.File.createTempFile("raw-new", ".csv.gz")
            val oldStart = start.minus(Duration.ofDays(31))
            db.rawWatchFileDao().insert(
                RawWatchFileEntity("old", oldStart, oldStart, "node", 1, oldFile.path),
            )
            db.rawWatchFileDao().insert(
                RawWatchFileEntity("new", start, start, "node", 1, newFile.path),
            )
            repo.recordBattery(70, charging = false)
            clock.setTo(start.plus(Duration.ofDays(1)))
            repo.recordBattery(71, charging = false)
            repo.onRandomPrompted("random-kept", start)

            // The old file is gone from disk, the new one stays. The old battery reading is deleted too.
            val deleted = repo.deleteDataBefore(start)
            assertEquals(2, deleted)
            assertFalse(oldFile.exists())
            assertTrue(newFile.exists())
            assertEquals(listOf(71), repo.batteryBetween(Instant.EPOCH, start.plusSeconds(90000)).map { it.level })
            assertEquals(listOf("new"), repo.rawFilesBetween(Instant.EPOCH, start.plusSeconds(1)).map { it.fileId })
            assertEquals(listOf("random-kept"), repo.allResponses().map { it.id })
            newFile.delete()
        }

    @Test
    fun eraseAll_wipesTheArousalTables() =
        runTest {
            moment("m-erase", MomentSource.WATCH)
            repo.onAlertPrompted("m-erase", start)
            repo.recordBattery(60, charging = true)
            db.clearAllTables()

            assertTrue(repo.allResponses().isEmpty())
            assertTrue(repo.batteryBetween(Instant.EPOCH, start.plusSeconds(1)).isEmpty())
        }

    @Test
    fun deleteAll_removesTheRawFilesFromDisk() =
        runTest {
            val file = java.io.File.createTempFile("raw-erase", ".csv.gz")
            db.rawWatchFileDao().insert(RawWatchFileEntity("erase", start, start, "node", 1, file.path))

            ArousalTestFileEraser(rawStore()).erase()

            assertFalse(file.exists())
        }

    @Test
    fun deleteAll_removesOrphanRawFilesToo() =
        runTest {
            val dir =
                File(context.filesDir, RawWatchFileStore.DIR_NAME).apply {
                    deleteRecursively()
                    mkdirs()
                }
            val indexed = File(dir, "indexed.csv.gz").apply { writeText("raw") }
            val orphan = File(dir, "orphan.csv.gz").apply { writeText("raw") }
            db.rawWatchFileDao().insert(RawWatchFileEntity("indexed", start, start, "node", 3, indexed.path))

            ArousalTestFileEraser(rawStore()).erase()

            assertFalse(indexed.exists())
            assertFalse(orphan.exists())
            assertFalse(dir.exists())
        }

    private fun rawFile(
        dir: File,
        name: String,
        lastModified: Long,
    ): File =
        File(dir, name).also {
            it.writeText("raw")
            it.setLastModified(lastModified)
        }

    @Test
    fun retention_sweepsOldOrphanAndPartFiles_andKeepsIndexedAndYoungOnes() =
        runTest {
            val dir =
                File(context.filesDir, RawWatchFileStore.DIR_NAME).apply {
                    deleteRecursively()
                    mkdirs()
                }
            val old = clock.millis() - Duration.ofHours(2).toMillis()
            val young = clock.millis() - Duration.ofMinutes(10).toMillis()
            val oldOrphan = rawFile(dir, "1000_old.csv.gz", old)
            val oldPart = rawFile(dir, "2000_old.csv.gz.part", old)
            val youngOrphan = rawFile(dir, "3000_young.csv.gz", young)
            val indexed = rawFile(dir, "4000_indexed.csv.gz", old)
            db.rawWatchFileDao().insert(RawWatchFileEntity("indexed", start, start, "node", 3, indexed.absolutePath))

            // The indexed file is newer than the cutoff, so it stays; the young orphan may still be being stored.
            assertEquals(2, repo.deleteDataBefore(start.minus(Duration.ofDays(30))))

            assertFalse(oldOrphan.exists())
            assertFalse(oldPart.exists())
            assertTrue(youngOrphan.exists())
            assertTrue(indexed.exists())
            dir.deleteRecursively()
        }

    @Test
    fun observeRawFileTotals_countsTheRowsBytesAndNewestArrival_andIsEmptyWithoutRows() =
        runTest {
            val dao = db.rawWatchFileDao()
            repo.observeRawFileTotals().test {
                assertEquals(RawWatchFileTotals(0, 0, null), awaitItem())

                dao.insert(RawWatchFileEntity("a", start, start.plusSeconds(60), "node", 100, "/no/a"))
                assertEquals(RawWatchFileTotals(1, 100, start.plusSeconds(60)), awaitItem())

                dao.insert(RawWatchFileEntity("b", start.plusSeconds(120), start.plusSeconds(30), "node", 250, "/no/b"))
                assertEquals(RawWatchFileTotals(2, 350, start.plusSeconds(60)), awaitItem())

                // Retention by window start removes "a" only, the newest arrival; the newest one left is "b".
                dao.deleteBefore(start.plusSeconds(1))
                assertEquals(RawWatchFileTotals(1, 250, start.plusSeconds(30)), awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun observeLatestRawFiles_isNewestFirstByArrival_andTakesTheLimit() =
        runTest {
            // The window order differs from the arrival order: the newest arrival comes first.
            val dao = db.rawWatchFileDao()
            dao.insert(RawWatchFileEntity("w0", start, start.plusSeconds(300), "node", 1, "/no/w0"))
            dao.insert(RawWatchFileEntity("w1", start.plusSeconds(60), start.plusSeconds(100), "node", 1, "/no/w1"))
            dao.insert(RawWatchFileEntity("w2", start.plusSeconds(120), start.plusSeconds(200), "node", 1, "/no/w2"))

            assertEquals(listOf("w0", "w2"), repo.observeLatestRawFiles(2).first().map { it.fileId })
            assertEquals(listOf("w0", "w2", "w1"), repo.observeLatestRawFiles(10).first().map { it.fileId })
        }
}
