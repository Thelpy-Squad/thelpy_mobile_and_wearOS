package pl.thelpy.app.mock

import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.core.common.AppError
import pl.thelpy.core.data.repository.ConfigRepository
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.data.repository.SessionState
import pl.thelpy.core.data.repository.TaskRepository
import pl.thelpy.core.model.WidgetType
import javax.inject.Inject

/** The app graph wires the repositories to the mock backend (persona P-27, SPEC §9.2). */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class MockRepositoriesTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var sessionRepository: SessionRepository

    @Inject
    lateinit var configRepository: ConfigRepository

    @Inject
    lateinit var taskRepository: TaskRepository

    @Before
    fun inject() {
        hiltRule.inject()
    }

    @Test
    fun linkWithThePersonaCodeThenLoadConfigAndTasks() =
        runTest {
            val patient = sessionRepository.link("K7M-4QX").getOrThrow()
            assertEquals(SessionState.Linked(patient.patientId, "P-27"), sessionRepository.state.first())

            configRepository.refresh().getOrThrow()
            assertEquals("Marta Wiśniewska", configRepository.config.first()?.therapistName)
            assertEquals(
                setOf(WidgetType.MOMENTS, WidgetType.WELLBEING_RATING, WidgetType.HOMEWORK, WidgetType.NOTES),
                configRepository.widgets.first(),
            )

            taskRepository.refresh().getOrThrow()
            assertTrue(taskRepository.tasks.first().any { it.title == "Oddech 4-7-8" })
        }

    @Test
    fun expiredAndUnknownCodes() =
        runTest {
            assertTrue(sessionRepository.link("EXP123").exceptionOrNull() is AppError.ExpiredCode)
            assertTrue(sessionRepository.link("ZZZZZZ").exceptionOrNull() is AppError.InvalidCode)
            assertEquals(SessionState.SignedOut, sessionRepository.state.first())
        }
}
