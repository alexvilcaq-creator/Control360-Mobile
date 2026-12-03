package com.tecsup.control360mobile.data.repository

import com.tecsup.control360mobile.domain.AssistantLink
import com.tecsup.control360mobile.domain.AssistantSection
import com.tecsup.control360mobile.domain.Role
import java.math.BigDecimal
import java.math.RoundingMode

internal enum class AssistantOperation(val label: String) {
    COUNT("Cantidad"), SUM("Total"), AVERAGE("Promedio"), MINIMUM("Mínimo"), MAXIMUM("Máximo");
}

internal enum class AssistantMeasure(val topic: AssistantTopic, val label: String, val money: Boolean = false) {
    STOCK(AssistantTopic.INVENTORY, "unidades disponibles"),
    RESERVED(AssistantTopic.INVENTORY, "unidades reservadas"),
    SALE_PRICE(AssistantTopic.INVENTORY, "precio de venta por unidad", money = true),
    STOCK_VALUE(AssistantTopic.INVENTORY, "valor de venta de las unidades disponibles", money = true),
    ORDER_UNITS(AssistantTopic.ORDERS, "unidades de los pedidos"),
    ORDER_AMOUNT(AssistantTopic.ORDERS, "importe de los pedidos", money = true),
    PAYMENT_AMOUNT(AssistantTopic.PAYMENTS, "importe de los cobros", money = true),
    LATE_MINUTES(AssistantTopic.ATTENDANCE, "minutos de tardanza");

    fun allows(role: Role): Boolean = topic.allows(role) && (!money || role.canUsePayments)
}

internal enum class AssistantGroup {
    CATEGORY, DAY, STATUS, PAYMENT_METHOD, INCIDENT_TYPE;
}

internal fun AssistantTopic.calculationGroups(): Set<AssistantGroup>? = when (this) {
    AssistantTopic.INVENTORY -> setOf(AssistantGroup.CATEGORY)
    AssistantTopic.ORDERS -> setOf(AssistantGroup.DAY, AssistantGroup.STATUS)
    AssistantTopic.PAYMENTS -> setOf(AssistantGroup.DAY, AssistantGroup.STATUS, AssistantGroup.PAYMENT_METHOD)
    AssistantTopic.INCIDENTS -> setOf(AssistantGroup.DAY, AssistantGroup.STATUS, AssistantGroup.INCIDENT_TYPE)
    AssistantTopic.ATTENDANCE -> setOf(AssistantGroup.DAY)
    else -> null
}

internal data class AssistantCalculation(
    val operation: AssistantOperation,
    val measure: AssistantMeasure? = null,
    val groupBy: AssistantGroup? = null,
) {
    fun supports(topic: AssistantTopic): Boolean =
        topic.calculationGroups()?.let { groups ->
            (groupBy == null || groupBy in groups) &&
                (if (operation == AssistantOperation.COUNT) measure == null else measure?.topic == topic)
        } == true

    fun allows(role: Role): Boolean = measure?.allows(role) != false

    fun section(title: String, note: String?, rows: List<AssistantCalculationRow>, limit: Int): AssistantSection {
        val lines = mutableListOf<String>()
        note?.let(lines::add)
        if (rows.isEmpty()) {
            lines += if (operation == AssistantOperation.COUNT) "Cantidad de registros: 0." else "No hay registros que coincidan con la consulta."
            return AssistantSection(title, lines)
        }

        val groups = if (groupBy == null) mapOf("" to rows) else rows.groupBy { it.group ?: "Sin dato" }.toSortedMap()
        val links = mutableListOf<AssistantLink>()
        groups.entries.take(limit).forEach { (group, entries) ->
            val prefix = if (group.isEmpty()) "" else "$group · "
            val subject = measure?.label ?: "registros"
            val connector = if (measure?.money == true) "del" else "de"
            val values = entries.mapNotNull(AssistantCalculationRow::value)
            if (operation != AssistantOperation.COUNT && values.size != entries.size) {
                lines += "${prefix}Faltan datos de $subject en ${entries.size - values.size} de ${entries.size} registros."
                return@forEach
            }
            val result = when (operation) {
                AssistantOperation.COUNT -> entries.size.toBigDecimal()
                AssistantOperation.SUM -> values.fold(BigDecimal.ZERO, BigDecimal::add)
                AssistantOperation.AVERAGE -> values.fold(BigDecimal.ZERO, BigDecimal::add)
                    .divide(values.size.toBigDecimal(), 2, RoundingMode.HALF_UP)
                AssistantOperation.MINIMUM -> values.min()
                AssistantOperation.MAXIMUM -> values.max()
            }
            val amount = if (measure?.money == true) "S/ ${result.setScale(2, RoundingMode.HALF_UP).toPlainString()}"
                else result.stripTrailingZeros().toPlainString()
            lines += "$prefix${operation.label} $connector $subject: $amount."
            if (operation == AssistantOperation.MINIMUM || operation == AssistantOperation.MAXIMUM) {
                val matching = entries.filter { it.value?.compareTo(result) == 0 }
                val visible = matching.take(if (groupBy == null) limit else 1)
                lines += visible.mapNotNull(AssistantCalculationRow::label)
                links += visible.mapNotNull(AssistantCalculationRow::link)
                if (matching.size > visible.size) lines += "Se muestran ${visible.size} de ${matching.size} registros con ese valor."
            }
        }
        if (groups.size > limit) lines += "Se muestran $limit de ${groups.size} grupos."
        return AssistantSection(title, lines, links.distinct())
    }
}

internal data class AssistantCalculationRow(
    val value: BigDecimal? = null,
    val group: String? = null,
    val label: String? = null,
    val link: AssistantLink? = null,
)
