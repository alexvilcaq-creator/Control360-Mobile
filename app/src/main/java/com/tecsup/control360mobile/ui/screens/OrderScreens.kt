package com.tecsup.control360mobile.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.*
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.Content
import com.tecsup.control360mobile.viewmodel.OrderViewModel
import com.tecsup.control360mobile.viewmodel.OrdersViewModel

@Composable
internal fun OrdersScreen(
    viewModel: OrdersViewModel, role: Role, open: (Long) -> Unit,
    modifier: Modifier = Modifier, create: (() -> Unit)? = null, firebase: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val (title, subtitle) = when (role) {
        Role.ADMIN -> "Gestión de pedidos" to "Asigna operarios y supervisa la preparación y la entrega."
        Role.SELLER -> "Mis pedidos" to if (firebase) "Consulta el estado de tus pedidos y confirma las entregas."
            else "Registra pedidos, consulta su estado y confirma las entregas."
        Role.WAREHOUSE -> "Cola de preparación" to "Acepta pedidos pendientes y prepara los que tienes asignados."
    }
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (create != null) {
            PrimaryButton(
                "Añadir pedido", create,
                Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 20.dp),
                icon = R.drawable.ic_orders,
            )
        }
        ScreenList(Modifier.weight(1f)) {
            item("header") {
                IllustratedHeader(title, subtitle, R.drawable.art_dispatch, R.drawable.ic_orders)
            }
            if (firebase && role == Role.SELLER) item("checkout-status") {
                InfoLine("La creación y cancelación con reserva de stock requieren el servicio de pedidos.", tint = Amber)
            }
            if (role == Role.WAREHOUSE) item("queue") {
                FilterRow {
                    SelectFilter("Todos los disponibles", !state.filters.assignedToMe) {
                        viewModel.filters(state.filters.copy(assignedToMe = false, status = null))
                    }
                    SelectFilter("Mis asignados", state.filters.assignedToMe) {
                        viewModel.filters(state.filters.copy(assignedToMe = true, status = null))
                    }
                }
            }
            item("search") {
                SearchBox(state.filters.query, { viewModel.filters(state.filters.copy(query = it), true) }, "Pedido, cliente o SKU")
            }
            item("filters") {
                FilterRow {
                    SelectFilter("Todos", state.filters.status == null) { viewModel.filters(state.filters.copy(status = null)) }
                    OrderStatus.entries.filter { it != OrderStatus.UNKNOWN }.forEach { status ->
                        SelectFilter(status.label, state.filters.status == status) {
                            viewModel.filters(state.filters.copy(status = status))
                        }
                    }
                }
            }
            when (val content = state.content) {
                is Content.Ready -> {
                    item("summary") {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            CacheNotice(content.cachedAt)
                            SectionHeading("${state.total} pedidos", "Actualizar", viewModel::refresh)
                        }
                    }
                    if (content.data.isEmpty()) {
                        item("empty") {
                            StatePanel("Sin pedidos", "Cambia la búsqueda o el filtro para ver otros resultados.", R.drawable.ic_orders)
                        }
                    }
                    items(content.data.distinctBy { it.id }, key = { it.id }, contentType = { "order" }) { order ->
                        OrderCard(order) { open(order.id) }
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
}

@Composable
private fun OrderCard(order: Order, open: () -> Unit) {
    Panel(onClick = open) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(order.status.artIcon, order.status.tint, size = 47.dp, prominent = order.status == OrderStatus.PREPARING)
            RowTitle(order.code, order.customer, Modifier.weight(1f))
            Glyph(R.drawable.ic_next, tint = Mist)
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = Border.copy(alpha = 0.65f))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OrderStateBadge(order.status)
            Text(formatDate(order.created), Modifier.weight(1f), color = Mist, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun OrderDetailScreen(viewModel: OrderViewModel, locateItem: (OrderItem) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.detail.collectAsStateWithLifecycle()
    val workers by viewModel.workers.collectAsStateWithLifecycle()
    var confirm by rememberSaveable { mutableStateOf<OrderAction?>(null) }
    var history by rememberSaveable { mutableStateOf(false) }
    var recordPayment by rememberSaveable { mutableStateOf(false) }
    var voidPayment by rememberSaveable { mutableStateOf(false) }
    val order = (state.content as? Content.Ready)?.data
    val canUsePayments = viewModel.role.canUsePayments
    val canPrepare = viewModel.role != Role.SELLER
    val context = LocalContext.current
    ScreenColumn(modifier) {
        ContentPanel(state.content, viewModel::refresh) { order, cachedAt ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CacheNotice(cachedAt)
                IllustratedSurface(R.drawable.art_dispatch) {
                    OrderStateBadge(order.status)
                    PageTitle(order.code, order.customer)
                }
                if (order.status !in listOf(OrderStatus.CANCELLED, OrderStatus.UNKNOWN)) {
                    Panel { OrderProgress(order.status) }
                }
                Panel {
                    Text("Información del pedido", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(6.dp))
                    DataRow("Registro", formatDate(order.created), R.drawable.ic_calendar)
                    DataRow("Ventas", order.seller, R.drawable.ic_person)
                    DataRow("Operario", order.assignee ?: "Sin asignar", R.drawable.ic_work)
                    if (canUsePayments) DataRow("Total", money(order.total))
                }
                SectionHeading("Productos y cantidades")
                if (order.items.isEmpty()) {
                    StatePanel("Sin líneas de producto", "El pedido no tiene productos disponibles.", R.drawable.ic_package)
                } else {
                    Panel {
                        order.items.forEachIndexed { index, line ->
                            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 10.dp), color = Border)
                            OrderProductLine(line, canPrepare) { locateItem(line) }
                        }
                        if (canPrepare) {
                            HorizontalDivider(Modifier.padding(top = 6.dp), color = Border)
                            TextButton({
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, order.preparationList())
                                }
                                context.startActivity(Intent.createChooser(share, "Compartir lista de preparación"))
                            }) {
                                Text("Compartir lista de preparación")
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
                if (canUsePayments) {
                    SectionHeading("Cobro del pedido")
                    val payment = order.payment
                    if (payment != null) {
                        PaymentCard(payment)
                        if (viewModel.role == Role.ADMIN && payment.isPaid && cachedAt == null) {
                            OutlinedButton({ voidPayment = true }, Modifier.fillMaxWidth(), enabled = !state.busy) {
                                Text("Anular cobro", color = Coral)
                            }
                        }
                    } else if (cachedAt == null && order.canRecordPayment) {
                        PrimaryButton(
                            "Registrar cobro", { recordPayment = true }, Modifier.fillMaxWidth(),
                            busy = state.busy, icon = R.drawable.ic_receipt,
                        )
                    } else if (cachedAt == null) {
                        Text("Sin cobro registrado", color = Mist, style = MaterialTheme.typography.bodyMedium)
                    }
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
    if (canUsePayments && recordPayment && order?.canRecordPayment == true) {
        RecordPaymentDialog(order, { recordPayment = false }) { method, cash, reference ->
            recordPayment = false
            viewModel.recordPayment(method, cash, reference)
        }
    }
    val payment = order?.payment
    if (viewModel.role == Role.ADMIN && voidPayment && payment?.isPaid == true) {
        VoidPaymentDialog(payment, { voidPayment = false }) { reason ->
            voidPayment = false
            viewModel.voidPayment(reason)
        }
    }
}

@Composable
private fun OrderProductLine(item: OrderItem, showLocation: Boolean, onLocate: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        ProductPicture(null, null, Modifier.size(42.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = MaterialTheme.typography.titleSmall)
            Text(item.sku, color = Mist, style = MaterialTheme.typography.bodySmall)
        }
        Tag("${item.quantity} u.", Sky, dot = false)
    }
    if (showLocation) {
        val location = item.locationLabel
        if (location != null) {
            TextButton(
                onLocate, Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                Glyph(R.drawable.ic_location, tint = Sky)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(location, color = Mist, style = MaterialTheme.typography.bodySmall)
                    Text("Ver en el mapa", style = MaterialTheme.typography.labelLarge)
                }
                Glyph(R.drawable.ic_next, tint = Emerald)
            }
        } else {
            Text("Sin ubicación asignada", Modifier.padding(top = 8.dp), color = Mist, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun OrderProgress(status: OrderStatus) {
    val stages = listOf(OrderStatus.PENDING, OrderStatus.ACCEPTED, OrderStatus.PREPARING, OrderStatus.READY, OrderStatus.DELIVERED)
    val selected = stages.indexOf(status)
    if (selected < 0) return
    Text("Recorrido del pedido", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        stages.forEachIndexed { index, stage ->
            val active = index == selected
            val tint by animateColorAsState(
                if (index <= selected) stage.tint else Mist,
                label = "color de etapa",
            )
            if (index > 0) {
                val track by animateColorAsState(
                    if (index <= selected) Emerald.copy(alpha = .7f) else Border,
                    label = "progreso del pedido",
                )
                Box(Modifier.weight(1f).padding(horizontal = 3.dp).height(2.dp).background(track, CircleShape))
            }
            Box(
                Modifier.size(33.dp).background(tint.copy(alpha = if (active) .24f else .1f), CircleShape)
                    .semantics { contentDescription = stage.label },
                contentAlignment = Alignment.Center,
            ) {
                Glyph(stage.artIcon, modifier = Modifier.size(17.dp), tint = tint)
            }
        }
    }
    Spacer(Modifier.height(9.dp))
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
