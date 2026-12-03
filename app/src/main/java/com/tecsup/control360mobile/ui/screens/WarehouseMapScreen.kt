package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.WarehouseProduct
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.Content
import com.tecsup.control360mobile.viewmodel.WarehouseMapViewModel

@Composable
internal fun WarehouseMapScreen(viewModel: WarehouseMapViewModel, demo: Boolean, openProduct: (Long) -> Unit) {
    val locationState by viewModel.locations.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val selection by viewModel.selectedId.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val matches by viewModel.matches.collectAsStateWithLifecycle()
    val locations = (locationState as? Content.Ready)?.data.orEmpty()
    val plan = remember(locations) { WarehousePlanLayout(locations) }
    val byId = remember(locations) { locations.associateBy { it.id } }
    val selected = byId[selection]
    val listState = rememberLazyListState()
    val focus = LocalFocusManager.current
    var focusRequest by rememberSaveable { mutableIntStateOf(if (viewModel.opensAtShelf) 1 else 0) }
    var returningFromProduct by rememberSaveable { mutableStateOf(false) }
    val showProduct: (Long) -> Unit = { id ->
        returningFromProduct = true
        openProduct(id)
    }
    fun locateShelf(id: Long) {
        focus.clearFocus()
        viewModel.select(id)
        viewModel.search("")
        focusRequest++
        listState.requestScrollToItem(0)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (returningFromProduct) {
            viewModel.loadCatalog()
            returningFromProduct = false
        }
    }

    ScreenList(Modifier.imePadding(), state = listState) {
        item("search") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeading("Buscar producto", "Actualizar", viewModel::refresh)
                SearchBox(query, viewModel::search, "Nombre del producto o SKU")
                if (demo) Tag("Datos de demostración", Sky, dot = false)
            }
        }
        if (query.isNotBlank()) {
            when (val data = catalog) {
                is Content.Ready -> {
                    if (matches.isEmpty()) item("no-matches") {
                        StatePanel("Sin coincidencias", "Busca por nombre o SKU del producto.", R.drawable.ic_search)
                    }
                    items(matches, key = { "search/${it.id}" }, contentType = { "map-product" }) { product ->
                        val location = byId[product.locationId]
                        val label = location?.label ?: product.locationLabel?.takeIf(String::isNotBlank)
                            ?: if (product.locationId == null) "Sin ubicación asignada" else "Estante fuera del plano"
                        MapProductRow(product, label, color = if (location != null) Sky else Mist) {
                            if (location == null) {
                                focus.clearFocus()
                                showProduct(product.id)
                            } else {
                                locateShelf(location.id)
                            }
                        }
                    }
                    if (locationState !is Content.Ready) item("location-status") {
                        ContentPanel(locationState, viewModel::loadLocations) { _, _ -> }
                    }
                }
                else -> item("search-status") { ContentPanel(data, viewModel::loadCatalog) { _, _ -> } }
            }
        } else {
            if (viewModel.opensAtShelf && locationState is Content.Ready && selected == null) {
                item("shelf-unavailable") {
                    InfoLine("El estante solicitado no aparece en el plano. Busca el producto por nombre o SKU.", tint = Amber)
                }
            }
            if (selected != null) {
                item("selected") {
                    Panel(color = PanelHigh, padding = 10.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            IconTile(R.drawable.ic_map, Amber, 34.dp)
                            RowTitle("Estante ${selected.aisleCode} · ${selected.shelf}", selected.label, Modifier.weight(1f))
                        }
                    }
                }
            }
            when (val data = locationState) {
                is Content.Ready -> {
                    item("plan") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CacheNotice(data.cachedAt)
                            WarehousePlan(plan, selected, focusRequest, viewModel::select)
                            if (locations.isEmpty()) {
                                InfoLine("Los estantes registrados por Administración aparecerán en el plano.")
                            } else if (selected == null && plan.zones.any { zone -> zone.racks.any { it.locations.isNotEmpty() } }) {
                                Text("Toca un estante para ver su contenido.", color = Mist, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                else -> item("map-status") { ContentPanel(data, viewModel::loadLocations) { _, _ -> } }
            }

            if (selected != null) {
                if (plan.rackFor(selected.id) == null) item("outside-plan") {
                    InfoLine("Esta ubicación está registrada fuera del plano de las zonas A a D.", tint = Sky)
                }
                when (val data = catalog) {
                    is Content.Ready -> {
                        val products = data.data.at(selected.id)
                        if (products.isEmpty()) item("empty-shelf") {
                            StatePanel("Estante sin productos", "El catálogo no tiene artículos asignados a este estante.", R.drawable.ic_package)
                        } else {
                            item("shelf-count") { SectionHeading(if (products.size == 1) "1 producto" else "${products.size} productos") }
                            items(products, key = { "shelf/${it.id}" }, contentType = { "map-product" }) { product ->
                                MapProductRow(product, null, Mist) { showProduct(product.id) }
                            }
                        }
                    }
                    else -> item("shelf-status") { ContentPanel(data, viewModel::loadCatalog) { _, _ -> } }
                }
            }
            if (plan.additionalLocations.isNotEmpty()) {
                item("additional-heading") { SectionHeading("Ubicaciones adicionales") }
                items(plan.additionalLocations, key = { "location/${it.id}" }) { location ->
                    Panel(onClick = { locateShelf(location.id) }, padding = 12.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            IconTile(R.drawable.ic_map, Sky, 34.dp)
                            Text(location.label, modifier = Modifier.weight(1f))
                            Glyph(R.drawable.ic_next, tint = Sky)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapProductRow(product: WarehouseProduct, location: String?, color: Color, onClick: () -> Unit) {
    Panel(onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconTile(R.drawable.ic_package, color, 36.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                RowTitle(product.name, product.sku)
                if (location != null) Text(location, color = color, style = MaterialTheme.typography.bodySmall)
            }
            Tag("${product.stock} u.", if (product.stock == 0) Amber else Emerald, dot = false)
            Glyph(R.drawable.ic_next, tint = Mist)
        }
    }
}

@Composable
internal fun WarehouseMapLink(onOpen: () -> Unit) {
    Panel(onClick = onOpen, padding = 12.dp, color = PanelHigh) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconTile(R.drawable.ic_map, Sky, 42.dp)
            RowTitle("Mapa del almacén", "Encuentra productos por zona, pasillo y estante", Modifier.weight(1f))
            Glyph(R.drawable.ic_next, tint = Sky)
        }
    }
}
