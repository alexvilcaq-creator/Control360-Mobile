package com.tecsup.control360mobile

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.tecsup.control360mobile.data.repository.Access
import com.tecsup.control360mobile.data.repository.FirebaseOperations
import com.tecsup.control360mobile.domain.Role
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AssistantLiveTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun findsRealShelfAndRemembersProductForStockFollowUp() {
        val args = InstrumentationRegistry.getArguments()
        val role = args.getString("vendiaLiveRole")
        assumeTrue("Esta prueba se habilita con vendiaLiveRole y consume cuota real de Gemini.", !role.isNullOrBlank())
        val expectedRole = Role.fromCode(checkNotNull(role))
        val sku = requireNotNull(args.getString("vendiaLiveSku")) { "Especifica un SKU activo con ubicación registrada." }

        val app = ApplicationProvider.getApplicationContext<Control360Application>()
        assertEquals("vendia-e9ab7", FirebaseApp.getInstance().options.projectId)
        ActivityScenario.launch(MainActivity::class.java).use {
            val session = runBlocking {
                withTimeout(35_000L) { app.graph.sessions.access.filterIsInstance<Access.FirebaseActive>().first().session }
            }
            assertEquals(expectedRole, session.account.role)
            val repository = app.graph.repository(session) as FirebaseOperations
            val (product, shelf) = runBlocking {
                val product = repository.warehouseProducts().single { it.sku.equals(sku, ignoreCase = true) }
                val shelf = repository.warehouseLocations().value.single { it.id == product.locationId }
                product to shelf
            }

            val assistant = if (expectedRole == Role.ADMIN) hasText("IA") and hasClickAction()
            else hasText("Vendia IA") and hasClickAction()
            if (expectedRole == Role.ADMIN) {
                compose.waitUntil(30_000L) { compose.onAllNodes(assistant).fetchSemanticsNodes().isNotEmpty() }
            } else {
                compose.waitUntil(30_000L) { compose.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty() }
                compose.onNode(hasScrollToIndexAction()).performScrollToNode(assistant)
            }
            compose.onNode(assistant).performClick()
            val send = compose.onNodeWithContentDescription("Enviar pregunta")
            compose.waitUntil(30_000L) { compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().any { node ->
                !node.config.contains(SemanticsProperties.Disabled)
            } }

            compose.onNode(hasSetTextAction()).performTextInput(
                "Necesito retirar mercancía del almacén. ¿En qué estante localizo el artículo con SKU ${product.sku}?",
            )
            send.performClick()
            val link = hasText("Ver ${product.name} en el mapa") and hasClickAction()
            verifyInConversation(link)
            verifyInConversation(hasText(shelf.label, substring = true))

            compose.onNode(hasSetTextAction()).performTextInput("¿Y cuántas unidades disponibles hay ahora mismo de ese mismo artículo?")
            send.performClick()
            verifyInConversation(hasText("${product.name} (${product.sku}) · ${product.stock} disponibles ·", substring = true))
            verifyInConversation(link)
            compose.onNode(link).performClick()
            val focused = hasText("Estante ${shelf.aisleCode} · ${shelf.shelf}")
            compose.waitUntil(35_000L) { compose.onAllNodes(focused).fetchSemanticsNodes().isNotEmpty() }
            compose.onNode(focused).assertIsDisplayed()
        }
    }

    private fun verifyInConversation(matcher: SemanticsMatcher) {
        // The LazyColumn may keep a previous message outside its composed window.
        val thread = compose.onNode(hasScrollToIndexAction())
        compose.waitUntil(95_000L) {
            try {
                thread.performScrollToNode(matcher)
                true
            } catch (_: AssertionError) {
                false
            }
        }
        compose.onNode(matcher).assertIsDisplayed()
    }
}
