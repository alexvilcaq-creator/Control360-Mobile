package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.Product
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.Content
import com.tecsup.control360mobile.viewmodel.InventoryViewModel
import com.tecsup.control360mobile.viewmodel.ProductViewModel

@Composable
internal fun InventoryScreen(
    viewModel: InventoryViewModel,
    open: (Long) -> Unit,
    scanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    ScreenColumn(modifier) {
        PageTitle("Inventario", "Consulta existencias y ubicaciones en el almacén.")
        Panel(onClick = scanner, color = PanelHigh) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(R.drawable.ic_scan, Emerald, 45.dp)
                RowTitle("Escanear código", "Consulta por código de barras o SKU", Modifier.weight(1f))
                Glyph(R.drawable.ic_next, tint = Emerald)
            }
        }
        SearchBox(state.filters.query, { viewModel.filters(state.filters.copy(query = it), true) }, "Producto, SKU o código")
        FilterRow {
            SelectFilter("Stock bajo", state.filters.low) { viewModel.filters(state.filters.copy(low = !state.filters.low)) }
            SelectFilter("Todas las categorías", state.filters.category == null) {
                viewModel.filters(state.filters.copy(category = null))
            }
            (categories as? Content.Ready)?.data?.forEach { category ->
                SelectFilter(category.name, state.filters.category == category.id) {
                    viewModel.filters(state.filters.copy(category = category.id))
                }
            }
        }
        if (categories is Content.Failed) {
            OutlinedButton(viewModel::loadCategories) { Text("Recargar categorías") }
        }
        ContentPanel(state.content, viewModel::refresh) { products, cachedAt ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CacheNotice(cachedAt)
                SectionHeading("${state.total} productos", "Actualizar", viewModel::refresh)
                if (products.isEmpty()) {
                    StatePanel("Sin productos", "Prueba otro nombre, SKU o filtro.", R.drawable.ic_inventory)
                }
                products.forEach { item -> ProductCard(item) { open(item.id) } }
                MoreButton(state.nextPage != null, state.loadingMore, state.moreError, viewModel::more)
            }
        }
    }
}

@Composable
internal fun ProductCard(product: Product, onClick: () -> Unit) {
    val tint = when {
        product.stock == 0 -> Coral
        product.lowStock -> Amber
        else -> Emerald
    }
    Panel(onClick = onClick) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(R.drawable.ic_inventory, Sky)
            RowTitle(product.name, "${product.sku} · ${product.category}", Modifier.weight(1f))
            Glyph(R.drawable.ic_next, tint = Mist)
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Border.copy(alpha = 0.65f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Tag("${product.stock} u.", tint)
            Glyph(R.drawable.ic_location, modifier = Modifier.size(16.dp), tint = Sky)
            Text(product.location ?: "Sin ubicación", color = Mist, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun ProductDetailScreen(viewModel: ProductViewModel, canAdjust: Boolean, modifier: Modifier = Modifier) {
    val state by viewModel.detail.collectAsStateWithLifecycle()
    var adjust by rememberSaveable { mutableStateOf(false) }
    ScreenColumn(modifier) {
        ContentPanel(state.content, viewModel::refresh) { product, cachedAt ->
            Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
                CacheNotice(cachedAt)
                Panel(color = PanelHigh) {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        IconTile(R.drawable.ic_inventory, Sky, 49.dp)
                        PageTitle(product.name, "${product.sku} · ${product.category}")
                        if (!product.active) Tag("Inactivo", Mist)
                        else if (product.stock == 0) Tag("Sin stock", Coral)
                        else if (product.lowStock) Tag("Stock bajo", Amber)
                        else Tag("Disponible")
                    }
                }
                Panel {
                    Text("Existencias", style = MaterialTheme.typography.titleLarge)
                    Text("${product.stock} unidades", style = MaterialTheme.typography.headlineMedium, color = Emerald)
                    Spacer(Modifier.height(6.dp))
                    DataRow("Stock mínimo", "${product.minimum} u.")
                    DataRow("Ubicación", product.location ?: "Sin ubicación", R.drawable.ic_location)
                    DataRow("Actualización", formatDate(product.updated), R.drawable.ic_history)
                }
                Panel {
                    Text("Ficha del producto", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    DataRow("SKU", product.sku)
                    DataRow("Código de barras", product.barcode ?: "Sin código", R.drawable.ic_barcode)
                    DataRow("Categoría", product.category)
                    DataRow("Precio unitario", money(product.price))
                    if (product.description.isNotBlank()) {
                        HorizontalDivider(Modifier.padding(vertical = 9.dp), color = Border)
                        Text(product.description, style = MaterialTheme.typography.bodyMedium, color = Mist)
                    }
                }
                if (state.feedback != null) InfoLine(state.feedback.orEmpty(), R.drawable.ic_check, Emerald)
                if (state.error != null) InfoLine(state.error.orEmpty(), R.drawable.ic_warning, Coral)
                if (canAdjust && cachedAt == null) {
                    PrimaryButton("Ajustar stock", { adjust = true }, Modifier.fillMaxWidth(), busy = state.busy, icon = R.drawable.ic_tune)
                }
                OutlinedButton(viewModel::refresh, Modifier.fillMaxWidth(), enabled = !state.busy) { Text("Actualizar ficha") }
            }
        }
    }
    if (adjust) {
        StockDialog({ adjust = false }) { delta, reason ->
            adjust = false
            viewModel.adjust(delta, reason)
        }
    }
}

@Composable
private fun StockDialog(dismiss: () -> Unit, confirm: (Int, String) -> Unit) {
    var add by rememberSaveable { mutableStateOf(true) }
    var amount by rememberSaveable { mutableStateOf("") }
    var reason by rememberSaveable { mutableStateOf("") }
    val validAmount = amount.toIntOrNull()?.takeIf { it > 0 }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Ajustar stock") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    SelectFilter("Añadir", add) { add = true }
                    SelectFilter("Retirar", !add) { add = false }
                }
                OutlinedTextField(
                    amount, { amount = it.filter(Char::isDigit).take(10) }, label = { Text("Unidades") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                OutlinedTextField(reason, { reason = it.take(200) }, label = { Text("Motivo") }, maxLines = 3)
            }
        },
        confirmButton = {
            TextButton(
                { validAmount?.let { confirm(if (add) it else -it, reason) } },
                enabled = validAmount != null && reason.isNotBlank(),
            ) { Text("Confirmar ajuste") }
        },
        dismissButton = { TextButton(dismiss) { Text("Volver") } },
    )
}
