package com.tecsup.control360mobile

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DemoNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @After
    fun closeDemoSession() = runBlocking<Unit> {
        val sessions = ApplicationProvider.getApplicationContext<Control360Application>().graph.sessions
        if (sessions.current?.isDemo == true) sessions.signOut()
    }

    @Test
    fun warehousePreparesAssignedOrdersAndReportsAnIncident() {
        clickInColumn("Explorar demostración")
        waitFor("Hola, Alex")
        compose.onNodeWithText("Cobros").assertDoesNotExist()
        compose.onNodeWithText("Personal").assertDoesNotExist()
        click("Preparación")
        click("Mis asignados")
        openRow("PED-1083")
        waitFor("Productos y cantidades")
        compose.onNodeWithText("Marcar como listo").assertExists()
        compose.onNodeWithText("Asignar operario").assertDoesNotExist()
        compose.onNodeWithText("Registrar cobro").assertDoesNotExist()
        back()
        click("Incidencias")
        waitFor("Mis incidencias")
        click("Reportar incidencia")
        waitFor("Reportar problema general")
        compose.onNode(hasSetTextAction()).performTextInput("Revisión de estante de prueba")
        click("Enviar reporte")
        waitFor("Incidencia registrada.")
        compose.onNodeWithText("Revisar incidencia").assertDoesNotExist()
        click("Inicio")
        clickInColumn("Control360 IA")
        waitFor("Configuración pendiente")
        compose.onNodeWithText("Configuración pendiente").assertIsDisplayed()
    }

    @Test
    fun sellerCollectsAnOwnOrderAndAdministrationCanReviewIt() {
        enterDemo("Ventas")
        waitFor("Hola, Lucía")
        compose.onNodeWithText("Incidencias").assertDoesNotExist()
        compose.onNodeWithText("Personal").assertDoesNotExist()
        click("Ventas")
        openRow("PED-1080")
        waitFor("Confirmar entrega")
        compose.onNodeWithText("Aceptar pedido").assertDoesNotExist()
        clickInColumn("Registrar cobro")
        click("Yape")
        click("Confirmar cobro")
        waitFor("Cobro registrado.")
        compose.onNodeWithText("Anular cobro").assertDoesNotExist()
        back()
        click("Cobros")
        waitFor("Mis cobros")
        openRow("PED-1080")
        waitFor("Pagado")
        back()
        compose.onNodeWithContentDescription("Perfil y ajustes").performClick()
        clickInColumn("Cerrar sesión")
        compose.onNode(hasText("Cerrar sesión") and hasClickAction() and hasAnyAncestor(isDialog())).performClick()

        enterDemo("Administración")
        waitFor("Hola, Carla")
        compose.onNodeWithText("Mi jornada").assertDoesNotExist()
        click("Personal")
        waitFor("Asistencia del personal")
        compose.onNodeWithText("Solicitar entrada").assertDoesNotExist()
        click("Inicio")
        clickInColumn("Historial de cobros")
        openRow("PED-1080")
        waitFor("Anular cobro")
        compose.onNodeWithText("Anular cobro").assertExists()
    }

    private fun enterDemo(role: String) {
        clickInColumn("Iniciar sesión")
        clickInColumn("Probar con datos de ejemplo")
        clickInColumn(role)
    }

    private fun openRow(label: String) {
        waitFor("Actualizar")
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(label))
        click(label)
    }

    private fun click(label: String) {
        waitFor(label)
        compose.onNode(hasText(label) and hasClickAction()).performClick()
    }

    private fun clickInColumn(label: String) {
        waitFor(label)
        compose.onNodeWithText(label).performScrollTo().performClick()
    }

    private fun back() = compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

    private fun waitFor(text: String) {
        compose.waitUntil(20_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }
}
