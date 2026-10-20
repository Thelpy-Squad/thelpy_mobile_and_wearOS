package pl.thelpy.core.database

import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import pl.thelpy.core.testing.di.InMemoryDatabaseFactory
import java.time.Instant

/** Base for DAO tests: a fresh in-memory database per test (Robolectric). */
@RunWith(RobolectricTestRunner::class)
abstract class DatabaseTest {
    protected lateinit var db: ThelpyDatabase

    @Before
    fun createDatabase() {
        db = InMemoryDatabaseFactory().create(ApplicationProvider.getApplicationContext())
    }

    @After
    fun closeDatabase() {
        db.close()
    }

    protected companion object {
        /** Monday 2026-03-02 09:00 Europe/Warsaw (TestClock default). */
        val T0: Instant = Instant.parse("2026-03-02T08:00:00Z")

        fun t0Plus(seconds: Long): Instant = T0.plusSeconds(seconds)
    }
}
