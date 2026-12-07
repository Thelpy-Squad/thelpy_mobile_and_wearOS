package pl.thelpy.app.debug

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import pl.thelpy.app.debug.catalog.CATALOG_ENTRY_TAG
import pl.thelpy.app.debug.catalog.CATALOG_LIST_TAG
import pl.thelpy.app.debug.catalog.CatalogEntryScreen
import pl.thelpy.core.designsystem.catalog.ThelpyCatalog
import pl.thelpy.core.designsystem.theme.ThelpyTheme

/** Reduced motion: loading spinners become static arcs, so the compositions can go idle. */
private fun disableAnimations() {
    Settings.Global.putFloat(
        ApplicationProvider.getApplicationContext<Application>().contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        0f,
    )
}

/** T-017/T-028: the catalog is reachable from the debug menu and lists every component. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class DebugMenuCatalogFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<DebugMenuActivity>()

    @Before
    fun setUp() = disableAnimations()

    @Test
    fun debugMenu_opensCatalog_listingEveryComponent_andAComponentPage() {
        composeRule.onNode(hasText("Menu debugowania") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithTag(DEBUG_MENU_LIST_TAG).performScrollToNode(hasText("Katalog komponentów"))
        composeRule.onNodeWithText("Katalog komponentów").performClick()

        composeRule.onNode(hasText("Katalog komponentów") and isHeading()).assertIsDisplayed()
        ThelpyCatalog.entries.forEach { entry ->
            composeRule.onNodeWithTag(CATALOG_LIST_TAG).performScrollToNode(hasText(entry.name))
            composeRule.onNodeWithText(entry.name).assertIsDisplayed()
        }

        composeRule.onNodeWithTag(CATALOG_LIST_TAG).performScrollToNode(hasText("ThelpyButton"))
        composeRule.onNodeWithText("ThelpyButton").performClick()
        composeRule.onNode(hasText("ThelpyButton · C01") and isHeading()).assertIsDisplayed()
        composeRule.onNodeWithTag(CATALOG_ENTRY_TAG).assertExists()

        composeRule.onNodeWithContentDescription("Wróć").performClick()
        composeRule.onNode(hasText("Katalog komponentów") and isHeading()).assertIsDisplayed()
    }
}

/** T-017: every catalog page renders inside the catalog host (no nested-scroll crash, no endless animation). */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
internal class CatalogEntryScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() = disableAnimations()

    @Test
    fun everyEntryRenders() {
        var entry by mutableStateOf(ThelpyCatalog.entries.first())
        composeRule.setContent {
            ThelpyTheme { CatalogEntryScreen(entry = entry, onBack = {}) }
        }
        ThelpyCatalog.entries.forEach { next ->
            entry = next
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(CATALOG_ENTRY_TAG).assertExists()
            composeRule.onNode(hasText(next.name, substring = true) and isHeading()).assertIsDisplayed()
        }
    }
}

/** T-028: a debug menu action runs against the app's data and confirms with a snackbar. */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
internal class DebugMenuActionsTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<DebugMenuActivity>()

    @Before
    fun setUp() = disableAnimations()

    @Test
    fun simulateMoment_showsConfirmation() {
        clickInMenu("Symuluj moment", expectDialog = "Dodać udawany moment?")
        composeRule.onNodeWithText("Dodać udawany moment?").assertIsDisplayed()
        composeRule.onNodeWithText("Dodaj").assertIsNotEnabled()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText("Dodaj") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Dodaj").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Dodano moment z zegarka").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Wyczyść dane").assertExists()
    }

    @Test
    fun clearData_cancel_keepsData() {
        clickInMenu("Wyczyść dane", expectDialog = "Usunąć wszystkie dane z telefonu?")
        composeRule.onNodeWithText("Usunąć wszystkie dane z telefonu?").assertIsDisplayed()
        composeRule.onNodeWithText("Anuluj").performClick()

        composeRule.onAllNodesWithText("Usunąć wszystkie dane z telefonu?").assertCountEquals(0)
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Dane wyczyszczone").assertCountEquals(0)
    }

    /**
     * Scrolls to [action] and clicks it until [expectDialog] shows. The menu's sections load asynchronously (the Model
     * section reads verdicts, surveys and its stored fit), so a section that finishes loading after the scroll can
     * move the action away and the click lands elsewhere; the scroll and click are then repeated.
     */
    private fun clickInMenu(
        action: String,
        expectDialog: String,
    ) {
        repeat(CLICK_ATTEMPTS) {
            composeRule.onNodeWithTag(DEBUG_MENU_LIST_TAG).performScrollToNode(hasText(action))
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(DEBUG_MENU_LIST_TAG).performScrollToNode(hasText(action))
            composeRule.onNodeWithText(action).performClick()
            val shown =
                runCatching {
                    composeRule.waitUntil(timeoutMillis = DIALOG_WAIT_MS) {
                        composeRule.onAllNodesWithText(expectDialog).fetchSemanticsNodes().isNotEmpty()
                    }
                }.isSuccess
            if (shown) return
        }
    }

    private companion object {
        const val CLICK_ATTEMPTS = 3
        const val DIALOG_WAIT_MS = 2_000L
    }
}
