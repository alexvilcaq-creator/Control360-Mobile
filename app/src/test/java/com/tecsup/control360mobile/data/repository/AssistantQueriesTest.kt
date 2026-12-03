package com.tecsup.control360mobile.data.repository

import com.tecsup.control360mobile.domain.*
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AssistantQueriesTest {
    private val today = LocalDate.parse("2026-12-03")

    @Test fun administratorSuggestionsReadCurrentRecordsWithTheExpectedScope() = runBlocking {
        val assistant = queryReader(
            Role.ADMIN,
            products = { listOf(product(1, "Té", 1, 2, 0, null), product(2, "Café", 5, 2, 0, null)) },
            orders = { listOf(
                order(1, OrderStatus.PENDING, "2026-12-03T05:00:00Z"),
                order(2, OrderStatus.PREPARING, "2026-12-03T04:59:59Z"),
            ) },
            payments = { listOf(payment("paid", "10.10"), payment("voided", "90.00")) },
            incidents = { listOf(
                InventoryIncident(1, null, "Privado", "lost", "", IncidentStatus.OPEN, "2026-11-30T05:00:00Z"),
                InventoryIncident(2, null, "Privado", "other", "", IncidentStatus.RESOLVED, "2026-12-03T10:30:00Z"),
                InventoryIncident(3, null, "Privado", "other", "", IncidentStatus.RESOLVED, "2026-11-30T04:59:59Z"),
            ) },
        )
        val (restock, sales, incidents) = AdminAssistantQuestion.suggestions.map { question ->
            assistant.read(requireNotNull(AdminAssistantQuestion.plan(question, Role.ADMIN, today)).queries)
        }
        assertEquals(1L, (restock.single().links.single() as AssistantLink.Product).id)
        assertTrue(sales[0].lines.contains("Pendiente: 1"))
        assertFalse(sales[0].lines.any { "En preparación" in it })
        assertTrue(sales[1].lines.contains("Total cobrado vigente: S/ 10.10"))
        assertTrue(incidents.single().lines.containsAll(listOf("2 incidencias coinciden.", "Abierta: 1", "Resuelta: 1")))
    }

    @Test fun knownQuestionsNormalizePunctuationWithoutCapturingOtherFiltersOrRoles() {
        val pending = AdminAssistantQuestion.plan("CUANTOS PEDIDOS ESTAN PENDIENTES", Role.ADMIN, today)
        assertEquals(
            AssistantQuery(AssistantTopic.ORDERS, state = "pending", calculation = AssistantCalculation(AssistantOperation.COUNT)),
            pending?.queries?.single(),
        )
        assertNull(AdminAssistantQuestion.plan("¿Cuántas incidencias hubo esta semana en la zona A?", Role.ADMIN, today))
        assertNull(AdminAssistantQuestion.plan(AdminAssistantQuestion.INCIDENTS_THIS_WEEK.text, Role.WAREHOUSE, today))
    }

    @Test fun locatesProductsFromAnAuthorizedOrderUsingCurrentShelfIds() = runBlocking {
        val line = OrderItem(1, "BEB-001", "Té", 2, null)
        val current = WarehouseLocation(70, "A", "01", "A1")
        val assigned = order(7, OrderStatus.PREPARING, "2026-12-03T12:00:00Z").copy(items = listOf(line))
        val reader = AssistantQueries(Role.WAREHOUSE, { emptyList() }, { listOf(assigned) }, { emptyList() },
            { emptyList() }, { emptyList() }, { emptyList() }, { emptyList() }, { AssistantSchedules(0, 0, emptyList()) },
            locateItems = { resolveOrderLocations(it, mapOf(1L to current.id), mapOf(current.id to current)) })
        val query = AssistantQuery(AssistantTopic.ORDERS, term = "PED-0007", detail = AssistantDetail.LOCATION)
        val answer = reader.read(listOf(query)).single()
        assertTrue(answer.lines.single().contains(current.label))
        assertEquals(current.id, (answer.links.single() as AssistantLink.Shelf).id)
        assertTrue(reader.read(listOf(query.copy(term = "PED-0099"))).single().links.isEmpty())
    }

    @Test fun interpretsMultipleReadOperationsAndPreservesTypedFollowUpCriteria() {
        val previous = AssistantPlan.parse(
            """{"queries":[{"topic":"INVENTORY","inventory":"LOW","detail":"LIST"},
            {"topic":"ORDERS","state":"pending","from":"2026-12-03"}]}""", today,
        ).queries
        val prompt = assistantPlanPrompt("¿Y dónde están ubicados?", AssistantContext(previous), Role.ADMIN, today)
        assertTrue(prompt.contains("\"inventory\":\"LOW\""))
        assertTrue(prompt.contains("\"state\":\"pending\""))
        assertTrue(prompt.contains("\"to\":\"2026-12-03\""))
        assertTrue(prompt.contains("America/Lima"))
        assertEquals(2, previous.size)
        val followUp = AssistantPlan.parse(
            """{"queries":[{"topic":"INVENTORY","previous":0,"detail":"LOCATION"}]}""", today, AssistantContext(previous),
        ).queries.single()
        assertEquals(previous.first().copy(detail = AssistantDetail.LOCATION), followUp)
        val invalidReference = assertThrows(OperationError::class.java) {
            AssistantPlan.parse("""{"queries":[{"topic":"STAFF","previous":0}]}""", today, AssistantContext(previous))
        }
        assertEquals(422, invalidReference.status)
        assertEquals(AssistantClarification.PRODUCT, AssistantPlan.parse("""{"queries":[],"clarification":"PRODUCT"}""", today).clarification)
    }

    @Test fun thePresentationCannotReplaceComputedStockOrLinks() {
        val inventory = AssistantQuery(AssistantTopic.INVENTORY, term = "BEB-001")
        val verified = AssistantSection("Inventario actual", listOf("3 disponibles"), listOf(AssistantLink.Product(1, "Ver producto")))
        val reply = """{"order":[0],"style":"SUMMARY","text":"9000 disponibles","url":"inventada"}"""
        val answer = renderAssistantAnswer("modelo", listOf(inventory), listOf(verified), Result.success(reply))
        assertEquals(listOf(verified), answer.sections)
        assertFalse(answer.text.contains("9000"))
        val invalid = renderAssistantAnswer("modelo", listOf(inventory), listOf(verified), Result.success("""{"order":[1],"style":"SUMMARY"}"""))
        assertEquals(listOf(verified), invalid.sections)
        assertTrue(invalid.text.contains("Gemini no pudo organizar"))
    }

    @Test fun rejectsUnknownFunctionsInvalidDatesAndInventedStatus() {
        val invalid = listOf(
            """{"queries":[{"topic":"DELETE_PRODUCTS"}]}""",
            """{"queries":[{"topic":"INVENTORY","from":"2026-11-01"}]}""",
            """{"queries":[{"topic":"ORDERS","from":"2026-12-04"}]}""",
            """{"queries":[{"topic":"ORDERS","state":"shipped"}]}""",
            """{"queries":[{"topic":"ORDERS","calculation":{"operation":"SUM","measure":"STOCK"}}]}""",
            """{"queries":[{"topic":"INVENTORY","calculation":{"operation":"COUNT","groupBy":"DAY"}}]}""",
            """{"queries":[{"topic":"PAYMENTS","calculation":{"operation":"COUNT","measure":"PAYMENT_AMOUNT"}}]}""",
        )
        invalid.forEach { input ->
            assertEquals(422, assertThrows(OperationError::class.java) { AssistantPlan.parse(input, today) }.status)
        }
    }

    @Test fun usesFreshBalancesAfterAChangeAndLocatesTheLowStockCohort() = runBlocking {
        var catalog = listOf(product(1, "Coca-Cola", 3, 3, 8, 42), product(2, "Té", 9, 4, 0, null))
        val assistant = queryReader(Role.WAREHOUSE, products = { catalog })
        val low = AssistantQuery(AssistantTopic.INVENTORY, inventory = AssistantInventoryFilter.LOW, detail = AssistantDetail.LIST)
        val before = assistant.read(listOf(low)).single()
        assertTrue(before.lines.any { "Coca-Cola" in it && "3 disponibles" in it && "8 reservadas" in it && "mínimo 3" in it })
        val places = assistant.read(listOf(low.copy(detail = AssistantDetail.LOCATION))).single()
        assertEquals(42L, (places.links.single() as AssistantLink.Shelf).id)

        catalog = catalog.map { if (it.id == 1L) it.copy(stock = 11, heldStock = 1) else it }
        assertTrue(assistant.read(listOf(low)).single().lines.last().startsWith("No hay registros"))
        val lookup = AssistantQuery(AssistantTopic.INVENTORY, term = "coca cola", detail = AssistantDetail.LOCATION)
        assertEquals(42L, (assistant.read(listOf(lookup)).single().links.single() as AssistantLink.Shelf).id)
        assertTrue(assistant.read(listOf(lookup.copy(term = "té"))).single().lines.any { "Ubicación sin registrar" in it })
    }

    @Test fun listingAfterTheInventorySummaryReturnsProductNamesAndLinks() = runBlocking {
        val catalog = (1L..8).map { product(it, "Producto $it", 8, 2, 0, null) }
        val assistant = queryReader(Role.ADMIN, products = { catalog })
        val summary = AssistantQuery(AssistantTopic.INVENTORY)
        assertTrue(assistant.read(listOf(summary)).single().lines.first().startsWith("8 productos activos"))
        val followUp = AssistantPlan.parse(
            """{"queries":[{"topic":"INVENTORY","previous":0,"detail":"LIST"}]}""", today, AssistantContext(listOf(summary)),
        )
        val listing = assistant.read(followUp.queries).single()
        assertEquals("Lista de productos", listing.title)
        assertEquals(catalog.map(Product::id), listing.links.map { (it as AssistantLink.Product).id })
        assertTrue(catalog.all { product -> listing.lines.any { "${product.name} (${product.sku})" in it } })
    }

    @Test fun highestSellingPriceUsesNumericComparisonAndReportsTiesAmongActiveProducts() = runBlocking {
        val catalog = listOf(
            product(1, "Té", 5, 2, 0, null).copy(price = "9.90"),
            product(2, "Café", 0, 2, 0, 42).copy(price = "12.00"),
            product(3, "Cacao", 4, 2, 0, 43).copy(price = "12.0"),
            product(4, "Retirado", 4, 2, 0, null).copy(price = "99.99", active = false),
        )
        val assistant = queryReader(Role.ADMIN, products = { catalog })
        val plan = AssistantPlan.parse(
            """{"queries":[{"topic":"INVENTORY","highestPrice":true,"detail":"LIST"}]}""", today,
        )
        val result = assistant.read(plan.queries).single()
        assertEquals(listOf(2L, 3L), result.links.map { (it as AssistantLink.Product).id })
        assertTrue(result.lines.first().startsWith("2 productos empatan"))
        assertTrue(result.lines.any { "Café" in it && "S/ 12.00" in it })
        val location = AssistantPlan.parse(
            """{"queries":[{"topic":"INVENTORY","previous":0,"detail":"LOCATION"}]}""", today, AssistantContext(plan.queries),
        )
        assertEquals(listOf(42L, 43L), assistant.read(location.queries).single().links.map { (it as AssistantLink.Shelf).id })
    }

    @Test fun inventoryCalculationsCanBeGroupedOrFollowedByAFilteredList() = runBlocking {
        val catalog = listOf(
            product(1, "Té", 5, 2, 0, 42).copy(price = "3.50"),
            product(2, "Café", 2, 2, 0, 43).copy(price = "12.00"),
            product(3, "Galletas", 9, 2, 0, null).copy(category = "Abarrotes", price = "4.00"),
            product(4, "Retirado", 30, 2, 0, null).copy(active = false),
        )
        val assistant = queryReader(Role.ADMIN, products = { catalog })
        val plan = AssistantPlan.parse(
            """{"queries":[{"topic":"INVENTORY","inventory":"ACTIVE","calculation":{"operation":"SUM","measure":"STOCK","groupBy":"CATEGORY"}}]}""",
            today,
        )
        val result = assistant.read(plan.queries).single()
        assertEquals(listOf("Abarrotes · Total de unidades disponibles: 9.", "Bebidas · Total de unidades disponibles: 7."), result.lines)

        val context = AssistantContext(plan.queries)
        val minimum = AssistantPlan.parse(
            """{"queries":[{"topic":"INVENTORY","previous":0,"detail":"LOCATION","calculation":{"operation":"MINIMUM","measure":"SALE_PRICE"}}]}""",
            today, context,
        )
        val cheapest = assistant.read(minimum.queries).single()
        assertEquals("Mínimo del precio de venta por unidad: S/ 3.50.", cheapest.lines.first())
        assertEquals(42L, (cheapest.links.single() as AssistantLink.Shelf).id)

        val list = AssistantPlan.parse(
            """{"queries":[{"topic":"INVENTORY","previous":0,"detail":"LIST","calculation":null}]}""",
            today, context,
        )
        assertEquals(AssistantInventoryFilter.ACTIVE, list.queries.single().inventory)
        assertEquals(3, assistant.read(list.queries).single().links.size)
    }

    @Test fun paymentCalculationsGroupByLimaDayAndExcludeVoidedAmountsByDefault() = runBlocking {
        val assistant = queryReader(Role.SELLER, payments = { listOf(
            payment("paid", "22.50"),
            payment("paid", "10.10").copy(created = "2026-12-03T04:59:59Z"),
            payment("voided", "100.00"),
        ) })
        val sum = AssistantCalculation(AssistantOperation.SUM, AssistantMeasure.PAYMENT_AMOUNT, AssistantGroup.DAY)
        val query = AssistantQuery(AssistantTopic.PAYMENTS, from = today.minusDays(1), to = today, calculation = sum)
        val result = assistant.read(listOf(query)).single()
        assertEquals("Cobros vigentes", result.title)
        assertEquals(listOf(
            "2026-12-02 · Total del importe de los cobros: S/ 10.10.",
            "2026-12-03 · Total del importe de los cobros: S/ 22.50.",
        ), result.lines.drop(1))
        val average = query.copy(calculation = sum.copy(operation = AssistantOperation.AVERAGE, groupBy = null))
        assertEquals("Promedio del importe de los cobros: S/ 16.30.", assistant.read(listOf(average)).single().lines.last())
    }

    @Test fun countsOnlyMatchingProductUnitsFromTheSelectedOrders() = runBlocking {
        val delivered = order(1, OrderStatus.DELIVERED, "2026-12-03T05:00:00Z").copy(items = listOf(
            OrderItem(1, "BEB-001", "Té", 2, null),
            OrderItem(2, "BEB-002", "Café", 9, null),
        ))
        val pending = delivered.copy(id = 2, status = OrderStatus.PENDING)
        val assistant = queryReader(Role.SELLER, orders = { listOf(delivered, pending) })
        val query = AssistantQuery(AssistantTopic.ORDERS, term = "BEB-001", state = "delivered",
            calculation = AssistantCalculation(AssistantOperation.SUM, AssistantMeasure.ORDER_UNITS))
        assertEquals(listOf("Total de unidades de los pedidos: 2."), assistant.read(listOf(query)).single().lines)
    }

    @Test fun countsOrdersIncidentsAndPaymentsUsingLimaDatesAndBusinessStatuses() = runBlocking {
        val assistant = queryReader(Role.ADMIN,
            orders = { listOf(
                order(1, OrderStatus.PENDING, "2026-12-03T05:00:00Z"),
                order(2, OrderStatus.PENDING, "2026-12-03T04:59:59Z"),
                order(3, OrderStatus.CANCELLED, "2026-12-03T09:00:00Z"),
                order(4, OrderStatus.DELIVERED, "2026-12-03T12:00:00Z"),
            ) },
            payments = { listOf(
                payment("paid", "22.50"), payment("paid", "10.10"), payment("voided", "100.00"),
            ) },
            incidents = { listOf(
                InventoryIncident(1, "Coca-Cola", "Privado", "lost", "Privado", IncidentStatus.OPEN, "2026-12-03T12:00:00Z"),
                InventoryIncident(2, null, "Privado", "other", "Privado", IncidentStatus.REVIEW, "2026-12-01T12:00:00Z"),
            ) },
        )
        val result = assistant.read(listOf(
            AssistantQuery(AssistantTopic.ORDERS, from = today, to = today),
            AssistantQuery(AssistantTopic.PAYMENTS, from = today, to = today),
            AssistantQuery(AssistantTopic.INCIDENTS, from = today.minusDays(3), to = today),
        ))
        assertTrue(result[0].lines.containsAll(listOf("3 pedidos coinciden.", "Pendiente: 1", "Cancelado: 1", "Entregado: 1")))
        assertTrue(result[1].lines.contains("Total cobrado vigente: S/ 32.60"))
        assertTrue(result[2].lines.containsAll(listOf("2 incidencias coinciden.", "Abierta: 1", "En revisión: 1")))
        assertFalse(result[2].lines.any { "Privado" in it })
    }

    @Test fun validatesAllRolePermissionsBeforeReadingAndDoesNotExposeStaffInThePrompt() = runBlocking {
        var read = false
        val seller = queryReader(Role.SELLER, products = { read = true; emptyList() }, incidents = { error("Incidencias no autorizadas") })
        val denied = runCatching {
            seller.read(listOf(AssistantQuery(AssistantTopic.INVENTORY), AssistantQuery(AssistantTopic.INCIDENTS)))
        }.exceptionOrNull() as OperationError
        assertEquals(403, denied.status)
        assertFalse(read)
        val worker = queryReader(Role.WAREHOUSE, payments = { error("Cobros no autorizados") })
        assertEquals(403, (runCatching { worker.read(listOf(AssistantQuery(AssistantTopic.PAYMENTS))) }.exceptionOrNull() as OperationError).status)
        val workerInventory = queryReader(Role.WAREHOUSE, products = { error("Precios no autorizados") })
        val price = AssistantQuery(AssistantTopic.INVENTORY, highestPrice = true)
        assertEquals(403, (runCatching { workerInventory.read(listOf(price)) }.exceptionOrNull() as OperationError).status)
        val stockValue = AssistantQuery(AssistantTopic.INVENTORY,
            calculation = AssistantCalculation(AssistantOperation.SUM, AssistantMeasure.STOCK_VALUE))
        assertEquals(403, (runCatching { workerInventory.read(listOf(stockValue)) }.exceptionOrNull() as OperationError).status)
        assertFalse(assistantPlanPrompt("Hola", AssistantContext(), Role.WAREHOUSE, today).contains("STOCK_VALUE"))
        assertFalse(assistantPlanPrompt("Hola", AssistantContext(), Role.SELLER, today).contains("SHIFTS"))
    }

    @Test fun combinesAssignedPreparationWithLocationsAndKeepsPersonalFieldsOutOfFacts() = runBlocking {
        val order = order(1, OrderStatus.PREPARING, "2026-12-03T10:00:00Z").copy(
            items = listOf(OrderItem(1, "BEB-001", "Coca-Cola", 4, null)),
        )
        val assistant = queryReader(Role.WAREHOUSE, orders = { listOf(order) }, products = { listOf(product(1, "Coca-Cola", 2, 3, 4, 42)) })
        val results = assistant.read(listOf(
            AssistantQuery(AssistantTopic.PREPARATION),
            AssistantQuery(AssistantTopic.INVENTORY, term = "BEB-001", detail = AssistantDetail.LOCATION),
        ))
        assertTrue(results[0].lines.any { "4 unidades solicitadas" in it })
        assertEquals(AssistantLink.Order(1, "Abrir PED-0001"), results[0].links.single())
        assertEquals(42L, (results[1].links.single() as AssistantLink.Shelf).id)
        assertFalse(results.flattenFacts().any { "Cliente privado" in it || "Empleado privado" in it })
    }

    @Test fun removesCommonCredentialFormatsAndEmailFromQuestions() {
        val question = "Revisa BEB-001 por mi correo tienda@example.com y token=privado"
        assertEquals("Revisa BEB-001 por mi correo [correo omitido] y [credencial omitida]", question.forGemini())
    }

    private fun List<AssistantSection>.flattenFacts() = flatMap(AssistantSection::lines)

    private fun queryReader(
        role: Role,
        products: suspend () -> List<Product> = { emptyList() },
        orders: suspend () -> List<Order> = { emptyList() },
        payments: suspend () -> List<Payment> = { emptyList() },
        incidents: suspend () -> List<InventoryIncident> = { emptyList() },
    ) = AssistantQueries(role, products, orders, { emptyList() }, payments, incidents, { emptyList() },
        { emptyList() }, { AssistantSchedules(0, 0, emptyList()) })

    private fun product(id: Long, name: String, stock: Int, minimum: Int, held: Int, locationId: Long?) = Product(
        id, "BEB-00$id", null, name, "", "Bebidas", 1, locationId?.let { "Zona B · Pasillo 02 · Estante E1" },
        stock, minimum, "6.50", true, "", locationId = locationId, heldStock = held,
    )

    private fun order(id: Long, status: OrderStatus, created: String) =
        Order(id, "Cliente privado", "Empleado privado", "Empleado privado", status, "30.00", created, created)

    private fun payment(status: String, amount: String) =
        Payment(1, "COB-1", 1, "Cliente privado", "Empleado privado", "cash", amount, null, null, "privado",
            "2026-12-03T12:00:00Z", status)
}
