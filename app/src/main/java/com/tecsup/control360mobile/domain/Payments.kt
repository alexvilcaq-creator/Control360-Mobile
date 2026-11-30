package com.tecsup.control360mobile.domain

enum class PaymentMethod(val code: String, val label: String) {
    CASH("cash", "Efectivo"), CARD("card", "Tarjeta"), YAPE("yape", "Yape"), PLIN("plin", "Plin"),
}

data class Payment(
    val id: Long,
    val number: String,
    val orderId: Long,
    val customer: String,
    val cashier: String,
    val method: String,
    val amount: String,
    val cashReceived: String?,
    val change: String?,
    val reference: String,
    val created: String,
    val status: String,
    val voidReason: String? = null,
) {
    val isPaid: Boolean get() = status == "paid"
    val methodLabel: String get() = PaymentMethod.entries.firstOrNull { it.code == method }?.label ?: method
    val statusLabel: String get() = when (status) {
        "paid" -> "Pagado"
        "voided" -> "Anulado"
        else -> "Estado desconocido"
    }
}

private val cashPattern = Regex("[0-9]{1,20}(\\.[0-9]{1,2})?")

internal fun String.cashAmount() = trim().replace(',', '.').takeIf(cashPattern::matches)?.toBigDecimal()
