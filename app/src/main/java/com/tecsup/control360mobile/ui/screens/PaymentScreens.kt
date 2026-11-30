package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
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
import com.tecsup.control360mobile.domain.Order
import com.tecsup.control360mobile.domain.Payment
import com.tecsup.control360mobile.domain.PaymentMethod
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.domain.cashAmount
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.Content
import com.tecsup.control360mobile.viewmodel.PaymentsViewModel

@Composable
internal fun PaymentsScreen(viewModel: PaymentsViewModel, role: Role, onOrder: (Long) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ScreenList {
        item("header") {
            IllustratedHeader(
                if (role == Role.SELLER) "Mis cobros" else "Historial de cobros",
                if (role == Role.SELLER) "Pagos registrados en tus pedidos" else "Pagos registrados por el equipo",
                R.drawable.art_storefront, R.drawable.ic_receipt,
            )
        }
        item("search") {
            SearchBox(state.filters, { viewModel.filters(it, debounce = true) }, "Pedido, cliente o referencia")
        }
        when (val content = state.content) {
            is Content.Ready -> {
                item("count") { SectionHeading("${state.total} cobros", "Actualizar", viewModel::refresh) }
                if (content.data.isEmpty()) item("empty") {
                    StatePanel("Sin cobros", "Los cobros registrados aparecerán aquí.", R.drawable.ic_receipt)
                }
                items(content.data.distinctBy { it.id }, key = { it.id }, contentType = { "payment" }) { payment ->
                    PaymentCard(payment, onOpen = { onOrder(payment.orderId) })
                }
                item("more") { MoreButton(state.nextPage != null, state.loadingMore, state.moreError, viewModel::more) }
            }
            Content.Loading, is Content.Failed -> item("status") {
                ContentPanel(content, viewModel::refresh) { _, _ -> }
            }
        }
    }
}

@Composable
internal fun PaymentCard(payment: Payment, onOpen: (() -> Unit)? = null) {
    Panel(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            val tint = if (payment.isPaid) Emerald else Amber
            IconTile(R.drawable.ic_receipt, tint)
            RowTitle(payment.number, payment.customer, Modifier.weight(1f))
            Tag(payment.statusLabel, tint, dot = false)
        }
        Spacer(Modifier.height(8.dp))
        DataRow("Importe", money(payment.amount))
        DataRow("Medio de pago", payment.methodLabel)
        DataRow("Registro", formatDate(payment.created))
        if (onOpen != null) DataRow("Pedido", "PED-${payment.orderId.toString().padStart(4, '0')}")
        else {
            DataRow("Registró", payment.cashier)
            payment.cashReceived?.let { DataRow("Efectivo", money(it)) }
            payment.change?.let { DataRow("Vuelto", money(it)) }
            payment.reference.takeIf(String::isNotBlank)?.let { DataRow("Referencia", it) }
            payment.voidReason?.takeIf(String::isNotBlank)?.let { DataRow("Motivo de anulación", it) }
        }
    }
}

@Composable
internal fun RecordPaymentDialog(order: Order, onDismiss: () -> Unit, onConfirm: (PaymentMethod, String, String) -> Unit) {
    var method by rememberSaveable { mutableStateOf(PaymentMethod.CASH) }
    var cash by rememberSaveable { mutableStateOf("") }
    var reference by rememberSaveable { mutableStateOf("") }
    val amount = order.total.toBigDecimalOrNull()
    val received = cash.cashAmount()
    val cashValid = received != null && amount != null && received >= amount
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Registrar cobro") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Registra el pago recibido por ${order.code}.")
                DataRow("Total", money(order.total))
                FilterRow {
                    PaymentMethod.entries.forEach { option -> SelectFilter(option.label, method == option) { method = option } }
                }
                if (method == PaymentMethod.CASH) {
                    OutlinedTextField(
                        cash, { cash = it.take(23) }, Modifier.fillMaxWidth(),
                        label = { Text("Efectivo recibido") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    if (received != null && amount != null && cashValid) {
                        DataRow("Vuelto", money(received.subtract(amount).toPlainString()))
                    }
                } else {
                    OutlinedTextField(
                        reference, { reference = it.take(60) }, Modifier.fillMaxWidth(),
                        label = { Text("Referencia interna (opcional)") }, singleLine = true,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                { onConfirm(method, cash, reference.takeIf { method != PaymentMethod.CASH }.orEmpty()) },
                enabled = method != PaymentMethod.CASH || cashValid,
            ) { Text("Confirmar cobro") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Volver") } },
    )
}

@Composable
internal fun VoidPaymentDialog(payment: Payment, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Anular cobro") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Se anulará el registro ${payment.number} de ${money(payment.amount)}.")
                OutlinedTextField(reason, { reason = it.take(250) }, label = { Text("Motivo de la anulación") }, maxLines = 3)
            }
        },
        confirmButton = { TextButton({ onConfirm(reason) }, enabled = reason.isNotBlank()) { Text("Confirmar anulación") } },
        dismissButton = { TextButton(onDismiss) { Text("Volver") } },
    )
}
