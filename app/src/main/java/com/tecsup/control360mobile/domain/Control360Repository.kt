package com.tecsup.control360mobile.domain

interface Control360Repository {
    suspend fun dashboard(): Read<Dashboard>
    suspend fun orders(query: String, status: OrderStatus?, page: Int, assignedToMe: Boolean = false): Read<Page<Order>>
    suspend fun order(id: Long): Read<Order>
    suspend fun transition(id: Long, action: OrderAction, worker: Long?, note: String): Order
    suspend fun workers(): List<Worker>
    suspend fun customers(query: String, page: Int): Page<Customer>
    suspend fun createCustomer(input: CustomerInput): Customer
    suspend fun createOrder(submission: OrderSubmission): Order
    suspend fun staff(): StaffDirectory
    suspend fun saveWorker(id: Long?, input: StaffInput): StaffProfile
    suspend fun saveAccount(id: Long?, input: StaffAccountInput): StaffAccount
    suspend fun report(start: String, end: String): Read<Report>
    suspend fun payments(query: String, page: Int): Page<Payment>
    suspend fun recordPayment(orderId: Long, method: PaymentMethod, cashReceived: String?, reference: String): Payment
    suspend fun voidPayment(id: Long, reason: String): Payment

    suspend fun products(
        query: String,
        category: Long?,
        lowStock: Boolean,
        page: Int,
    ): Read<Page<Product>>

    suspend fun categories(): Read<List<Category>>
    suspend fun warehouseLocations(): Read<List<WarehouseLocation>>
    suspend fun warehouseProducts(): List<WarehouseProduct>
    suspend fun product(id: Long): Read<Product>
    suspend fun saveProduct(id: Long?, input: ProductInput): Product
    suspend fun scan(code: String): Read<Product>
    suspend fun adjustStock(id: Long, delta: Int, reason: String): StockAdjustment
    suspend fun incidents(status: IncidentStatus?, page: Int): Page<InventoryIncident>
    suspend fun reportIncident(productId: Long?, kind: IncidentKind, description: String): InventoryIncident
    suspend fun reviewIncident(id: Long, status: IncidentStatus, note: String): InventoryIncident

    suspend fun attendanceState(): AttendanceState
    suspend fun attendanceRequests(page: Int, status: RequestStatus?): Page<AttendanceRequest>
    suspend fun attendanceRecords(page: Int): Page<AttendanceRecord>
    suspend fun punch(action: Punch): AttendanceRequest
    suspend fun decide(id: Long, decision: RequestStatus, note: String): AttendanceRequest

    suspend fun notices(page: Int): Page<Notice>
    suspend fun markRead(id: Long?)
    suspend fun recent(): List<Recent>
    suspend fun assistantAvailability(path: String): AssistantAvailability
    suspend fun ask(question: String, scope: AiScope, path: String): AssistantAnswer
}
