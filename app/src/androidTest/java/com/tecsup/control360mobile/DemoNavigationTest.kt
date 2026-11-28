package com.tecsup.control360mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
        compose.onNodeWithText("Explorar demostración").performScrollTo().performClick()
        compose.onNodeWithText("Hola, Alex").assertIsDisplayed()
        compose.onNodeWithText("Pedidos", substring = false).performClick()
        compose.onNodeWithText("PED-1084").performScrollTo().performClick()
        compose.onNodeWithText("Productos y cantidades").performScrollTo().assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("IA", substring = false).performClick()
        compose.onNodeWithText("Configuración pendiente").assertIsDisplayed()
    }
}
