package com.tecsup.control360mobile.data.repository

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.tecsup.control360mobile.domain.AssistantAnswer
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.OrderStatus
import com.tecsup.control360mobile.domain.Role
import java.time.LocalDate

internal enum class AssistantTopic(val guidance: String) {
    INVENTORY("stock actual disponible, reservado y mínimo; reposición y ubicación de productos"),
    ORDERS("pedidos por su fecha de registro y su estado actual; para ventas totales usa PAYMENTS"),
    PREPARATION("cantidades de productos por preparar en pedidos aceptados o en preparación"),
    LOCATIONS("estantes registrados por zona o pasillo; la ubicación de un producto se consulta en INVENTORY"),
    PAYMENTS("cobros vigentes o anulados por fecha de registro, separados de los pedidos entregados"),
    INCIDENTS("incidencias por fecha de registro y estado actual"),
    ATTENDANCE("jornadas por fecha local, tardanzas y jornada abierta"),
    STAFF("cuentas operativas activas y desactivadas, por rol"),
    SHIFTS("horarios configurados para el personal activo");

    fun allows(role: Role): Boolean = when (this) {
        INVENTORY, ORDERS -> true
        PREPARATION, LOCATIONS -> role != Role.SELLER
        PAYMENTS -> role.canUsePayments
        INCIDENTS, ATTENDANCE, STAFF, SHIFTS -> role == Role.ADMIN
    }

    val usesPeriod: Boolean get() = this in setOf(ORDERS, PREPARATION, PAYMENTS, INCIDENTS, ATTENDANCE)
}

internal enum class AssistantInventoryFilter { ALL, ACTIVE, INACTIVE, LOW, OUT, AVAILABLE }
internal enum class AssistantDetail { SUMMARY, LIST, LOCATION }
internal enum class AssistantClarification { PRODUCT, PERIOD, TOPIC, UNSUPPORTED, PERMISSION }

internal data class AssistantQuery(
    val topic: AssistantTopic,
    val term: String? = null,
    val inventory: AssistantInventoryFilter = AssistantInventoryFilter.ALL,
    val detail: AssistantDetail = AssistantDetail.SUMMARY,
    val state: String? = null,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val highestPrice: Boolean = false,
    val calculation: AssistantCalculation? = null,
)

internal data class AssistantContext(
    val queries: List<AssistantQuery> = emptyList(),
    val pendingQuestion: String? = null,
)

internal data class AssistantTurn(
    val answer: AssistantAnswer,
    val context: AssistantContext,
)

internal enum class AdminAssistantQuestion(val text: String, vararg variants: String) {
    RESTOCK("¿Qué productos necesitan reposición?", "¿Qué productos tienen stock bajo?"),
    ORDERS_AND_PAYMENTS_TODAY("¿Cómo van los pedidos y los cobros de hoy?", "¿Cómo van los pedidos y cobros de hoy?"),
    INCIDENTS_THIS_WEEK("¿Cuántas incidencias hubo esta semana?", "¿Cuántas incidencias se registraron esta semana?"),
    PENDING_ORDERS("¿Cuántos pedidos pendientes hay?", "¿Cuántos pedidos están pendientes?");

    private val recognized = (listOf(text) + variants).map(String::searchable)

    private fun queries(today: LocalDate): List<AssistantQuery> = when (this) {
        RESTOCK -> listOf(AssistantQuery(
            AssistantTopic.INVENTORY, inventory = AssistantInventoryFilter.LOW, detail = AssistantDetail.LIST,
        ))
        ORDERS_AND_PAYMENTS_TODAY -> listOf(
            AssistantQuery(AssistantTopic.ORDERS, from = today, to = today),
            AssistantQuery(AssistantTopic.PAYMENTS, from = today, to = today),
        )
        INCIDENTS_THIS_WEEK -> listOf(AssistantQuery(
            AssistantTopic.INCIDENTS, from = today.minusDays((today.dayOfWeek.value - 1).toLong()), to = today,
        ))
        PENDING_ORDERS -> listOf(AssistantQuery(
            AssistantTopic.ORDERS, state = OrderStatus.PENDING.code,
            calculation = AssistantCalculation(AssistantOperation.COUNT),
        ))
    }

    companion object {
        val suggestions = listOf(RESTOCK, ORDERS_AND_PAYMENTS_TODAY, INCIDENTS_THIS_WEEK).map(AdminAssistantQuestion::text)

        fun plan(question: String, role: Role, today: LocalDate): AssistantPlan? {
            if (role != Role.ADMIN) return null
            val normalized = question.searchable()
            return entries.firstOrNull { normalized in it.recognized }?.let { AssistantPlan(it.queries(today), null) }
        }
    }
}

internal data class AssistantPlan(val queries: List<AssistantQuery>, val clarification: AssistantClarification?) {
    companion object {
        fun parse(reply: String, today: LocalDate, context: AssistantContext = AssistantContext()): AssistantPlan = try {
            val json = JsonParser.parseString(reply).asJsonObject
            val clarification = json.string("clarification")?.let { enumValueOf<AssistantClarification>(it) }
            val queries = json.getAsJsonArray("queries")?.map { field ->
                val row = field.asJsonObject
                val topic = enumValueOf<AssistantTopic>(row.string("topic") ?: error("topic"))
                val previous = row.get("previous")?.let { reference ->
                    require(reference.asJsonPrimitive.isNumber)
                    context.queries[reference.asString.toInt()].also { require(it.topic == topic) }
                }
                val start = row.string("from")?.let(LocalDate::parse)
                val from = start ?: previous?.from
                val to = row.string("to")?.let(LocalDate::parse) ?: start ?: previous?.to ?: from
                require(from == null || topic.usesPeriod && to != null && from <= to && to <= today)
                require(to == null || from != null)
                val calculation = if (row.has("calculation")) {
                    row.get("calculation").takeUnless { it.isJsonNull }?.asJsonObject?.let {
                        AssistantCalculation(
                            operation = enumValueOf<AssistantOperation>(it.string("operation") ?: error("operation")),
                            measure = it.string("measure")?.let { value -> enumValueOf<AssistantMeasure>(value) },
                            groupBy = it.string("groupBy")?.let { value -> enumValueOf<AssistantGroup>(value) },
                        ).also { value -> require(value.supports(topic)) }
                    }
                } else previous?.calculation
                val highestPrice = row.get("highestPrice")?.takeUnless { it.isJsonNull }?.let {
                    require(it.asJsonPrimitive.isBoolean)
                    it.asBoolean
                } ?: (calculation == null && previous?.highestPrice == true)
                require(!highestPrice || (topic == AssistantTopic.INVENTORY && calculation == null))
                AssistantQuery(
                    topic,
                    term = row.string("term")?.take(100)?.takeIf { it.isNotBlank() } ?: previous?.term,
                    inventory = row.string("inventory")?.let { enumValueOf<AssistantInventoryFilter>(it) }
                        ?: previous?.inventory ?: AssistantInventoryFilter.ALL,
                    detail = row.string("detail")?.let { enumValueOf<AssistantDetail>(it) }
                        ?: previous?.detail ?: AssistantDetail.SUMMARY,
                    state = row.string("state")?.also { require(it in topic.states()) } ?: previous?.state,
                    from = from,
                    to = to,
                    highestPrice = highestPrice,
                    calculation = calculation,
                )
            }.orEmpty().distinct()
            require(queries.size <= 4 && (queries.isNotEmpty()) != (clarification != null))
            AssistantPlan(queries, clarification)
        } catch (error: RuntimeException) {
            throw OperationError("No pude precisar una consulta válida. Indica el producto, estado o período que quieres revisar.", 422, error)
        }
    }
}

private fun AssistantTopic.states(): Set<String> = when (this) {
    AssistantTopic.ORDERS -> setOf("pending", "accepted", "preparing", "ready", "dispatching", "delivered", "canceling", "cancelled")
    AssistantTopic.PAYMENTS -> setOf("paid", "voided")
    AssistantTopic.INCIDENTS -> setOf("open", "review", "resolved")
    AssistantTopic.ATTENDANCE -> setOf("late", "open", "closed")
    else -> emptySet()
}

private fun JsonObject.string(name: String): String? =
    get(name)?.takeUnless { it.isJsonNull }?.let { require(it.asJsonPrimitive.isString); it.asString }

internal fun String.forGemini(): String = trim().take(600)
    .replace(Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b"""), "[correo omitido]")
    .replace(Regex("""(?i)\b(?:bearer[ \t]+[^\s]+|(?:token|clave|contraseña|password)[ \t]*[:=][ \t]*[^\s]+)"""), "[credencial omitida]")
    .replace(Regex("""\b(?:AIza[\w-]{30,}|AQ\.[\w-]{25,}|eyJ[\w-]{10,}\.[\w-]+\.[\w-]+)\b"""), "[credencial omitida]")

internal fun assistantPlanPrompt(
    question: String,
    context: AssistantContext,
    role: Role,
    today: LocalDate,
): String {
    val gson = Gson()
    val previous = context.queries.mapIndexed { index, query ->
        mapOf(
            "index" to index,
            "topic" to query.topic.name, "term" to query.term, "inventory" to query.inventory.name,
            "detail" to query.detail.name, "state" to query.state,
            "from" to query.from?.toString(), "to" to query.to?.toString(),
            "highestPrice" to true.takeIf { query.highestPrice },
            "calculation" to query.calculation,
        ).filterValues { it != null }
    }
    return buildString {
        appendLine("Hoy es $today en America/Lima. La semana comienza el lunes.")
        appendLine("Operaciones habilitadas para ${role.label}:")
        AssistantTopic.entries.filter { it.allows(role) }.forEach { topic ->
            appendLine("- ${topic.name}: ${topic.guidance}. Estados: ${topic.states().joinToString().ifEmpty { "ninguno" }}.")
            topic.calculationGroups()?.let { groups ->
                val measures = AssistantMeasure.entries.filter { it.topic == topic && it.allows(role) }
                    .joinToString { "${it.name} (${it.label})" }.ifEmpty { "ninguna" }
                appendLine("  Conteos disponibles. Medidas numéricas: $measures. Agrupaciones: ${groups.joinToString()}.")
            }
        }
        if (role.canUsePayments) {
            appendLine("INVENTORY permite consultar el precio de venta. Para el mayor precio usa highestPrice: true.")
        }
        if (role == Role.SELLER) appendLine("ORDERS y PAYMENTS solo incluyen los registros del vendedor autenticado.")
        if (role == Role.WAREHOUSE) appendLine("ORDERS y PREPARATION solo incluyen sus pedidos asignados.")
        appendLine("Últimos criterios válidos: ${gson.toJson(previous)}")
        context.pendingQuestion?.let { appendLine("Pregunta pendiente de aclarar: ${gson.toJson(it)}") }
        appendLine("Pregunta nueva: ${gson.toJson(question)}")
    }
}
