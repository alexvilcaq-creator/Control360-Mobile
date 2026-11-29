package com.tecsup.control360mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DemoNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun warehouseDemoOpensAnOrderAndShowsTheAssistantConfigurationState() {
        waitFor("Explorar demostración")
        compose.onNodeWithText("Explorar demostración").performScrollTo().performClick()
        waitFor("Hola, Alex")
        compose.onNodeWithText("Hola, Alex").assertIsDisplayed()
        compose.onNodeWithText("Pedidos", substring = false).performClick()
        waitFor("Actualizar")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("PED-1084"))
        compose.onNodeWithText("PED-1084").performClick()
        waitFor("Productos y cantidades")
        compose.onNodeWithText("Productos y cantidades").performScrollTo().assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("IA", substring = false).performClick()
        waitFor("Configuración pendiente")
        compose.onNodeWithText("Configuración pendiente").assertIsDisplayed()
    }
    private fun waitFor(text: String) {
        compose.waitUntil(8_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
}
