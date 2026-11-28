package com.tecsup.control360mobile.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.*
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.OrderViewModel
import com.tecsup.control360mobile.viewmodel.OrdersViewModel

@Composable
internal fun OrdersScreen(viewModel: OrdersViewModel, open: (Long) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ScreenColumn(modifier) {
        PageTitle("Pedidos", "Sigue la preparación y la entrega de cada pedido.")
        SearchBox(state.filters.query, { viewModel.filters(state.filters.copy(query = it), true) }, "Pedido, cliente o SKU")
        FilterRow {
            SelectFilter("Todos", state.filters.status == null) { viewModel.filters(state.filters.copy(status = null)) }
            OrderStatus.entries.filter { it != OrderStatus.UNKNOWN }.forEach { status ->
                SelectFilter(status.label, state.filters.status == status) {
                    viewModel.filters(state.filters.copy(status = status))
                }
            }
        }
        ContentPanel(state.content, viewModel::refresh) { list, cachedAt ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CacheNotice(cachedAt)
                SectionHeading("${state.total} pedidos", "Actualizar", viewModel::refresh)
                if (list.isEmpty()) {
                    StatePanel("Sin pedidos", "Cambia la búsqueda o el filtro para ver otros resultados.", R.drawable.ic_orders)
                }
                list.forEach { order -> OrderCard(order) { open(order.id) } }
                MoreButton(state.nextPage != null, state.loadingMore, state.moreError, viewModel::more)
            }
        }
    }
}

@Composable
private fun OrderCard(order: Order, open: () -> Unit) {
    Panel(onClick = open) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(R.drawable.ic_orders, order.status.tint, prominent = order.status == OrderStatus.PREPARING)
            RowTitle(order.code, order.customer, Modifier.weight(1f))
            Glyph(R.drawable.ic_next, tint = Mist)
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Border.copy(alpha = 0.65f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tag(order.status.label, order.status.tint)
            Text(formatDate(order.created), Modifier.weight(1f), color = Mist, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun OrderDetailScreen(viewModel: OrderViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.detail.collectAsStateWithLifecycle()
    val workers by viewModel.workers.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf<OrderAction?>(null) }
    var history by rememberSaveable { mutableStateOf(false) }
    ScreenColumn(modifier) {
        ContentPanel(state.content, viewModel::refresh) { order, cachedAt ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CacheNotice(cachedAt)
                Panel(color = PanelHigh) {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Tag(order.status.label, order.status.tint)
                        PageTitle(order.code, order.customer)
                        OrderProgress(order.status)
                    }
                }
                Panel {
                    Text("Información del pedido", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    DataRow("Registro", formatDate(order.created), R.drawable.ic_calendar)
                    DataRow("Ventas", order.seller, R.drawable.ic_person)
                    DataRow("Operario", order.assignee ?: "Sin asignar", R.drawable.ic_work)
                    DataRow("Total", money(order.total))
                }
                SectionHeading("Productos y cantidades")
                if (order.items.isEmpty()) {
                    StatePanel("Sin líneas de producto", "El pedido no tiene productos disponibles.")
                } else {
                    Panel {
                        order.items.forEachIndexed { index, line ->
                            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Border)
                            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconTile(R.drawable.ic_package, Sky, 35.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(line.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        listOfNotNull(line.sku, line.location).joinToString(" · "),
                                        color = Mist, style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                Tag("${line.quantity} u.", Sky, dot = false)
                            }
                        }
                    }
                }
                if (order.history.isNotEmpty()) {
                    SectionHeading("Historial", if (history) "Ocultar" else "Ver historial") { history = !history }
                    AnimatedVisibility(history) {
                        Panel {
                            order.history.sortedByDescending { it.created }.forEach { event ->
                                Row(
                                    Modifier.padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(8.dp).background(event.status.tint, CircleShape))
                                    Column(Modifier.weight(1f)) {
                                        Text(event.status.label, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            listOfNotNull(formatDate(event.created), event.actor).joinToString(" · "),
                                            color = Mist, style = MaterialTheme.typography.bodySmall,
                                        )
                                        event.note?.takeIf { it.isNotBlank() }?.let {
                                            Text(it, color = Mist, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.feedback != null) InfoLine(state.feedback.orEmpty(), R.drawable.ic_check, Emerald)
                if (state.error != null) InfoLine(state.error.orEmpty(), R.drawable.ic_warning, Coral)
                if (cachedAt == null && order.actions.isNotEmpty()) {
                    SectionHeading("Acciones", "Actualizar", viewModel::refresh)
                    order.actions.forEach { action ->
                        val openDialog = {
                            confirm = action
                            if (action == OrderAction.ASSIGN) viewModel.loadWorkers()
                        }
                        if (action == OrderAction.CANCEL) {
                            OutlinedButton(openDialog, Modifier.fillMaxWidth(), enabled = !state.busy) { Text(action.label) }
                        } else {
                            PrimaryButton(
                                action.label, openDialog, Modifier.fillMaxWidth(),
                                enabled = !state.busy, icon = R.drawable.ic_next,
                            )
                        }
                    }
                    if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    OutlinedButton(viewModel::refresh, Modifier.fillMaxWidth()) { Text("Actualizar pedido") }
                }
            }
        }
    }
    confirm?.let { action ->
        OrderConfirmation(action, workers, viewModel::loadWorkers, { confirm = null }) { worker, note ->
            confirm = null
            viewModel.confirm(action, worker, note)
        }
    }
}

@Composable
private fun OrderProgress(status: OrderStatus) {
    val stages = listOf(OrderStatus.PENDING, OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.READY, OrderStatus.DELIVERED)
    val selected = stages.indexOf(status)
    if (selected < 0) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        stages.forEachIndexed { index, _ ->
            Box(Modifier.weight(1f).height(4.dp).background(
                if (index <= selected) status.tint else Color.White.copy(alpha = 0.16f), CircleShape,
            ))
        }
    }
    Text("Etapa ${selected + 1} de ${stages.size}", color = Mist, style = MaterialTheme.typography.labelSmall)
}

@Composable
private fun OrderConfirmation(
    action: OrderAction,
    workers: com.tecsup.control360mobile.viewmodel.Content<List<Worker>>,
    reload: () -> Unit,
    dismiss: () -> Unit,
    confirm: (Long?, String) -> Unit,
) {
    var worker by rememberSaveable(action) { mutableStateOf<Long?>(null) }
    var note by rememberSaveable(action) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(action.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (action == OrderAction.ASSIGN) {
                    ContentPanel(workers, reload) { choices, _ ->
                        Column {
                            if (choices.isEmpty()) Text("No hay operarios activos.")
                            choices.forEach {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(worker == it.id, { worker = it.id })
                                    Text(it.name)
                                }
                            }
                        }
                    }
                } else if (action == OrderAction.CANCEL) {
                    OutlinedTextField(
                        note, { note = it.take(200) }, label = { Text("Motivo de cancelación") }, maxLines = 3,
                    )
                } else {
                    Text("El pedido pasará a «${action.status.label}».")
                }
            }
        },
        confirmButton = {
            TextButton(
                { confirm(worker, note) },
                enabled = (action != OrderAction.ASSIGN || worker != null) &&
                    (action != OrderAction.CANCEL || note.isNotBlank()),
            ) { Text("Confirmar") }
        },
        dismissButton = { TextButton(dismiss) { Text("Volver") } },
    )
}
