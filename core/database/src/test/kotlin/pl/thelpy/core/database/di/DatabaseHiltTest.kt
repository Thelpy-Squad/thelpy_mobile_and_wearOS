package pl.thelpy.core.database.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.thelpy.core.common.IoDispatcher
import pl.thelpy.core.database.DatabaseCleaner
import pl.thelpy.core.database.DatabaseFactory
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.dao.ConfigCacheDao
import pl.thelpy.core.database.model.ConfigCacheEntity
import pl.thelpy.core.testing.di.InMemoryDatabaseFactory
import java.time.Instant
import javax.inject.Inject

/** `TestDatabaseModule` (`:core:testing`) swaps the file database for an in-memory one in Hilt tests. */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class DatabaseHiltTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var factory: DatabaseFactory

    @Inject
    lateinit var database: ThelpyDatabase

    @Inject
    lateinit var configCacheDao: ConfigCacheDao

    @Inject
    lateinit var cleaner: DatabaseCleaner

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun factoryIsInMemory() {
        assertTrue(factory is InMemoryDatabaseFactory)
        assertNull(database.openHelper.databaseName)
    }

    @Test
    fun injectedDaoWorksAndCleanerEmptiesTables() =
        runTest {
            configCacheDao.upsert(
                ConfigCacheEntity(version = 3, json = "{}", fetchedAt = Instant.parse("2026-03-02T08:00:00Z")),
            )
            assertEquals(3, configCacheDao.get()?.version)

            cleaner.clearAll()

            assertNull(configCacheDao.observe().first())
        }

    /** `:app` binds the dispatchers in production. */
    @Module
    @InstallIn(SingletonComponent::class)
    object TestDispatchersModule {
        @Provides
        @IoDispatcher
        fun ioDispatcher(): CoroutineDispatcher = Dispatchers.IO
    }
}
