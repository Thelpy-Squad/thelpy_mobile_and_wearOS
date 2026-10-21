package pl.thelpy.feature.settings

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import pl.thelpy.core.designsystem.theme.ThelpyTheme
import pl.thelpy.feature.settings.delete.DeleteDataPreviewData
import pl.thelpy.feature.settings.delete.DeleteDataScreen
import pl.thelpy.feature.settings.profile.ProfileActions
import pl.thelpy.feature.settings.profile.ProfilePreviewData
import pl.thelpy.feature.settings.profile.ProfileScreen

/** T-081: P29/P31 status messages are announced; decorative bullets are not read. */
@RunWith(AndroidJUnit4::class)
class SettingsA11yTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    @Test
    fun delete_bulletsAreNotRead() {
        composeRule.setContent {
            ThelpyTheme {
                DeleteDataScreen(state = DeleteDataPreviewData.default, onEvent = {}, onBack = {}, onOpenHelp = {})
            }
        }
        assertEquals(0, composeRule.onAllNodesWithText("•").fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Tego nie da się cofnąć", substring = true).assertExists()
    }

    @Test
    fun delete_serverFailedIsAnnounced() {
        composeRule.setContent {
            ThelpyTheme {
                DeleteDataScreen(state = DeleteDataPreviewData.serverFailed, onEvent = {}, onBack = {}, onOpenHelp = {})
            }
        }
        composeRule.onNode(hasText("Nie udało się połączyć z serwerem", substring = true) and polite).assertExists()
    }

    @Test
    fun delete_deletingIsAnnounced() {
        composeRule.setContent {
            ThelpyTheme {
                DeleteDataScreen(state = DeleteDataPreviewData.deleting, onEvent = {}, onBack = {}, onOpenHelp = {})
            }
        }
        composeRule.onNodeWithText("Usuwamy dane…").assert(polite)
    }

    @Test
    fun profile_attentionBannersAreAnnounced() {
        composeRule.setContent {
            ThelpyTheme {
                ProfileScreen(state = ProfilePreviewData.attention, onEvent = {}, actions = ProfileActions())
            }
        }
        val banners = composeRule.onAllNodes(polite).fetchSemanticsNodes()
        assertEquals(2, banners.size)
        composeRule.onAllNodes(polite)[1].performScrollTo()
    }
}
