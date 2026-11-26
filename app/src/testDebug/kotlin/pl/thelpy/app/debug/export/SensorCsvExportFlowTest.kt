package pl.thelpy.app.debug.export

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import pl.thelpy.core.data.repository.SessionRepository
import pl.thelpy.core.database.ThelpyDatabase
import pl.thelpy.core.database.model.SensorWindowEntity
import java.io.File
import java.time.Instant
import java.util.zip.ZipInputStream
import javax.inject.Inject

/**
 * T-065 flow (debug builds): nothing is written or shared before the consent dialog is confirmed; after it the share
 * sheet gets the zip content URI with a read grant (arousal test on in debug builds), and the zip holds the stored
 * windows. Delete-all removes the file again (T-075).
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class SensorCsvExportFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<SensorCsvExportActivity>()

    @Inject
    lateinit var database: ThelpyDatabase

    @Inject
    lateinit var sessionRepository: SessionRepository

    private val context: Application get() = ApplicationProvider.getApplicationContext()

    private val exportDirectory: File get() = DebugExportFileProvider.exportDirectory(context)

    @Before
    fun setUp() {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        hiltRule.inject()
        runBlocking { database.sensorWindowDao().upsertWindows(WINDOWS) }
    }

    @Test
    fun cancellingConsentWritesAndSharesNothing() {
        composeRule.onNodeWithText("Eksportuj CSV").performClick()
        composeRule.onNodeWithText("Te dane opuszczą telefon").assertExists()

        composeRule.onNodeWithText("Anuluj").performClick()

        composeRule.onNodeWithText("Te dane opuszczą telefon").assertDoesNotExist()
        assertNull(shadowOf(composeRule.activity).nextStartedActivity)
        assertTrue(exportDirectory.listFiles().isNullOrEmpty())
    }

    @Test
    fun confirmedExportOpensShareSheetWithTheArousalZip() {
        composeRule.onNodeWithText("Eksportuj CSV").performClick()
        composeRule.onNode(hasText("Rozumiem, eksportuj") and hasClickAction()).performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule
                .onAllNodes(hasText("Wyeksportowano 2 okna.", substring = true))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        val chooser = requireNotNull(shadowOf(composeRule.activity).nextStartedActivity) { "no share sheet started" }
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = requireNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        // The arousal test is on in debug builds: one zip with the tables and raw files (format document).
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals(SensorCsvExportActivity.ZIP_MIME_TYPE, send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = requireNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals("content", uri.scheme)
        assertEquals(DebugExportFileProvider.authority(context), uri.authority)
        val clip = requireNotNull(send.clipData)
        assertEquals(listOf(uri), List(clip.itemCount) { clip.getItemAt(it).uri })

        val csv =
            ZipInputStream(requireNotNull(context.contentResolver.openInputStream(uri))).use { zip ->
                generateSequence { zip.nextEntry }.first { it.name == "sensor_windows.csv" }
                zip.bufferedReader().readText()
            }
        assertEquals(
            listOf(
                SensorWindowCsv.HEADER,
                "2026-03-02T08:00:00Z,37.269,74.932,2.008,0.023,true",
                "2026-03-02T08:00:30Z,,,,0.9,false",
            ),
            csv.lines().filter(String::isNotEmpty),
        )
    }

    @Test
    fun deletingAllDataRemovesTheExportedCsv() {
        composeRule.onNodeWithText("Eksportuj CSV").performClick()
        composeRule.onNode(hasText("Rozumiem, eksportuj") and hasClickAction()).performClick()
        // Wait for the whole export (several files, D-090), not only the first file.
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule
                .onAllNodes(hasText("Wyeksportowano", substring = true))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        assertTrue(!exportDirectory.listFiles().isNullOrEmpty())

        runBlocking { sessionRepository.deleteLocalData() }

        assertTrue(exportDirectory.listFiles().isNullOrEmpty())
    }

    private companion object {
        val WINDOWS =
            listOf(
                SensorWindowEntity(Instant.parse("2026-03-02T08:00:00Z"), 37.269, 74.932, 2.008, 0.023, valid = true),
                SensorWindowEntity(Instant.parse("2026-03-02T08:00:30Z"), null, null, null, 0.9, valid = false),
            )
    }
}
