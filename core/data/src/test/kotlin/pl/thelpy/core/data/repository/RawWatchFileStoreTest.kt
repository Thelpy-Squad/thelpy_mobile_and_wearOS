package pl.thelpy.core.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.battery.PhoneBatteryLog
import pl.thelpy.core.model.AppSettings
import pl.thelpy.core.model.Consents
import pl.thelpy.core.testing.fakes.repository.FakeSettingsRepository
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream

/** The raw watch file store on the in-memory database and a temporary files directory (Robolectric). */
class RawWatchFileStoreTest : DataTest() {
    private val header = "stream,ts," + (0..15).joinToString(",") { "v$it" }
    private val content = "$header\nacc,1772437200000,0.1,0.2,9.8\n"
    private val fileId = UUID.fromString("0f6c1a2b-3c4d-4e5f-8a9b-0c1d2e3f4a5b")
    private val windowStart = Instant.parse("2026-03-02T08:00:00Z")
    private val settings = FakeSettingsRepository(AppSettings(consents = Consents(sensorData = true)))
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before
    fun clearFiles() {
        filesDir().deleteRecursively()
    }

    private fun store(enabled: Boolean = true): RawWatchFileStore {
        val arousalTest = LocalArousalTestRepository(context, db, settings, true, clock, io)
        return RawWatchFileStore(
            context = context,
            database = db,
            isEnabled = enabled,
            settingsRepository = settings,
            phoneBatteryLog = PhoneBatteryLog(context, arousalTest, io),
            clock = clock,
            ioDispatcher = io,
        )
    }

    private fun gzip(text: String): ByteArray =
        ByteArrayOutputStream()
            .also { out -> GZIPOutputStream(out).use { it.write(text.encodeToByteArray()) } }
            .toByteArray()

    private fun filesDir(): File = File(context.filesDir, "arousal-raw")

    private fun storedFiles(): List<String> =
        filesDir()
            .listFiles()
            ?.map { it.name }
            ?.sorted()
            .orEmpty()

    @Test
    fun validFile_isStoredUnderItsName_andIndexedOnce() =
        runTest {
            val bytes = gzip(content)

            assertTrue(store().storeRawFile(fileId, windowStart, "node-a", ByteArrayInputStream(bytes)))

            val name = "${windowStart.toEpochMilli()}_$fileId.csv.gz"
            assertEquals(listOf(name), storedFiles())
            assertArrayEquals(bytes, File(filesDir(), name).readBytes())
            val row = checkNotNull(db.rawWatchFileDao().get(fileId.toString()))
            assertEquals(windowStart, row.windowStart)
            assertEquals(clock.instant(), row.receivedAt)
            assertEquals("node-a", row.sourceNode)
            assertEquals(bytes.size.toLong(), row.bytes)
            assertEquals(File(filesDir(), name).absolutePath, row.path)
        }

    @Test
    fun duplicateFile_isHandledWithoutASecondRowOrCopy() =
        runTest {
            val bytes = gzip(content)
            val store = store()
            assertTrue(store.storeRawFile(fileId, windowStart, "node-a", ByteArrayInputStream(bytes)))

            assertTrue(store.storeRawFile(fileId, windowStart, "node-a", ByteArrayInputStream(gzip("other"))))

            assertEquals(1, db.rawWatchFileDao().count())
            assertEquals(1, storedFiles().size)
            assertArrayEquals(bytes, File(filesDir(), storedFiles().single()).readBytes())
        }

    @Test
    fun fileIsDiscardedUnread_whileTheSensorDataConsentIsOff() =
        runTest {
            settings.update { it.copy(consents = it.consents.copy(sensorData = false)) }

            assertTrue(store().storeRawFile(fileId, windowStart, "node-a", ByteArrayInputStream(gzip(content))))

            assertEquals(0, db.rawWatchFileDao().count())
            assertEquals(emptyList<String>(), storedFiles())
        }

    @Test
    fun corruptGzip_isRefused_andLeavesNoFileBehind() =
        runTest {
            val truncated = gzip(content).copyOf(10)

            assertFalse(store().storeRawFile(fileId, windowStart, "node-a", ByteArrayInputStream(truncated)))

            assertEquals(0, db.rawWatchFileDao().count())
            assertEquals(emptyList<String>(), storedFiles())
        }

    @Test
    fun wrongHeader_isRefused_andLeavesNoFileBehind() =
        runTest {
            val wrong = gzip("stream,ts,v0\nacc,1,2\n")

            assertFalse(store().storeRawFile(fileId, windowStart, "node-a", ByteArrayInputStream(wrong)))

            assertEquals(0, db.rawWatchFileDao().count())
            assertEquals(emptyList<String>(), storedFiles())
        }

    @Test
    fun emptyInput_isRefused() =
        runTest {
            assertFalse(store().storeRawFile(fileId, windowStart, "node-a", ByteArrayInputStream(ByteArray(0))))

            assertNull(db.rawWatchFileDao().get(fileId.toString()))
            assertEquals(emptyList<String>(), storedFiles())
        }

    @Test
    fun acceptsFollowsTheArousalTestFlag() {
        assertTrue(store(enabled = true).accepts)
        assertFalse(store(enabled = false).accepts)
    }

    @Test
    fun eraseAll_removesIndexedAndOrphanFilesAndTheDirectory() =
        runTest {
            val store = store()
            assertTrue(store.storeRawFile(fileId, windowStart, "node-a", ByteArrayInputStream(gzip(content))))
            File(filesDir(), "orphan.csv.gz").writeText("raw")

            store.eraseAll()

            assertEquals(emptyList<String>(), storedFiles())
            assertFalse(filesDir().exists())
        }

    @Test
    fun storeRightAfterEraseAll_isRefusedAndLeavesNothing() =
        runTest {
            val store = store()
            store.eraseAll()

            assertFalse(store.storeRawFile(fileId, windowStart, "node-a", ByteArrayInputStream(gzip(content))))

            assertNull(db.rawWatchFileDao().get(fileId.toString()))
            assertEquals(emptyList<String>(), storedFiles())
        }

    @Test
    fun storeAfterTheQuietPeriod_isStoredAgain() =
        runTest {
            val store = store()
            store.eraseAll()
            clock.advanceBy(RawWatchFileStore.ERASE_QUIET_PERIOD.plusSeconds(1))

            assertTrue(store.storeRawFile(fileId, windowStart, "node-a", ByteArrayInputStream(gzip(content))))

            assertEquals(1, db.rawWatchFileDao().count())
        }

    /** The erase starts while a store holds the lock (its input blocks on the first read), so it must wait. */
    @Test
    fun eraseAll_waitsForAStoreInProgress() =
        runTest {
            val store = store()
            val reading = CountDownLatch(1)
            val release = CountDownLatch(1)
            val gated =
                object : InputStream() {
                    private val source = ByteArrayInputStream(gzip(content))

                    override fun read(): Int {
                        reading.countDown()
                        release.await(5, TimeUnit.SECONDS)
                        return source.read()
                    }

                    override fun read(
                        b: ByteArray,
                        off: Int,
                        len: Int,
                    ): Int {
                        reading.countDown()
                        release.await(5, TimeUnit.SECONDS)
                        return source.read(b, off, len)
                    }
                }
            val storing = async(Dispatchers.IO) { store.storeRawFile(fileId, windowStart, "node-a", gated) }
            withContext(Dispatchers.IO) { assertTrue(reading.await(5, TimeUnit.SECONDS)) }
            val erasing = async(Dispatchers.IO) { store.eraseAll() }
            release.countDown()

            assertTrue(storing.await())
            erasing.await()
            // The file the store wrote before the erase is gone with the rest; nothing is left behind.
            assertEquals(emptyList<String>(), storedFiles())
            assertFalse(filesDir().exists())
        }
}
