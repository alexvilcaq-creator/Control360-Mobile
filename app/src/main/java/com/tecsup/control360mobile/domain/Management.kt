package com.tecsup.control360mobile.domain

data class Customer(val id: Long, val name: String, val document: String)
data class CustomerInput(val name: String, val document: String, val email: String, val phone: String)
data class OrderLine(val productId: Long, val quantity: Int)
data class OrderSubmission(val requestKey: String, val customerId: Long, val lines: List<OrderLine>)

data class ProductInput(
    val sku: String,
    val barcode: String,
    val name: String,
    val description: String,
    val categoryId: Long,
    val locationId: Long?,
    val price: String,
    val minimum: Int,
    val active: Boolean,
)

data class StaffAccount(
    val id: Long, val username: String, val name: String, val role: Role, val active: Boolean,
    val firstName: String, val lastName: String, val email: String,
)
data class StaffAccountInput(
    val username: String, val firstName: String, val lastName: String, val email: String,
    val role: Role, val active: Boolean, val password: String?,
)
data class StaffProfile(val id: Long, val userId: Long, val name: String, val role: Role, val document: String, val position: String, val active: Boolean)
data class StaffInput(val userId: Long, val document: String, val position: String)
data class StaffDirectory(val profiles: List<StaffProfile>, val accounts: List<StaffAccount>)

data class Report(
    val activeWorkers: Int,
    val statuses: Map<OrderStatus, Int>,
    val present: Int,
    val absent: Int?,
    val late: Int,
    val lowStock: List<StockAlert>,
    val topProducts: List<SoldProduct>,
)

data class StockAlert(val sku: String, val name: String, val stock: Int, val minimum: Int)
data class SoldProduct(val sku: String, val name: String, val quantity: Int)
