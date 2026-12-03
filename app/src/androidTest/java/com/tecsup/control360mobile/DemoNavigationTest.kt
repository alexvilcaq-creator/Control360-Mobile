package com.tecsup.control360mobile

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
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
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tecsup.control360mobile.domain.Role
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotEquals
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
    fun loginOpensDirectlyAndReturnsFromServerSettings() {
        val app = ApplicationProvider.getApplicationContext<Control360Application>()
        if (app.graph.firebaseAccounts != null) {
            waitFor("Correo electrónico")
            compose.onNodeWithText("Configurar servidor").assertDoesNotExist()
            compose.onNodeWithText("Contraseña").assertExists()
            compose.onNodeWithText("Probar con datos de ejemplo").assertDoesNotExist()
            clickInColumn("¿Olvidaste tu contraseña?")
            waitFor("Restablecer contraseña")
            return
        }
        waitFor("Usuario o correo")
        compose.onNodeWithText("Iniciar sesión").assertIsDisplayed()
        compose.onNodeWithText("Contraseña").performScrollTo().assertIsDisplayed()
        clickInColumn("Configurar servidor")
        waitFor("Dirección del servidor")
        compose.activityRule.scenario.recreate()
        waitFor("Dirección del servidor")
        back()
        waitFor("Usuario o correo")
        compose.onNodeWithText("Contraseña").assertExists()
    }

    @Test
    fun warehousePreparesAssignedOrdersAndReportsAnIncident() {
        enterDemo("Almacén")
        waitFor("Panel de almacén")
        compose.onNodeWithText("Vendia").assertIsDisplayed()
        compose.onNodeWithText("Hola,", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Perfil y ajustes").performClick()
        waitFor("Operario de almacén")
        compose.onNodeWithText("Alex", substring = true).assertDoesNotExist()
        back()
        compose.onNodeWithText("Cobros").assertDoesNotExist()
        compose.onNodeWithText("Cuentas").assertDoesNotExist()
        compose.onNodeWithText("Gestionar cuentas").assertDoesNotExist()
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
        clickInColumn("Vendia IA")
        waitFor("Disponible con una cuenta conectada")
        compose.onNodeWithText("Disponible con una cuenta conectada").assertIsDisplayed()
    }

    @Test
    fun sellerCollectsAnOwnOrderAndAdministrationCanReviewIt() {
        enterDemo("Ventas")
        waitFor("Panel de ventas")
        compose.onNodeWithText("Incidencias").assertDoesNotExist()
        compose.onNodeWithText("Cuentas").assertDoesNotExist()
        compose.onNodeWithText("Gestionar cuentas").assertDoesNotExist()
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
        waitFor("Panel de administración")
        compose.onNodeWithText("Mi jornada").assertDoesNotExist()
        compose.onNodeWithText("Añadir pedido").assertDoesNotExist()
        compose.onNodeWithText("Gestionar cuentas").assertIsDisplayed().performClick()
        waitFor("Cuentas de Ventas y Almacén")
        click("Pedidos")
        waitFor("Gestión de pedidos")
        compose.onNode(hasText("Añadir pedido") or hasText("Nuevo pedido")).assertDoesNotExist()
        click("Cuentas")
        waitFor("Cuentas de Ventas y Almacén")
        clickInColumn("Consultar asistencias de ejemplo")
        waitFor("Asistencia del personal")
        back()
        compose.onNodeWithText("Solicitar entrada").assertDoesNotExist()
        click("Inicio")
        clickInColumn("Historial de cobros")
        openRow("PED-1080")
        waitFor("Anular cobro")
        compose.onNodeWithText("Anular cobro").assertExists()
    }

    @Test
    fun salesProfileMapZoomsAndLocatesTheProductInItsRegisteredShelf() {
        enterDemo("Ventas")
        waitFor("Panel de ventas")
        compose.onNodeWithContentDescription("Perfil y ajustes").performClick()
        clickInColumn("Mapa del almacén")
        waitFor("Buscar producto")
        waitFor("Plano del almacén")
        val map = compose.onNodeWithContentDescription("Plano interactivo del almacén")
        val initialZoom = map.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        map.performTouchInput {
            pinch(
                start0 = center - Offset(36f, 38f), end0 = center - Offset(78f, 80f),
                start1 = center + Offset(36f, 38f), end1 = center + Offset(78f, 80f),
            )
        }
        assertNotEquals(initialZoom, map.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        map.performTouchInput { swipe(center + Offset(0f, 35f), center - Offset(0f, 55f)) }
        compose.onNodeWithContentDescription("Restablecer plano").performClick()
        compose.onNodeWithContentDescription("Pasillo B2 · fila inferior").performClick()
        waitFor("Estantes del pasillo B2")
        click("Zona B · Pasillo 02 · Estante E1")
        val shelf = compose.onNodeWithContentDescription("Zona B · Pasillo 02 · Estante E1")
        shelf.assertIsSelected()
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("Agua mineral · 625 ml"))
        compose.onNodeWithText("Agua mineral · 625 ml").assertIsDisplayed()
        compose.onNodeWithText("Té helado · 500 ml").assertDoesNotExist()

        list.performScrollToIndex(0)
        compose.onNode(hasSetTextAction()).performTextInput("BEB-002")
        click("Agua mineral · 625 ml")
        waitFor("Plano del almacén")
        compose.onNodeWithText("Estante B2 · E1").assertIsDisplayed()
        shelf.assertIsSelected()
        assertNotEquals(initialZoom, map.fetchSemanticsNode().config[SemanticsProperties.StateDescription])

        click("Sedes")
        waitFor("Tiendas, sucursales y almacenes")
        compose.onNodeWithContentDescription("Plano interactivo del almacén").assertDoesNotExist()
        click("Almacén")
        waitFor("Estante B2 · E1")
        shelf.assertIsSelected()
    }

    @Test
    fun warehouseOrderLinksEachProductToItsOwnShelf() {
        enterDemo("Almacén")
        waitFor("Panel de almacén")
        click("Preparación")
        compose.onNodeWithText("Añadir pedido").assertDoesNotExist()
        openRow("PED-1084")
        waitFor("Productos y cantidades")
        compose.onNodeWithText("Compartir lista de preparación").assertExists()

        val shelfLabels = listOf("Zona A · Pasillo 01 · Estante E2", "Zona C · Pasillo 01 · Estante E3")
        for ((label, name) in shelfLabels.zip(listOf("Estante A1 · E2", "Estante C1 · E3"))) {
            clickInColumn(label)
            waitFor(name)
            compose.onNodeWithText(name).assertIsDisplayed()
            compose.onNodeWithContentDescription(label).assertIsSelected()
            back()
            waitFor("Productos y cantidades")
        }
    }

    @Test
    fun sellerSendsAnOrderInThePracticeWorkspace() {
        enterDemo("Ventas")
        waitFor("Panel de ventas")
        compose.onNodeWithText("Añadir pedido").assertIsDisplayed()
        click("Ventas")
        waitFor("Mis pedidos")
        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToNode(hasText("PED-1080"))
        compose.onNodeWithText("Añadir pedido").assertIsDisplayed()
        click("Añadir pedido")
        waitFor("Mercado Central")
        list.performScrollToNode(hasText("Mercado Central"))
        click("Mercado Central")
        list.performScrollToNode(hasText("Producto, SKU o código"))
        compose.onNode(hasSetTextAction() and hasText("Producto, SKU o código")).performTextInput("ABA-001")
        waitFor("Agregar al pedido")
        list.performScrollToNode(hasText("Agregar al pedido"))
        click("Agregar al pedido")
        click("Enviar al almacén")
        click("Enviar")
        waitFor("Pedido enviado")
        compose.onNodeWithText("PED-1085 · Pendiente").assertIsDisplayed()
        click("Ver pedido")
        waitFor("Detalle del pedido")
        waitFor("PED-1085")
        back()
        waitFor("Añadir pedido")
        list.performScrollToNode(hasText("PED-1085"))
        compose.onNodeWithText("PED-1085").assertIsDisplayed()
    }

    private fun enterDemo(role: String) {
        waitFor("Iniciar sesión")
        val sessions = ApplicationProvider.getApplicationContext<Control360Application>().graph.sessions
        runBlocking { sessions.demo(Role.entries.single { it.label == role }) }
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
