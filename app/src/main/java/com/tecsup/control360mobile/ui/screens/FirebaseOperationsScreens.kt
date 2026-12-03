package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.data.repository.FirebaseShiftSchedule
import com.tecsup.control360mobile.domain.CustomerInput
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.*

@Composable
internal fun FirebaseCatalogScreen(model: FirebaseCatalogViewModel) {
    val state by model.detail.collectAsStateWithLifecycle()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    var locationId by rememberSaveable { mutableStateOf<Long?>(null) }
    ScreenColumn {
        PageTitle("Categorías y ubicaciones", "Organiza los productos del almacén")
        FirebaseOperationFeedback(state)
        ContentPanel(state.content, model::refresh) { data, _ ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel {
                    SectionHeading("Categorías")
                    if (data.categories.isEmpty()) Text("Crea una categoría para registrar productos.", color = Mist)
                    data.categories.forEach { Text(it.name) }
                    TextButton({ dialog = "category" }, enabled = !state.busy) { Text("Añadir categoría") }
                }
                Panel {
                    SectionHeading("Estantes")
                    if (data.locations.isEmpty()) Text("Registra los estantes que existen en tu almacén.", color = Mist)
                    data.locations.forEach { location ->
                        OutlinedButton({ locationId = location.id; dialog = "location" }, enabled = !state.busy) {
                            Text(location.label)
                        }
                    }
                    TextButton({ locationId = null; dialog = "location" }, enabled = !state.busy) { Text("Añadir ubicación") }
                }
            }
        }
    }
    when (dialog) {
        "category" -> FieldsDialog("Añadir categoría", listOf("Nombre"), listOf(100), { it[0].isNotBlank() }, { dialog = null }) {
            dialog = null
            model.addCategory(it[0])
        }
        "location" -> {
            val previous = (state.content as? Content.Ready)?.data?.locations?.firstOrNull { it.id == locationId }
            FieldsDialog(if (previous == null) "Añadir ubicación" else "Editar ubicación",
                listOf("Zona", "Pasillo", "Estante"), listOf(30, 30, 30),
                { it.all(String::isNotBlank) }, { dialog = null },
                initial = previous?.let { listOf(it.zone, it.aisle, it.shelf) } ?: List(3) { "" }) {
                dialog = null
                model.saveLocation(locationId, it[0], it[1], it[2])
            }
        }
    }
}

@Composable
internal fun FirebaseMovementsScreen(model: FirebaseMovementsViewModel) {
    val state by model.detail.collectAsStateWithLifecycle()
    ScreenColumn {
        PageTitle("Movimientos de stock")
        ContentPanel(state.content, model::refresh) { movements, _ ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (movements.isEmpty()) Text("El producto aún no tiene movimientos registrados.", color = Mist)
                movements.forEach { movement ->
                    Panel {
                        RowTitle(movement.reason, formatDate(movement.created))
                        DataRow("Unidades", movement.delta.toString())
                        DataRow("Saldo", movement.balance.toString())
                    }
                }
            }
        }
    }
}

@Composable
internal fun FirebaseReservationsScreen(model: FirebaseReservationsViewModel, canSubmit: Boolean) {
    val state by model.detail.collectAsStateWithLifecycle()
    ScreenColumn {
        PageTitle("Reservas pendientes", "Recupera un envío interrumpido o devuelve sus existencias")
        FirebaseOperationFeedback(state)
        ContentPanel(state.content, model::refresh) { entries, _ ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (entries.isEmpty()) {
                    StatePanel("Sin reservas pendientes", "Los envíos interrumpidos aparecerán aquí.", R.drawable.ic_orders)
                }
                entries.forEach { entry ->
                    Panel {
                        RowTitle(entry.customer, entry.seller)
                        DataRow("Partidas reservadas", "${entry.held} de ${entry.requested}")
                        if (canSubmit && !entry.releasing) {
                            TextButton({ model.resume(entry.id) }, enabled = !state.busy) { Text("Reanudar envío") }
                        }
                        TextButton({ model.release(entry.id) }, enabled = !state.busy) { Text("Liberar existencias") }
                    }
                }
                OutlinedButton(model::refresh, enabled = !state.busy) { Text("Actualizar") }
            }
        }
    }
}

@Composable
internal fun FirebaseShiftScreen(model: FirebaseShiftViewModel) {
    val state by model.detail.collectAsStateWithLifecycle()
    val labels = listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom")
    ScreenColumn {
        PageTitle("Ficha y turno de trabajo", "Horario de Lima (UTC−05)")
        FirebaseOperationFeedback(state)
        ContentPanel(state.content, model::refresh) { schedule, _ ->
            var name by rememberSaveable(schedule) { mutableStateOf(schedule?.name.orEmpty()) }
            var start by rememberSaveable(schedule) { mutableStateOf(schedule?.starts.orEmpty()) }
            var end by rememberSaveable(schedule) { mutableStateOf(schedule?.ends.orEmpty()) }
            var days by rememberSaveable(schedule) { mutableIntStateOf(schedule?.days?.sumOf { 1 shl (it - 1) } ?: 0) }
            val validTime = Regex("([01][0-9]|2[0-3]):[0-5][0-9]")
            Panel {
                FirebaseField("Nombre del turno", name, 100, !state.busy) { name = it }
                FirebaseField("Entrada (HH:mm)", start, 5, !state.busy) { start = it }
                FirebaseField("Salida (HH:mm)", end, 5, !state.busy) { end = it }
                FilterRow {
                    labels.forEachIndexed { index, label ->
                        val bit = 1 shl index
                        SelectFilter(label, days and bit != 0) { if (!state.busy) days = days xor bit }
                    }
                }
                PrimaryButton("Guardar turno", {
                    model.save(FirebaseShiftSchedule(name.trim(), start, end, (1..7).filter { days and (1 shl (it - 1)) != 0 }.toSet()))
                }, Modifier.fillMaxWidth(),
                    enabled = name.isNotBlank() && validTime.matches(start) && validTime.matches(end) && start != end && days != 0,
                    busy = state.busy)
            }
        }
    }
}

@Composable
internal fun FirebaseCustomersScreen(model: FirebaseCustomersViewModel) {
    val state by model.detail.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var add by rememberSaveable { mutableStateOf(false) }
    ScreenColumn {
        PageTitle("Clientes")
        FirebaseOperationFeedback(state)
        ContentPanel(state.content, model::refresh) { customers, _ ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SearchBox(query, { query = it }, "Nombre o documento")
                PrimaryButton("Registrar cliente", { add = true }, Modifier.fillMaxWidth(), enabled = !state.busy, icon = R.drawable.ic_person)
                val visible = customers.filter { it.name.contains(query.trim(), true) || it.document.contains(query.trim(), true) }
                if (visible.isEmpty()) Text("No se encontraron clientes.", color = Mist)
                visible.forEach { customer -> Panel { RowTitle(customer.name, customer.document) } }
            }
        }
    }
    if (add) FieldsDialog(
        "Registrar cliente", listOf("Nombre", "Documento", "Correo", "Teléfono"), listOf(160, 30, 254, 30),
        { it[0].isNotBlank() }, { add = false },
    ) {
        add = false
        model.create(CustomerInput(it[0], it[1], it[2], it[3]))
    }
}

@Composable
private fun FirebaseOperationFeedback(state: DetailUi<*>) {
    state.feedback?.let { InfoLine(it, R.drawable.ic_check, Emerald) }
    state.error?.let { InfoLine(it, R.drawable.ic_warning, Amber) }
    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
private fun FirebaseField(label: String, value: String, limit: Int, enabled: Boolean = true, edit: (String) -> Unit) {
    OutlinedTextField(value, { edit(it.take(limit)) }, Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = true, enabled = enabled)
}

@Composable
private fun FieldsDialog(
    title: String, labels: List<String>, limits: List<Int>, valid: (List<String>) -> Boolean,
    dismiss: () -> Unit, initial: List<String> = List(labels.size) { "" }, save: (List<String>) -> Unit,
) {
    var values by rememberSaveable(initial) { mutableStateOf(ArrayList(initial)) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                labels.forEachIndexed { index, label ->
                    FirebaseField(label, values[index], limits[index]) { values = ArrayList(values).apply { set(index, it) } }
                }
            }
        },
        confirmButton = { TextButton({ save(values) }, enabled = valid(values)) { Text("Guardar") } },
        dismissButton = { TextButton(dismiss) { Text("Volver") } },
    )
}
