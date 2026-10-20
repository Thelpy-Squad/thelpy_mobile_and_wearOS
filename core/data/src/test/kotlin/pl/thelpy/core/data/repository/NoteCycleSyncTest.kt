package pl.thelpy.core.data.repository

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.thelpy.core.common.SessionCalendar
import pl.thelpy.core.data.DataTest
import pl.thelpy.core.data.sync.RemoteSharedNoteSender
import pl.thelpy.core.testing.fakes.repository.FakeConfigRepository
import pl.thelpy.core.testing.fakes.repository.TestData

/** The notes cycle follows the session calendar (D-016) on the real Room repository. */
class NoteCycleSyncTest : DataTest() {
    private val notes by lazy {
        LocalNotesRepository(db, db.noteCycleDao(), db.noteContentDao(), RemoteSharedNoteSender(api(), io), clock)
    }
    private val config = FakeConfigRepository(TestData.config)
    private val sync by lazy { NoteCycleSync(config, notes, SessionCalendar(clock)) }

    @Test
    fun firstOpen_createsOneActiveCycle_forTheNextSession() =
        runTest {
            val cycle = sync.syncNow()

            assertEquals(TestData.nextSession.id, cycle.sessionId)
            assertEquals(cycle, sync.syncNow())
            assertEquals(
                cycle.id,
                notes.activeNote
                    .first()
                    ?.cycle
                    ?.id,
            )
        }

    @Test
    fun withoutConfig_theCycleHasNoSession() =
        runTest {
            config.configFlow.value = null

            assertNull(sync.syncNow().sessionId)
        }
}
