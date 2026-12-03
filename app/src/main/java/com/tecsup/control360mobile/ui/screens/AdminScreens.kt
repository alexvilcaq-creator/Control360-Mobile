package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    var zone by rememberSaveable { mutableStateOf(data.locations.firstOrNull { it.id == location }?.normalizedAddress()?.zone) }
    var price by rememberSaveable { mutableStateOf(product?.price.orEmpty()) }
    var minimum by rememberSaveable { mutableStateOf(product?.minimum?.toString() ?: "0") }
    var active by rememberSaveable { mutableStateOf(product?.active ?: true) }
    val cost = price.trim().replace(',', '.').takeIf { it.matches(Regex("[0-9]{1,10}(\\.[0-9]{1,2})?")) }
    val threshold = minimum.trim().toIntOrNull()?.takeIf { it >= 0 }
    val selectedCategory = category
    val shelvesByZone = data.locations.groupBy { it.normalizedAddress().zone }
    val zones = shelvesByZone.keys.sortedWith(compareBy<String> { it !in referenceWarehouseZones }.thenBy { it })

    Panel {
        AdminField("SKU", sku, 50) { sku = it }
        AdminField("Nombre", name, 160) { name = it }
        AdminField("Código de barras", barcode, 64) { barcode = it }
        OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Descripción") })
        ChoiceMenu("Categoría", data.categories, selectedCategory, { it.id }, { it.name }) { category = it?.id }
        ChoiceMenu("Seleccionar zona", zones, zone, { it }, { "Zona $it" }) {
            if (zone != it) location = null
            zone = it
        }
        if (zone != null || location != null) {
            val shelves = shelvesByZone[zone].orEmpty().sortedWith(
                compareBy<WarehouseLocation> { it.referenceShelfName() == null }.thenBy { it.referenceShelfName() ?: it.label },
            )
            ChoiceMenu("Seleccionar estante", shelves, location, { it.id },
                { it.referenceShelfName() ?: "Pasillo ${it.aisle} · Estante ${it.shelf}" }, clearable = true) {
                location = it?.id
                if (it == null) zone = null
            }
        }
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
        selectedCategory != null && (zone == null || location != null) && cost != null && threshold != null, busy)
}

@Composable
internal fun FirebaseStaffScreen(
    model: FirebaseStaffViewModel, attendance: () -> Unit, shift: (String) -> Unit, modifier: Modifier = Modifier,
) {
    val state by model.detail.collectAsStateWithLifecycle()
    val directory = (state.content as? Content.Ready)?.data
    val profiles = directory?.profiles
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    ScreenList(modifier) {
        item {
            PageTitle("Gestionar cuentas", "Cuentas de Ventas y Almacén")
            OutlinedButton(attendance) { Text("Consultar asistencias") }
            InfoLine("Asigna la ficha y el turno a la cuenta que ya usa cada trabajador.")
            state.feedback?.let { InfoLine(it, R.drawable.ic_check, Emerald) }
            state.error?.let { InfoLine(it, R.drawable.ic_warning, Amber) }
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        when {
            profiles == null -> item { ContentPanel(state.content, model::refresh) { _, _ -> } }
            profiles.isEmpty() -> item { Text("Aún no hay cuentas de personal registradas.", color = Mist) }
            else -> items(profiles, key = { it.uid }) { profile ->
                Panel {
                    val jornada = directory.shifts[profile.uid]
                    RowTitle(profile.name, "${profile.email} · ${profile.role.label}")
                    Tag(if (profile.active) "Activa" else "Inactiva", if (profile.active) Emerald else Mist)
                    val status = when {
                        jornada == null -> "Ficha sin turno"
                        jornada.pending -> "Marcación pendiente de revisión"
                        jornada.open -> "Jornada abierta"
                        jornada.completedToday -> "Jornada completada hoy"
                        jornada.shift?.workingToday == false -> "Hoy no tiene turno"
                        else -> "Sin entrada abierta"
                    }
                    DataRow("Jornada", status)
                    FilterRow {
                        TextButton({ editing = profile.uid }, enabled = !state.busy) { Text("Editar perfil") }
                        TextButton({ shift(profile.uid) }, enabled = !state.busy) {
                            Text(if (jornada == null) "Asignar ficha y turno" else "Editar turno")
                        }
                        TextButton({ model.setActive(profile.uid, !profile.active) }, enabled = !state.busy) {
                            Text(if (profile.active) "Desactivar acceso" else "Activar acceso")
                        }
                    }
                }
            }
        }
    }
    profiles?.firstOrNull { it.uid == editing }?.let { profile ->
        var name by rememberSaveable(profile.uid) { mutableStateOf(profile.name) }
        var role by rememberSaveable(profile.uid) { mutableStateOf(profile.role) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Editar perfil") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdminField("Nombre", name, 160) { name = it }
                    ChoiceMenu("Rol", listOf(Role.SELLER, Role.WAREHOUSE), role.ordinal.toLong(), { it.ordinal.toLong() }, { it.label }) {
                        if (it != null) role = it
                    }
                }
            },
            confirmButton = {
                TextButton({ model.edit(profile.uid, name, role); editing = null }, enabled = name.isNotBlank() && !state.busy) {
                    Text("Guardar")
                }
            },
            dismissButton = { TextButton({ editing = null }) { Text("Volver") } },
        )
    }
}

@Composable
internal fun StaffScreen(model: StaffViewModel, attendance: () -> Unit) {
    val state by model.detail.collectAsStateWithLifecycle()
    var profileEditor by rememberSaveable { mutableStateOf<Long?>(null) }
    var accountEditor by rememberSaveable { mutableStateOf<Long?>(null) }
    var accountSubmitted by remember { mutableStateOf(false) }
    val data = (state.content as? Content.Ready)?.data
    val profiles = data?.profiles.orEmpty()
    val linked = profiles.map { it.userId }.toSet()
    val accounts = data?.accounts.orEmpty().filter { it.role != Role.ADMIN }
    LaunchedEffect(state.feedback, state.busy) {
        if (accountSubmitted && !state.busy && state.feedback == "Cuenta guardada.") {
            accountEditor = null
            accountSubmitted = false
        }
    }
    ScreenList {
        item {
            PageTitle("Personal", "Cuentas de Ventas y Almacén")
            OutlinedButton(attendance) { Text("Consultar asistencias") }
            state.feedback?.let { InfoLine(it, R.drawable.ic_check, Emerald) }
            if (accountEditor == null) state.error?.let { InfoLine(it, R.drawable.ic_warning, Amber) }
        }
        if (data == null) item { ContentPanel(state.content, model::refresh) { _, _ -> } }
        else {
            item {
                PrimaryButton("Crear cuenta", { accountEditor = 0 }, Modifier.fillMaxWidth(),
                    enabled = !state.busy, icon = R.drawable.ic_person)
            }
            items(accounts, key = { "account-${it.id}" }) { account ->
                Panel {
                    RowTitle(account.name, "${account.username} · ${account.role.label}")
                    Tag(if (account.active) "Activa" else "Inactiva", if (account.active) Emerald else Mist)
                    TextButton({ accountEditor = account.id }, enabled = !state.busy) { Text("Editar cuenta") }
                }
            }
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
        }
    }
    profileEditor?.let { id ->
        val profile = profiles.find { it.id == id }
        WorkerEditor(profile, accounts.filter { it.id !in linked }, { profileEditor = null }) { input ->
            profileEditor = null
            model.saveWorker(profile?.id, input)
        }
    }
    accountEditor?.let { id ->
        val account = accounts.find { it.id == id }
        if (data != null && (id == 0L || account != null)) {
            StaffAccountEditor(
                account, id in linked, state.busy, state.error.takeIf { accountSubmitted },
                { if (!state.busy) { accountEditor = null; accountSubmitted = false } },
            ) { input ->
                accountSubmitted = true
                model.saveAccount(account?.id, input)
            }
        }
    }
}

@Composable
private fun StaffAccountEditor(
    account: StaffAccount?, linked: Boolean, busy: Boolean, error: String?,
    close: () -> Unit, save: (StaffAccountInput) -> Unit,
) {
    var username by rememberSaveable(account?.id) { mutableStateOf(account?.username.orEmpty()) }
    var firstName by rememberSaveable(account?.id) { mutableStateOf(account?.firstName.orEmpty()) }
    var lastName by rememberSaveable(account?.id) { mutableStateOf(account?.lastName.orEmpty()) }
    var email by rememberSaveable(account?.id) { mutableStateOf(account?.email.orEmpty()) }
    var role by rememberSaveable(account?.id) { mutableStateOf(account?.role ?: Role.SELLER) }
    var password by remember(account?.id) { mutableStateOf("") }
    var active by rememberSaveable(account?.id) { mutableStateOf(account?.active ?: true) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (account == null) "Crear cuenta" else "Editar cuenta") },
        text = {
            Column(
                Modifier.heightIn(max = 390.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                AdminField("Usuario", username, 150) { username = it }
                AdminField("Nombres", firstName, 150) { firstName = it }
                AdminField("Apellidos", lastName, 150) { lastName = it }
                AdminField("Correo (opcional)", email, 254) { email = it }
                if (linked) {
                    Text("${role.label}. El rol está vinculado a una ficha laboral.", color = Mist)
                } else {
                    FilterRow {
                        listOf(Role.SELLER, Role.WAREHOUSE).forEach { candidate ->
                            SelectFilter(candidate.label, candidate == role) { role = candidate }
                        }
                    }
                }
                OutlinedTextField(
                    password, { password = it.take(4096) }, Modifier.fillMaxWidth(), singleLine = true,
                    enabled = !busy, visualTransformation = PasswordVisualTransformation(),
                    label = { Text(if (account == null) "Contraseña inicial" else "Nueva contraseña (opcional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Switch(active, { active = it }, enabled = !busy)
                    Spacer(Modifier.width(8.dp))
                    Text("Cuenta activa")
                }
                error?.let { InfoLine(it, R.drawable.ic_warning, Amber) }
            }
        },
        confirmButton = {
            TextButton({
                save(StaffAccountInput(username, firstName, lastName, email, role, active, password.ifEmpty { null }))
            }, enabled = !busy && username.isNotBlank() && (account != null || password.isNotEmpty())) {
                Text(if (busy) "Guardando…" else "Guardar cuenta")
            }
        },
        dismissButton = { TextButton(close, enabled = !busy) { Text("Cancelar") } },
    )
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
                        data.absent?.let { DataRow("Ausencias", it.toString()) }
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
private fun <T, K> ChoiceMenu(
    label: String,
    options: List<T>,
    selected: K?,
    id: (T) -> K,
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
