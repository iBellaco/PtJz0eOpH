package com.example

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.ui.components.LiteRTEngineViewerDialog
import com.example.util.AppLanguage
import org.junit.Before
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiteRTViewerNavigationTest {
    @get:Rule val compose = createComposeRule()
    @Before fun prepare() {
        AppLanguage.select(RuntimeEnvironment.getApplication(), "es")
        com.example.util.SubscriptionManager.setPremiumForTesting(true)
    }

    @After fun clearScanner() {
        com.example.service.screen.DraftVisionScanner.resetSlotMemory()
        com.example.util.SubscriptionManager.setPremiumForTesting(false)
    }

    @Test fun `detected champion without observed lane is visible as pending in Spanish`() = exercisePendingLane("es", "Línea pendiente: Skarner")
    @Test fun `detected champion without observed lane is visible as pending in Portuguese`() = exercisePendingLane("pt", "Rota pendente: Skarner")

    private fun exercisePendingLane(language: String, expected: String) {
        val state = overlayState(false)
        state.unassignedAllies.add(com.example.model.Champion(id = "skarner", name = "Skarner"))
        AppLanguage.select(RuntimeEnvironment.getApplication(), language)
        renderOverlay(state)
        compose.onNodeWithTag("draft_unassigned_allies").assertIsDisplayed().assertTextEquals(expected)
        compose.onNodeWithTag("draft_certainty").assertDoesNotExist()
        compose.onNodeWithTag("draft_estimated_roles").assertDoesNotExist()
    }

    @Test fun `Hub no expone visor ni controles de depuracion`() {
        val state = overlayState(false)
        renderOverlay(state)
        compose.waitForIdle()
        compose.onNodeWithTag("btn_live_vision_toggle").assertDoesNotExist()
        compose.onNodeWithTag("btn_debug_overlay").assertDoesNotExist()
        compose.onNodeWithTag("send_device_diagnostic").assertDoesNotExist()
        compose.onNodeWithTag("btn_minimize_hub").assertIsDisplayed()
        compose.onNodeWithTag("overlay_auto_scan_status").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals("yuumi", state.allies[4]?.id)
            assertEquals("darius", state.enemies[0]?.id)
        }
    }

    @Test fun `manual champion confirmation works for ally and rival without service dialog crash`() {
        val state = overlayState(false)
        state.showChampionPickerForSlot = Pair(true, 4)
        renderOverlay(state)

        // The real overlay is service-hosted. Both sides must use the in-place
        // confirmation instead of trying to create an Activity dialog window.
        compose.onNodeWithTag("overlay_draft_picker", useUnmergedTree = true)
            .assertIsDisplayed()
        compose.onAllNodesWithTag("overlay_draft_picker_champion", useUnmergedTree = true)
            .onFirst()
            .performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("overlay_manual_confirmation", useUnmergedTree = true)
            .assertIsDisplayed()
        compose.onNodeWithTag("overlay_manual_confirm", useUnmergedTree = true)
            .performClick()
        compose.runOnIdle {
            assertNotNull(state.allies[4])
            assertNotEquals("yuumi", state.allies[4]?.id)
            assertFalse(state.autoScanEnabled)
        }

        state.showChampionPickerForSlot = Pair(false, 0)
        compose.waitForIdle()
        compose.onNodeWithTag("overlay_draft_picker", useUnmergedTree = true)
            .assertIsDisplayed()
        compose.onAllNodesWithTag("overlay_draft_picker_champion", useUnmergedTree = true)
            .onFirst()
            .performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("overlay_manual_confirmation", useUnmergedTree = true)
            .assertIsDisplayed()
        compose.onNodeWithTag("overlay_manual_confirm", useUnmergedTree = true)
            .performClick()
        compose.runOnIdle {
            assertNotNull(state.enemies[0])
            assertNotEquals("darius", state.enemies[0]?.id)
            assertFalse(state.autoScanEnabled)
        }
    }

    @Test fun `stop assistant control has a reliable touch target`() {
        var closed = false
        renderOverlay(overlayState(false), onClose = { closed = true })
        compose.onNodeWithTag("overlay_stop_assistant", useUnmergedTree = true)
            .assertIsDisplayed()
            .performClick()
        assertTrue(closed)
    }

    @Test fun `resuming scan preserves detections role mapping and current report`() {
        val state = overlayState(false)
        val scanner = com.example.service.screen.DraftVisionScanner
        val report = com.example.service.screen.LiteRTVisionClassifier.reportFlow.value
        renderOverlay(state)
        compose.onNodeWithTag("overlay_auto_scan_toggle").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertTrue(state.autoScanEnabled)
            assertEquals("yuumi", scanner.allySlotConfirmedChampions[0]?.id)
            assertEquals("darius", scanner.enemySlotConfirmedChampions[1]?.id)
            assertEquals(com.example.model.LaneRole.SUPPORT, scanner.allyRolesBySlotFlow.value[0])
            assertEquals(report, com.example.service.screen.LiteRTVisionClassifier.reportFlow.value)
        }
    }

    @Test fun `resuming during bans preserves the header before any player selects`() {
        val scanner = com.example.service.screen.DraftVisionScanner
        scanner.resetSlotMemory()
        scanner.bannedChampionIdsFlow.value = setOf("zeri")
        val state = com.example.service.OverlayState().apply { isExpanded = true; autoScanEnabled = false }
        renderOverlay(state)
        compose.onNodeWithTag("overlay_auto_scan_toggle").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(setOf("zeri"), scanner.detectedBannedChampionIds) }
    }

    private fun overlayState(active: Boolean): com.example.service.OverlayState {
        val context = RuntimeEnvironment.getApplication()
        com.example.util.DynamicTranslations.loadSync(context)
        com.example.data.WildRiftRepository.initChampions(context)
        val scanner = com.example.service.screen.DraftVisionScanner
        scanner.resetSlotMemory()
        val yuumi = com.example.model.Champion(id = "yuumi", name = "Yuumi")
        val darius = com.example.model.Champion(id = "darius", name = "Darius")
        scanner.allySlotConfirmedChampions[0] = yuumi
        scanner.enemySlotConfirmedChampions[1] = darius
        scanner.allyRolesBySlotFlow.value = mapOf(0 to com.example.model.LaneRole.SUPPORT)
        com.example.service.screen.LiteRTVisionClassifier.manuallyConfirmTenthPick(com.example.model.Champion(id = "vi", name = "Vi"))
        return com.example.service.OverlayState().apply {
            isExpanded = true
            autoScanEnabled = active
            allies[4] = yuumi
            enemies[0] = darius
            manualLockedAllySlots[4] = true
        }
    }

    @Test fun `Hub no muestra accesos de captura aunque exista una preferencia anterior`() {
        renderOverlay(overlayState(false))
        compose.waitForIdle()
        compose.onNodeWithTag("btn_live_vision_toggle").assertDoesNotExist()
        compose.onNodeWithTag("btn_debug_overlay").assertDoesNotExist()
    }

    @Test fun nonPremiumAccountCannotSeeCalibrationOrDiagnosticShortcuts() {
        com.example.util.SubscriptionManager.setPremiumForTesting(false)
        renderOverlay(overlayState(false))
        compose.waitForIdle()
        compose.onNodeWithTag("btn_live_vision_toggle").assertDoesNotExist()
        compose.onNodeWithTag("btn_debug_overlay").assertDoesNotExist()
        compose.onNodeWithTag("send_device_diagnostic").assertDoesNotExist()
    }

    private fun renderOverlay(
        state: com.example.service.OverlayState,
        onClose: () -> Unit = {}
    ) {
        compose.setContent {
            com.example.ui.theme.MyApplicationTheme {
                com.example.service.FloatingOverlayContent(state, isLandscapeMode = false,
                    screenCaptureManager = null, onClose = onClose, onDragDelta = { _, _, _, _ -> },
                    onExpandedChange = {}, onCompactModeChange = {})
            }
        }
    }

    @Test fun `back remains visible while the viewer content is rendered`() {
        compose.setContent {
            var viewerOpen by remember { mutableStateOf(true) }
            Box(Modifier.width(280.dp).height(400.dp)) {
                if (viewerOpen) LiteRTEngineViewerDialog(onDismissRequest = { viewerOpen = false }, initializeDiagnostics = false) else Text("Hub")
            }
        }
        compose.onNodeWithTag("vision_viewer_back").assertIsDisplayed()
        compose.onNodeWithText("CALIBRACIÓN DE UMBRAL DE SIMILITUD").assertDoesNotExist()
        compose.onNodeWithTag("vision_viewer_back").assertIsDisplayed().performClick()
        compose.onNodeWithText("Hub").assertIsDisplayed()
        compose.onNodeWithTag("litert_viewer_dialog").assertDoesNotExist()
    }

    @Test fun `Portuguese back action remains available with enlarged text`() {
        AppLanguage.select(RuntimeEnvironment.getApplication(), "pt")
        compose.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1.5f)) {
                Box(Modifier.width(280.dp).height(400.dp)) { LiteRTEngineViewerDialog(onDismissRequest = {}, initializeDiagnostics = false) }
            }
        }
        compose.onNodeWithText("Voltar ao hub").assertIsDisplayed()
        compose.onNodeWithText("Voltar ao hub").assertIsDisplayed()
    }
    @Test fun `crop shortcut reaches delete controls even with diagnostic saving disabled`() {
        val ctx=RuntimeEnvironment.getApplication()
        val crops=com.example.service.screen.TenthPickDiagnosticManager
        val bitmap=android.graphics.Bitmap.createBitmap(24,24,android.graphics.Bitmap.Config.ARGB_8888)
        try {
            crops.init(ctx);crops.clearAllCaches(ctx);crops.setDiagnosticMode(ctx,true);crops.setAutomaticScanActive(true)
            assertNotNull(crops.recordTenthPickCrop(bitmap,false,4,"navigation",context=ctx))
            crops.setAutomaticScanActive(false);crops.setDiagnosticMode(ctx,false)
            compose.setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f)) {
                    Box(Modifier.width(360.dp).height(480.dp)) {
                        LiteRTEngineViewerDialog(onDismissRequest={},initializeDiagnostics=false)
                    }
                }
            }
            compose.onNodeWithTag("vision_crop_gallery").performClick()
            compose.waitForIdle()
            compose.onNodeWithTag("vision_crop_clear").assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(0,crops.cacheStatsFlow.value.totalFiles) }
        } finally { crops.setAutomaticScanActive(false);crops.clearAllCaches(ctx);bitmap.recycle() }
    }

}
