package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.Amber
import com.tecsup.control360mobile.viewmodel.*

@Composable
internal fun NewOrderScreen(
    model: NewOrderViewModel,
    customers: OrderCustomersViewModel,
    products: OrderProductsViewModel,
    openOrder: (Long) -> Unit,
) {
    val ui by model.state.collectAsStateWithLifecycle()
    val people by customers.state.collectAsStateWithLifecycle()
    val catalog by products.state.collectAsStateWithLifecycle()
    val draft = ui.draft
    val editable = !ui.sending && draft.requestKey == null && ui.createdId == null
    val created = ui.createdId
    var confirm by remember { mutableStateOf(false) }
    var choosingCustomer by rememberSaveable { mutableStateOf(draft.customer == null) }

    Column(Modifier.fillMaxSize().imePadding()) {
        ScreenList(Modifier.weight(1f)) {
            item("header") { PageTitle("Nuevo pedido", "Selecciona un cliente y los productos para almacén.") }
            if (created != null) {
                item("sent") {
                    StatePanel("Pedido enviado", "Almacén ya puede consultar el pedido.", R.drawable.ic_check,
                        action = "Ver estado", onClick = { openOrder(created) })
                }
            } else {
                item("customer") {
                    if (draft.customer != null && editable) {
                        SectionHeading("Cliente", if (choosingCustomer) "Cerrar búsqueda" else "Cambiar") {
                            choosingCustomer = !choosingCustomer
                        }
                    } else SectionHeading("Cliente")
                    draft.customer?.let { Text(it.name, style = MaterialTheme.typography.titleMedium) }
                }
                if (editable && choosingCustomer) {
                    item("customer-search") {
                        SearchBox(people.filters, { customers.filters(it, true) }, "Nombre o documento")
                    }
                    when (val content = people.content) {
                        is Content.Ready -> {
                            items(content.data.distinctBy { it.id }, key = { "customer-${it.id}" }) { customer ->
                                if (customer.id != draft.customer?.id) {
                                    Panel(onClick = {
                                        model.customer(customer)
                                        choosingCustomer = false
                                    }) { RowTitle(customer.name, customer.document) }
                                }
                            }
                            if (content.data.isEmpty()) item("no-customers") { Text("No se encontraron clientes.") }
                            item("more-customers") {
                                MoreButton(people.nextPage != null, people.loadingMore, people.moreError, customers::more)
                            }
                        }
                        else -> item("customer-status") { ContentPanel(content, customers::refresh) { _, _ -> } }
                    }
                }
                item("lines") { SectionHeading("Productos del pedido") }
                items(draft.lines, key = { "line-${it.productId}" }) { line ->
                    Panel {
                        RowTitle(line.name, "${line.sku} · ${money(line.price)} · ${line.stock} disponibles")
                        OutlinedTextField(
                            line.quantity, { model.quantity(line.productId, it.filter(Char::isDigit).take(5)) },
                            modifier = Modifier.fillMaxWidth(), label = { Text("Cantidad") }, enabled = editable,
                            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        if (editable) TextButton({ model.remove(line.productId) }) { Text("Quitar producto") }
                    }
                }
                if (editable) {
                    item("product-search") {
                        SearchBox(catalog.filters, { products.filters(it, true) }, "Producto, SKU o código")
                    }
                    when (val content = catalog.content) {
                        is Content.Ready -> {
                            if (content.cachedAt != null) item("catalog-cache") { CacheNotice(content.cachedAt) }
                            if (content.data.isEmpty()) item("no-products") { Text("No se encontraron productos.") }
                            items(content.data.distinctBy { it.id }, key = { "product-${it.id}" }) { product ->
                                val added = draft.lines.any { it.productId == product.id }
                                Panel {
                                    RowTitle(product.name, "${product.sku} · ${money(product.price)} · ${product.stock} disponibles")
                                    product.location?.let { Text(it) }
                                    TextButton(
                                        { model.add(product) },
                                        enabled = !added && content.cachedAt == null && product.active && product.stock > 0 && draft.lines.size < 30,
                                    ) { Text(if (added) "Agregado" else "Agregar al pedido") }
                                }
                            }
                            item("more-products") {
                                MoreButton(catalog.nextPage != null, catalog.loadingMore, catalog.moreError, products::more)
                            }
                        }
                        else -> item("product-status") { ContentPanel(content, products::refresh) { _, _ -> } }
                    }
                }
            }
        }
        if (created == null) {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    if (draft.requestKey != null && ui.error == null && !ui.sending) {
                        InfoLine("Hay un envío por confirmar. Reintenta el mismo pedido.", R.drawable.ic_warning, Amber)
                    }
                    ui.error?.let { InfoLine(it, R.drawable.ic_warning, Amber) }
                    PrimaryButton(
                        when {
                            ui.sending -> "Enviando pedido"
                            draft.requestKey != null -> "Reintentar envío"
                            else -> "Enviar al almacén"
                        },
                        { if (draft.requestKey == null) confirm = true else model.submit() },
                        Modifier.fillMaxWidth(), draft.valid && !ui.sending, ui.sending,
                    )
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Enviar el pedido") },
            text = { Text("Se reservarán las existencias y el pedido aparecerá en la cola del almacén.") },
            confirmButton = { TextButton({ confirm = false; model.submit() }) { Text("Enviar") } },
            dismissButton = { TextButton({ confirm = false }) { Text("Volver") } },
        )
    }
}
