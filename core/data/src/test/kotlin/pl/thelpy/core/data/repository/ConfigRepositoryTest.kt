package pl.thelpy.core.data.repository

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.Fixtures
import pl.thelpy.core.data.json
import pl.thelpy.core.data.problem
import pl.thelpy.core.database.model.ConfigCacheEntity
import pl.thelpy.core.model.TherapyStatus
import pl.thelpy.core.model.WidgetType
import java.time.Instant
import java.time.LocalTime

class ConfigRepositoryTest : DataTest() {
    private val repository by lazy { OfflineFirstConfigRepository(api(), db.configCacheDao(), clock, io) }

    @Test
    fun noConfigBeforeTheFirstRefresh() =
        runTest {
            assertNull(repository.config.first())
            assertEquals(emptySet<WidgetType>(), repository.widgets.first())
        }

    @Test
    fun refreshCachesTheConfigAndIgnoresUnknownAndDisabledWidgets() =
        runTest {
            respond = { json(200, Fixtures.config()) }

            val result = repository.refresh()

            assertEquals(ConfigRefresh(version = 3, changed = true), result.getOrThrow())
            assertEquals("/api/v1/patient/config", requests.single().path)
            val config = checkNotNull(repository.config.first())
            assertEquals("Marta Wiśniewska", config.therapistName)
            assertEquals(TherapyStatus.ACTIVE, config.therapyStatus)
            // MEDITATION_V2 (unknown) and INSIGHT (disabled) are not part of the widget set; order is kept.
            assertEquals(
                listOf(WidgetType.MOMENTS, WidgetType.WELLBEING_RATING, WidgetType.HOMEWORK, WidgetType.NOTES),
                repository.widgets.first().toList(),
            )
            // Sessions, sections and helplines are sorted.
            assertEquals(
                listOf(
                    Instant.parse("2026-02-26T16:00:00Z"),
                    Instant.parse("2026-03-05T16:00:00Z"),
                ),
                config.sessions.map {
                    it.startsAt
                },
            )
            assertEquals(listOf("week", "breathing"), config.noteSections.map { it.key })
            assertEquals(listOf("112", "116 123"), config.helplines.map { it.number })
            assertEquals(LocalTime.of(22, 0), config.momentDefaults.quietHoursStart)
            assertEquals(clock.instant(), db.configCacheDao().get()?.fetchedAt)
        }

    @Test
    fun versionCheckReportsWhetherTheConfigChanged() =
        runTest {
            respond = { json(200, Fixtures.config(version = 3)) }
            assertTrue(repository.refresh().getOrThrow().changed)

            assertFalse(repository.refresh().getOrThrow().changed)

            respond = { json(200, Fixtures.config(version = 4, widgets = """[{"type":"HOMEWORK","enabled":true}]""")) }
            assertEquals(ConfigRefresh(version = 4, changed = true), repository.refresh().getOrThrow())
            assertEquals(setOf(WidgetType.HOMEWORK), repository.widgets.first())
        }

    @Test
    fun failedRefreshKeepsTheCachedConfig() =
        runTest {
            respond = { json(200, Fixtures.config()) }
            repository.refresh().getOrThrow()

            respond = { problem(500, "INTERNAL_ERROR") }
            val failure = repository.refresh().exceptionOrNull()

            assertTrue(failure is AppError.Server)
            assertEquals(3, repository.config.first()?.version)
        }

    @Test
    fun offlineRefreshIsANetworkError() =
        runTest {
            server.close()

            assertTrue(repository.refresh().exceptionOrNull() is AppError.Network)
            assertNull(repository.config.first())
        }

    @Test
    fun toleratesUnknownStatusAndMalformedTimes() =
        runTest {
            respond = { json(200, Fixtures.config(therapyStatus = "PAUSED_V2", quietHoursStart = "late")) }

            repository.refresh().getOrThrow()

            val config = checkNotNull(repository.config.first())
            assertEquals(TherapyStatus.ACTIVE, config.therapyStatus)
            assertEquals(LocalTime.of(22, 0), config.momentDefaults.quietHoursStart)
        }

    @Test
    fun unreadableCacheCountsAsNoConfig() =
        runTest {
            db.configCacheDao().upsert(ConfigCacheEntity(version = 1, json = "{not json", fetchedAt = clock.instant()))

            assertNull(repository.config.first())
        }

    @Test
    fun helplinesFallBackToTheBundledListInOrder() =
        runTest {
            val helplines =
                DefaultHelplineRepository(repository, BundledHelplines(ApplicationProvider.getApplicationContext()))

            // No cache and no network: the bundled SPEC §9.4 list, 112 first.
            server.close()
            repository.refresh()
            val bundled = helplines.helplines.first()
            assertEquals(listOf("112", "116 123", "800 70 22 22", "116 111"), bundled.map { it.number })
            assertEquals(listOf(1, 2, 3, 4), bundled.map { it.order })
            assertTrue(bundled.first().emphasized)
            assertEquals("Numer alarmowy", bundled.first().name)
            assertEquals("https://116sos.pl", bundled[1].chatUrl)
        }

    @Test
    fun helplinesComeFromTheConfigWhenCached() =
        runTest {
            val helplines =
                DefaultHelplineRepository(repository, BundledHelplines(ApplicationProvider.getApplicationContext()))
            respond = { json(200, Fixtures.config()) }
            repository.refresh().getOrThrow()

            assertEquals(listOf("112", "116 123"), helplines.helplines.first().map { it.number })

            respond = { json(200, Fixtures.config(version = 5, helplines = "[]")) }
            repository.refresh().getOrThrow()
            assertEquals(4, helplines.helplines.first().size)
        }
}
