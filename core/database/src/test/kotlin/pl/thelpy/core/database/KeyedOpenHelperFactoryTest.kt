package pl.thelpy.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pl.thelpy.core.database.model.ConfigCacheEntity
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * T-070: the key is resolved lazily on first database access, a first run without a usable key deletes the old
 * (unreadable) database file, and an existing key keeps the data. SQLCipher itself has no JVM native library, so the
 * delegate here is the framework factory and records the key it would have been given.
 */
@RunWith(RobolectricTestRunner::class)
class KeyedOpenHelperFactoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val keyProvider = FakeKeyProvider()
    private val keysGivenToDelegate = CopyOnWriteArrayList<ByteArray>()
    private val opened = mutableListOf<ThelpyDatabase>()

    private val factory =
        KeyedOpenHelperFactory(keyProvider) { key ->
            keysGivenToDelegate += key
            FrameworkSQLiteOpenHelperFactory()
        }

    @After
    fun tearDown() {
        opened.forEach(ThelpyDatabase::close)
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun buildingTheDatabaseDoesNotTouchTheKey() {
        val db = open(factory)

        assertEquals(0, keyProvider.existingCalls.get())
        assertEquals(0, keyProvider.createCalls.get())
        assertEquals(DB_NAME, db.openHelper.databaseName)
    }

    @Test
    fun firstAccessCreatesAKeyAndDeletesTheOldPlaintextDatabase() =
        runTest {
            // A database written before T-070 (or with a lost key): unreadable with the new key.
            open(FrameworkSQLiteOpenHelperFactory()).also { plain ->
                plain.configCacheDao().upsert(CONFIG)
                plain.close()
            }
            assertTrue(context.getDatabasePath(DB_NAME).exists())

            val db = open(factory)
            assertNull(db.configCacheDao().get())

            assertEquals(1, keyProvider.createCalls.get())
            assertEquals(1, keysGivenToDelegate.size)
            assertArrayEquals(keyProvider.stored, keysGivenToDelegate.single())
        }

    @Test
    fun existingKeyKeepsTheDatabase() =
        runTest {
            keyProvider.stored = KEY
            open(factory).also { first ->
                first.configCacheDao().upsert(CONFIG)
                first.close()
            }

            val db = open(factory)

            assertEquals(CONFIG.version, db.configCacheDao().get()?.version)
            assertEquals(0, keyProvider.createCalls.get())
            assertTrue(keysGivenToDelegate.all { it.contentEquals(KEY) })
        }

    @Test
    fun keyIsResolvedOncePerOpenHelper() =
        runTest {
            keyProvider.stored = KEY
            val db = open(factory)

            repeat(3) { db.configCacheDao().upsert(CONFIG.copy(version = it)) }

            assertEquals(1, keyProvider.existingCalls.get())
            assertEquals(1, keysGivenToDelegate.size)
        }

    @Test
    fun rawKeyIsSqlCipherHexLiteral() {
        val key = ByteArray(DatabaseKeyProvider.KEY_SIZE_BYTES) { (it * 9 - 100).toByte() }

        val raw = sqlCipherRawKey(key).decodeToString()

        val expectedHex = key.joinToString("") { b -> (b.toInt() and 0xFF).toString(16).padStart(2, '0') }
        assertEquals("x'$expectedHex'", raw)
        assertEquals(2 * DatabaseKeyProvider.KEY_SIZE_BYTES + 3, raw.length)
    }

    @Test
    fun rawKeyRejectsWrongLength() {
        assertThrows(IllegalArgumentException::class.java) { sqlCipherRawKey(ByteArray(16)) }
    }

    private fun open(helperFactory: SupportSQLiteOpenHelper.Factory): ThelpyDatabase =
        Room
            .databaseBuilder(context, ThelpyDatabase::class.java, DB_NAME)
            .openHelperFactory(helperFactory)
            .build()
            .also { opened += it }

    private class FakeKeyProvider : DatabaseKeyProvider {
        @Volatile
        var stored: ByteArray? = null
        val existingCalls = AtomicInteger()
        val createCalls = AtomicInteger()

        override fun existingKey(): ByteArray? {
            existingCalls.incrementAndGet()
            return stored
        }

        override fun createKey(): ByteArray {
            createCalls.incrementAndGet()
            return ByteArray(DatabaseKeyProvider.KEY_SIZE_BYTES) { it.toByte() }.also { stored = it }
        }
    }

    private companion object {
        const val DB_NAME = "keyed-test.db"
        val KEY = ByteArray(DatabaseKeyProvider.KEY_SIZE_BYTES) { 7 }
        val CONFIG = ConfigCacheEntity(version = 3, json = "{}", fetchedAt = Instant.parse("2026-03-02T08:00:00Z"))
    }
}
