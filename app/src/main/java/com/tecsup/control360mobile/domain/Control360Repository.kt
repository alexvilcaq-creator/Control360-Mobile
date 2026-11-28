package com.tecsup.control360mobile.domain

interface Control360Repository {
    suspend fun dashboard(): Read<Dashboard>
    suspend fun orders(query: String, status: OrderStatus?, page: Int): Read<Page<Order>>
    suspend fun order(id: Long): Read<Order>
    suspend fun transition(id: Long, action: OrderAction, worker: Long?, note: String): Order
    suspend fun workers(): List<Worker>

    suspend fun products(
        query: String,
        category: Long?,
        lowStock: Boolean,
        page: Int,
    ): Read<Page<Product>>

    suspend fun categories(): Read<List<Category>>
    suspend fun product(id: Long): Read<Product>
    suspend fun scan(code: String): Read<Product>
    suspend fun adjustStock(id: Long, delta: Int, reason: String): StockAdjustment

    suspend fun attendanceState(): AttendanceState
    suspend fun attendanceRequests(page: Int, status: RequestStatus?): Page<AttendanceRequest>
    suspend fun attendanceRecords(page: Int): Page<AttendanceRecord>
    suspend fun punch(action: Punch): AttendanceRequest
    suspend fun decide(id: Long, decision: RequestStatus, note: String): AttendanceRequest

    suspend fun notices(page: Int): Page<Notice>
    suspend fun markRead(id: Long?)
    suspend fun recent(): List<Recent>
    suspend fun ask(question: String, scope: AiScope, path: String): AssistantAnswer
}
