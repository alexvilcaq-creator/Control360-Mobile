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
import com.tecsup.control360mobile.domain.*
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.*

@Composable
internal fun ProductEditorScreen(model: ProductEditorViewModel, open: (Long) -> Unit) {
    val state by model.detail.collectAsStateWithLifecycle()
    ScreenColumn {
        ContentPanel(state.content, model::refresh) { data, cachedAt ->
            val product = data.product
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PageTitle(if (product == null) "Registrar producto" else "Editar producto", "Ficha de inventario")
                if (state.feedback != null && product != null) {
                    StatePanel("Producto guardado", product.name, R.drawable.ic_check, Emerald,
                        "Ver ficha", { open(product.id) })
                } else {
                    CacheNotice(cachedAt)
                    ProductForm(data, state.busy, cachedAt == null, model::save)
                    state.error?.let { InfoLine(it, R.drawable.ic_warning, Amber) }
                }
            }
        }
    }
}

@Composable
private fun ProductForm(data: ProductEditorData, busy: Boolean, allowSave: Boolean, save: (ProductInput) -> Unit) {
    val product = data.product
    var sku by rememberSaveable { mutableStateOf(product?.sku.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(product?.name.orEmpty()) }
    var barcode by rememberSaveable { mutableStateOf(product?.barcode.orEmpty()) }
    var description by rememberSaveable { mutableStateOf(product?.description.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(product?.categoryId) }
    var location by rememberSaveable { mutableStateOf(product?.locationId) }
    var price by rememberSaveable { mutableStateOf(product?.price.orEmpty()) }
    var minimum by rememberSaveable { mutableStateOf(product?.minimum?.toString() ?: "0") }
    var active by rememberSaveable { mutableStateOf(product?.active ?: true) }
    val cost = price.trim().replace(',', '.').takeIf { it.matches(Regex("[0-9]{1,10}(\\.[0-9]{1,2})?")) }
    val threshold = minimum.trim().toIntOrNull()?.takeIf { it >= 0 }
    val selectedCategory = category

    Panel {
        AdminField("SKU", sku, 50) { sku = it }
        AdminField("Nombre", name, 160) { name = it }
        AdminField("Código de barras", barcode, 64) { barcode = it }
        OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Descripción") })
        ChoiceMenu("Categoría", data.categories, selectedCategory, { it.id }, { it.name }) { category = it?.id }
        ChoiceMenu("Ubicación", data.locations, location, { it.id }, { it.label }, clearable = true) { location = it?.id }
        OutlinedTextField(price, { price = it.take(13) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Precio unitario") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        OutlinedTextField(minimum, { minimum = it.take(10) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Stock mínimo") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Switch(active, { active = it })
            Text("Producto activo")
        }
    }
    PrimaryButton("Guardar producto", {
        if (selectedCategory != null && cost != null && threshold != null) {
            save(ProductInput(sku, barcode, name, description, selectedCategory, location, cost, threshold, active))
        }
    }, Modifier.fillMaxWidth(), allowSave && sku.isNotBlank() && name.isNotBlank() &&
        selectedCategory != null && cost != null && threshold != null, busy)
}

@Composable
internal fun StaffScreen(model: StaffViewModel, currentAccount: Long, attendance: () -> Unit) {
    val state by model.detail.collectAsStateWithLifecycle()
    var profileEditor by rememberSaveable { mutableStateOf<Long?>(null) }
    var roleEditor by rememberSaveable { mutableStateOf<Long?>(null) }
    val data = (state.content as? Content.Ready)?.data
    val profiles = data?.profiles.orEmpty()
    val linked = profiles.map { it.userId }.toSet()
    val accounts = data?.accounts.orEmpty()
    ScreenList {
        item {
            PageTitle("Trabajadores y roles", "Gestiona fichas y cuentas de personal.")
            OutlinedButton(attendance) { Text("Consultar asistencias") }
            state.feedback?.let { InfoLine(it, R.drawable.ic_check, Emerald) }
            state.error?.let { InfoLine(it, R.drawable.ic_warning, Amber) }
        }
        if (data == null) item { ContentPanel(state.content, model::refresh) { _, _ -> } }
        else {
            item {
                SectionHeading("Fichas de trabajadores", "Vincular cuenta") { profileEditor = 0 }
                if (profiles.isEmpty()) Text("Aún no hay trabajadores registrados.")
            }
            items(profiles, key = { "worker-${it.id}" }) { profile ->
                Panel(onClick = ({ profileEditor = profile.id }).takeUnless { state.busy }) {
                    RowTitle(profile.name, "${profile.position} · ${profile.role.label}")
                    Text(if (profile.active) "Activo" else "Inactivo", color = Mist)
                }
            }
            item { SectionHeading("Cuentas y roles") }
            items(accounts, key = { "account-${it.id}" }) { account ->
                val canEdit = account.id != currentAccount && account.id !in linked
                Panel {
                    RowTitle(account.name, "${account.username} · ${account.role.label}")
                    if (canEdit) TextButton({ roleEditor = account.id }, enabled = !state.busy) { Text("Cambiar rol") }
                    else if (account.id in linked) Text("Rol vinculado a una ficha laboral", color = Mist)
                }
            }
        }
    }
    profileEditor?.let { id ->
        val profile = profiles.find { it.id == id }
        WorkerEditor(
            profile, accounts.filter { it.id !in linked && it.role != Role.ADMIN },
            { profileEditor = null },
        ) { input ->
            profileEditor = null
            model.saveWorker(profile?.id, input)
        }
    }
    accounts.find { it.id == roleEditor }?.let { account ->
        var role by remember(account.id) { mutableStateOf(account.role) }
        AlertDialog(
            onDismissRequest = { roleEditor = null },
            title = { Text("Cambiar rol de ${account.name}") },
            text = {
                Column {
                    Role.entries.forEach { candidate ->
                        TextButton({ role = candidate }) {
                            Text(if (candidate == role) "${candidate.label} · Seleccionado" else candidate.label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({
                    roleEditor = null
                    model.updateRole(account, role)
                }, enabled = role != account.role && !state.busy) { Text("Guardar rol") }
            },
            dismissButton = { TextButton({ roleEditor = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun WorkerEditor(profile: StaffProfile?, accounts: List<StaffAccount>, close: () -> Unit, save: (StaffInput) -> Unit) {
    var selected by rememberSaveable(profile?.id) { mutableStateOf(profile?.userId) }
    var document by rememberSaveable(profile?.id) { mutableStateOf(profile?.document.orEmpty()) }
    var position by rememberSaveable(profile?.id) { mutableStateOf(profile?.position.orEmpty()) }
    val userId = selected
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (profile == null) "Vincular trabajador" else profile.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (profile == null) {
                    if (accounts.isEmpty()) Text("Se necesita una cuenta de Ventas o Almacén sin ficha laboral.")
                    else ChoiceMenu("Cuenta", accounts, selected, { it.id }, { it.name }) { selected = it?.id }
                }
                AdminField("Documento", document, 35) { document = it }
                AdminField("Cargo", position, 120) { position = it }
            }
        },
        confirmButton = {
            TextButton({ if (userId != null) save(StaffInput(userId, document, position)) },
                enabled = userId != null && document.isNotBlank() && position.isNotBlank()) { Text("Guardar") }
        },
        dismissButton = { TextButton(close) { Text("Cancelar") } },
    )
}

@Composable
internal fun ReportsScreen(model: ReportsViewModel) {
    val report by model.report.collectAsStateWithLifecycle()
    var start by rememberSaveable { mutableStateOf(model.start.toString()) }
    var end by rememberSaveable { mutableStateOf(model.end.toString()) }
    val refresh = { model.load(start.trim(), end.trim()) }
    ScreenList {
        item { PageTitle("Reportes y estadísticas", "Consulta un período de operación.") }
        item {
            Panel {
                AdminField("Desde (AAAA-MM-DD)", start, 10) { start = it }
                AdminField("Hasta (AAAA-MM-DD)", end, 10) { end = it }
                TextButton(refresh, enabled = report != Content.Loading) { Text("Consultar período") }
            }
        }
        when (val content = report) {
            is Content.Ready -> {
                val data = content.data
                item {
                    Panel {
                        SectionHeading("Pedidos")
                        data.statuses.forEach { (status, count) -> DataRow(status.label, count.toString()) }
                    }
                }
                item {
                    Panel {
                        SectionHeading("Asistencia")
                        DataRow("Trabajadores activos", data.activeWorkers.toString())
                        DataRow("Asistencias", data.present.toString())
                        DataRow("Ausencias", data.absent.toString())
                        DataRow("Tardanzas", data.late.toString())
                    }
                }
                item { SectionHeading("Productos más pedidos") }
                if (data.topProducts.isEmpty()) item { Text("Sin productos vendidos en el período.") }
                items(data.topProducts, key = { "sold-${it.sku}" }) { product ->
                    Panel { RowTitle(product.name, "${product.sku} · ${product.quantity} u.") }
                }
                item { SectionHeading("Stock bajo actual") }
                if (data.lowStock.isEmpty()) item { Text("Sin alertas de stock.") }
                items(data.lowStock, key = { "alert-${it.sku}" }) { product ->
                    Panel { RowTitle(product.name, "${product.sku} · ${product.stock} u. disponibles · mínimo ${product.minimum}") }
                }
            }
            else -> item { ContentPanel(content, refresh) { _, _ -> } }
        }
    }
}

@Composable
private fun AdminField(label: String, value: String, limit: Int, set: (String) -> Unit) {
    OutlinedTextField(value, { set(it.take(limit)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) })
}

@Composable
private fun <T> ChoiceMenu(
    label: String,
    options: List<T>,
    selected: Long?,
    id: (T) -> Long,
    name: (T) -> String,
    clearable: Boolean = false,
    onSelect: (T?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        val current = options.firstOrNull { id(it) == selected }
        OutlinedButton({ expanded = true }) { Text(current?.let(name) ?: label) }
        DropdownMenu(expanded, { expanded = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            if (clearable) DropdownMenuItem({ Text("Sin ubicación") }, { onSelect(null); expanded = false })
            options.forEach { option ->
                DropdownMenuItem({ Text(name(option)) }, { onSelect(option); expanded = false })
            }
        }
    }
}
