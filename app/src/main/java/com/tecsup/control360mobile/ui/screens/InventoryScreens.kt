package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.Content
import com.tecsup.control360mobile.viewmodel.InventoryViewModel
import com.tecsup.control360mobile.viewmodel.ProductViewModel

@Composable
internal fun InventoryScreen(
    viewModel: InventoryViewModel,
    role: Role,
    open: (Long) -> Unit,
    scanner: () -> Unit,
    warehouseMap: () -> Unit,
    modifier: Modifier = Modifier,
    createProduct: (() -> Unit)? = null,
    catalogSettings: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val (title, subtitle) = when (role) {
        Role.ADMIN -> "Control de inventario" to "Supervisa existencias y registra ajustes de stock."
        Role.SELLER -> "Catálogo de ventas" to "Consulta productos activos, precios y disponibilidad."
        Role.WAREHOUSE -> "Inventario de almacén" to "Encuentra existencias por zona, pasillo y estante."
    }
    ScreenList(modifier) {
        item("header") {
            IllustratedHeader(
                title, subtitle,
                if (role == Role.SELLER) R.drawable.art_storefront else R.drawable.warehouse_hero,
                R.drawable.ic_inventory,
            )
        }
        if (createProduct != null) item("new-product") {
            PrimaryButton("Registrar producto", createProduct, Modifier.fillMaxWidth(), icon = R.drawable.ic_inventory)
        }
        if (catalogSettings != null) item("catalog-settings") {
            OutlinedButton(catalogSettings, Modifier.fillMaxWidth()) { Text("Categorías y ubicaciones") }
        }
        if (role != Role.SELLER) item("warehouse-map") { WarehouseMapLink(warehouseMap) }
        item("scan") {
            Panel(onClick = scanner, color = PanelHigh) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconTile(R.drawable.ic_scan, Emerald, 45.dp)
                    RowTitle("Escanear código", "Consulta por código de barras o SKU", Modifier.weight(1f))
                    Glyph(R.drawable.ic_next, tint = Emerald)
                }
            }
        }
        if (role != Role.SELLER) item("catalog") {
            SectionHeading("Productos")
        }
        item("search") {
            SearchBox(state.filters.query, { viewModel.filters(state.filters.copy(query = it), true) }, "Producto, SKU o código")
        }
        item("filters") {
            FilterRow {
                if (role != Role.SELLER) {
                    SelectFilter("Stock bajo", state.filters.low) { viewModel.filters(state.filters.copy(low = !state.filters.low)) }
                }
                SelectFilter("Todas las categorías", state.filters.category == null) {
                    viewModel.filters(state.filters.copy(category = null))
                }
                (categories as? Content.Ready)?.data?.forEach { category ->
                    SelectFilter(category.name, state.filters.category == category.id) {
                        viewModel.filters(state.filters.copy(category = category.id))
                    }
                }
            }
        }
        if (categories is Content.Failed) {
            item("categories-error") {
                OutlinedButton(viewModel::loadCategories) { Text("Recargar categorías") }
            }
        }
        when (val content = state.content) {
            is Content.Ready -> {
                item("summary") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CacheNotice(content.cachedAt)
                        SectionHeading("${state.total} productos", "Actualizar", viewModel::refresh)
                    }
                }
                if (content.data.isEmpty()) {
                    item("empty") {
                        StatePanel("Sin productos", "Prueba otro nombre, SKU o filtro.", R.drawable.ic_inventory)
                    }
                }
                items(content.data.distinctBy { it.id }, key = { it.id }, contentType = { "product" }) { product ->
                    ProductCard(product, role) { open(product.id) }
                }
                item("more") {
                    MoreButton(state.nextPage != null, state.loadingMore, state.moreError, viewModel::more)
                }
            }

            Content.Loading, is Content.Failed -> item("status") {
                ContentPanel(content, viewModel::refresh) { _, _ -> }
            }
        }
    }
}

@Composable
internal fun ProductCard(product: Product, role: Role, onClick: () -> Unit) {
    val tint = when {
        product.stock == 0 -> Coral
        product.lowStock -> Amber
        else -> Emerald
    }
    Panel(onClick = onClick, padding = 12.dp) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ProductPicture(product.photoUrl, product.category, Modifier.size(70.dp), sku = product.sku)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                RowTitle(product.name, "${product.sku} · ${product.category}")
                Tag("${product.stock} u.", tint)
            }
            Glyph(R.drawable.ic_next, modifier = Modifier.size(17.dp), tint = Mist)
        }
        if (role == Role.SELLER) {
            Spacer(Modifier.height(8.dp))
            Text(money(product.price), color = Emerald, style = MaterialTheme.typography.titleMedium)
        } else {
            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Border.copy(alpha = .54f))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ic_location, modifier = Modifier.size(15.dp), tint = Sky)
                Text(product.location ?: "Sin ubicación de almacén", color = Mist, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun ProductDetailScreen(
    viewModel: ProductViewModel,
    role: Role,
    onIncident: ((Long) -> Unit)?,
    onWarehouseMap: (Long) -> Unit,
    modifier: Modifier = Modifier,
    editProduct: (() -> Unit)? = null,
    stockHistory: (() -> Unit)? = null,
) {
    val state by viewModel.detail.collectAsStateWithLifecycle()
    var adjust by rememberSaveable { mutableStateOf(false) }
    ScreenColumn(modifier) {
        ContentPanel(state.content, viewModel::refresh) { product, cachedAt ->
            Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
                CacheNotice(cachedAt)
                Panel(color = PanelHigh, padding = 13.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        ProductPicture(
                            product.photoUrl, product.category,
                            Modifier.fillMaxWidth().height(194.dp), labelReference = true, sku = product.sku,
                        )
                        PageTitle(product.name, "${product.sku} · ${product.category}")
                        if (role == Role.SELLER) Text(money(product.price), color = Emerald, style = MaterialTheme.typography.headlineSmall)
                        if (!product.active) Tag("Inactivo", Mist)
                        else if (product.stock == 0) Tag("Sin stock", Coral)
                        else if (product.lowStock) Tag("Stock bajo", Amber)
                        else Tag("Disponible")
                    }
                }
                Panel {
                    Text("Existencias", style = MaterialTheme.typography.titleLarge)
                    val stockColor = if (product.stock == 0) Coral else if (product.lowStock) Amber else Emerald
                    Text("${product.stock} unidades", style = MaterialTheme.typography.headlineMedium, color = stockColor)
                    val scale = maxOf(product.stock, product.minimum).coerceAtLeast(1)
                    Spacer(Modifier.height(6.dp))
                    Box(Modifier.fillMaxWidth().height(5.dp).background(Border, CircleShape)) {
                        Box(Modifier.fillMaxWidth((product.stock.toFloat() / scale).coerceIn(0f, 1f))
                            .fillMaxHeight().background(stockColor, CircleShape))
                    }
                    if (role != Role.SELLER) DataRow("Stock mínimo", "${product.minimum} u.")
                    DataRow("Actualización", formatDate(product.updated), R.drawable.ic_history)
                }
                if (role != Role.SELLER || product.location != null) {
                    WarehouseLocationPanel(product.location, product.locationId?.let { id -> { onWarehouseMap(id) } })
                }
                Panel {
                    Text("Ficha del producto", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    DataRow("SKU", product.sku)
                    DataRow("Código de barras", product.barcode ?: "Sin código", R.drawable.ic_barcode)
                    DataRow("Categoría", product.category)
                    if (role == Role.ADMIN) DataRow("Precio unitario", money(product.price))
                    if (product.description.isNotBlank()) {
                        HorizontalDivider(Modifier.padding(vertical = 9.dp), color = Border)
                        Text(product.description, style = MaterialTheme.typography.bodyMedium, color = Mist)
                    }
                }
                if (state.feedback != null) InfoLine(state.feedback.orEmpty(), R.drawable.ic_check, Emerald)
                if (state.error != null) InfoLine(state.error.orEmpty(), R.drawable.ic_warning, Coral)
                if (role == Role.ADMIN && cachedAt == null) {
                    PrimaryButton("Ajustar stock", { adjust = true }, Modifier.fillMaxWidth(), busy = state.busy, icon = R.drawable.ic_tune)
                }
                if (editProduct != null && cachedAt == null) {
                    OutlinedButton(editProduct, Modifier.fillMaxWidth(), enabled = !state.busy) { Text("Editar producto") }
                }
                if (stockHistory != null) {
                    OutlinedButton(stockHistory, Modifier.fillMaxWidth()) { Text("Ver movimientos de stock") }
                }
                if (onIncident != null && cachedAt == null) {
                    OutlinedButton({ onIncident(product.id) }, Modifier.fillMaxWidth(), enabled = !state.busy) {
                        Text("Reportar incidencia")
                    }
                }
                OutlinedButton(viewModel::refresh, Modifier.fillMaxWidth(), enabled = !state.busy) { Text("Actualizar ficha") }
            }
        }
    }
    if (adjust && role == Role.ADMIN) {
        StockDialog({ adjust = false }) { delta, reason ->
            adjust = false
            viewModel.adjust(delta, reason)
        }
    }
}

@Composable
private fun WarehouseLocationPanel(location: String?, openMap: (() -> Unit)?) {
    val parts = location.orEmpty().split('/', '·').map(String::trim)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(R.drawable.ic_inventory, Sky, 36.dp)
            Text("Ubicación en almacén", style = MaterialTheme.typography.titleLarge)
        }
        Spacer(Modifier.height(12.dp))
        if (parts.size == 3 && parts.all(String::isNotBlank)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Zona", "Pasillo", "Estante").zip(parts).forEach { (label, value) ->
                    Column(
                        Modifier.weight(1f).background(Navy, MaterialTheme.shapes.medium).padding(9.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(label, color = Mist, style = MaterialTheme.typography.labelSmall)
                        Text(value, color = Sky, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        } else {
            Text(location?.takeIf(String::isNotBlank) ?: "Sin ubicación asignada", color = Mist)
        }
        if (openMap != null) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(openMap, Modifier.fillMaxWidth()) { Text("Ver estante en el mapa") }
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
