package com.tecsup.control360mobile.data.remote

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Url

private const val API = "api/v1/"

internal interface DjangoApi {
    @GET(API + "auth/csrf/")
    suspend fun csrf(): CsrfDto

    @POST(API + "auth/login/")
    suspend fun login(@Body request: CredentialsDto): LoginDto

    @Headers("Cache-Control: no-cache")
    @GET(API + "auth/me/")
    suspend fun me(): UserDto

    @POST(API + "auth/logout/")
    suspend fun logout()

    @GET(API + "dashboard/")
    suspend fun dashboard(): DashboardDto

    @GET(API + "orders/")
    suspend fun orders(
        @Query("search") search: String?,
        @Query("status") status: String?,
        @Query("page") page: Int,
        @Query("mine") assignedToMe: Boolean? = null,
    ): PageDto<OrderDto>

    @POST(API + "orders/")
    suspend fun createOrder(@Body input: OrderInputDto): OrderDto

    @POST(API + "customers/")
    suspend fun createCustomer(@Body input: CustomerInputDto): CustomerDto

    @GET(API + "customers/")
    suspend fun customers(@Query("search") search: String?, @Query("page") page: Int): PageDto<CustomerDto>

    @GET(API + "reports/")
    suspend fun report(@Query("start") start: String, @Query("end") end: String): ReportDto

    @GET(API + "orders/{id}/")
    suspend fun order(@Path("id") id: Long): OrderDto

    @POST(API + "orders/{id}/transition/")
    suspend fun transition(@Path("id") id: Long, @Body request: TransitionDto): OrderDto

    @GET(API + "payments/")
    suspend fun payments(@Query("search") search: String?, @Query("page") page: Int): PageDto<PaymentDto>

    @POST(API + "orders/{id}/payment/")
    suspend fun recordPayment(@Path("id") id: Long, @Body request: PaymentInputDto): PaymentDto

    @POST(API + "payments/{id}/void/")
    suspend fun voidPayment(@Path("id") id: Long, @Body request: VoidPaymentDto): PaymentDto

    @GET(API + "workers/")
    suspend fun workers(@Query("page") page: Int): PageDto<WorkerDto>

    @GET(API + "accounts/")
    suspend fun accounts(@Query("page") page: Int): PageDto<StaffAccountDto>

    @GET(API + "accounts/{id}/")
    suspend fun account(@Path("id") id: Long): StaffAccountDto

    @POST(API + "accounts/")
    suspend fun createAccount(@Body input: StaffAccountInputDto): StaffAccountDto

    @PATCH(API + "accounts/{id}/")
    suspend fun updateAccount(@Path("id") id: Long, @Body input: StaffAccountInputDto): StaffAccountDto

    @POST(API + "workers/")
    suspend fun createWorker(@Body input: StaffInputDto): WorkerDto

    @PATCH(API + "workers/{id}/")
    suspend fun updateWorker(@Path("id") id: Long, @Body input: StaffInputDto): WorkerDto

    @GET(API + "products/")
    suspend fun products(
        @Query("search") search: String?,
        @Query("category") category: Long?,
        @Query("stock") stock: String?,
        @Query("page") page: Int,
        @Query("ordering") ordering: String? = null,
    ): PageDto<ProductDto>

    @POST(API + "products/")
    suspend fun createProduct(@Body input: RequestBody): ProductDto

    @PATCH(API + "products/{id}/")
    suspend fun updateProduct(@Path("id") id: Long, @Body input: RequestBody): ProductDto

    @GET(API + "products/{id}/")
    suspend fun product(@Path("id") id: Long): ProductDto

    @GET(API + "products/scan/")
    suspend fun scan(@Query("code") code: String): ProductDto

    @POST(API + "products/{id}/movements/")
    suspend fun adjustStock(@Path("id") id: Long, @Body request: MovementInputDto): MovementDto

    @GET(API + "incidents/")
    suspend fun incidents(@Query("status") status: String?, @Query("page") page: Int): PageDto<IncidentDto>

    @POST(API + "incidents/")
    suspend fun reportIncident(@Body request: IncidentInputDto): IncidentDto

    @POST(API + "incidents/{id}/review/")
    suspend fun reviewIncident(@Path("id") id: Long, @Body request: IncidentReviewDto): IncidentDto

    @GET(API + "categories/")
    suspend fun categories(@Query("page") page: Int): PageDto<CategoryDto>

    @GET(API + "locations/")
    suspend fun locations(@Query("page") page: Int): PageDto<LocationDto>

    @GET(API + "attendance/state/")
    suspend fun attendanceState(): AttendanceStateDto

    @GET(API + "attendance-requests/")
    suspend fun attendanceRequests(
        @Query("page") page: Int,
        @Query("status") status: String?,
    ): PageDto<AttendanceRequestDto>

    @GET(API + "attendance/")
    suspend fun attendanceRecords(@Query("page") page: Int): PageDto<AttendanceRecordDto>

    @POST(API + "attendance/punch/")
    suspend fun punch(@Body request: PunchDto): AttendanceRequestDto

    @POST(API + "attendance-requests/{id}/decide/")
    suspend fun decide(@Path("id") id: Long, @Body request: DecisionDto): AttendanceRequestDto

    @GET(API + "notifications/")
    suspend fun notices(@Query("page") page: Int): PageDto<NoticeDto>

    @POST(API + "notifications/{id}/read/")
    suspend fun markRead(@Path("id") id: Long)

    @POST(API + "notifications/read-all/")
    suspend fun markAllRead()

    @POST
    suspend fun pushDevice(@Url path: String, @Body request: PushDeviceDto)

    @GET
    suspend fun assistantStatus(@Url path: String): AssistantStatusDto

    @POST
    suspend fun ask(@Url path: String, @Body request: AssistantInputDto): AssistantDto
}

internal data class PageDto<T>(val count: Int, val next: String?, val results: List<T>)
internal data class CsrfDto(val csrfToken: String)
internal data class CredentialsDto(val username: String, val password: String)
internal data class LoginDto(val user: UserDto, val csrfToken: String)
internal data class UserDto(val id: Long, val username: String, val name: String, val role: String)
internal data class TransitionDto(
    val action: String,
    @SerializedName("worker_id") val workerId: Long?,
    val note: String?,
)

internal data class OrderDto(
    val id: Long,
    @SerializedName("customer_name") val customer: String,
    @SerializedName("seller_name") val seller: String,
    @SerializedName("assignee_name") val assignee: String?,
    val status: String,
    val total: String,
    @SerializedName("created_at") val created: String,
    @SerializedName("updated_at") val updated: String,
    val actions: List<String>,
    val items: List<OrderItemDto>?,
    val history: List<OrderEventDto>?,
    val payment: PaymentDto? = null,
)

internal data class PaymentInputDto(
    val method: String,
    @SerializedName("cash_received") val cashReceived: String?,
    val reference: String,
)

internal data class VoidPaymentDto(val reason: String)

internal data class PaymentDto(
    val id: Long,
    val number: String,
    @SerializedName("order") val orderId: Long,
    val customer: String,
    @SerializedName("cashier_name") val cashier: String,
    val method: String,
    val amount: String,
    @SerializedName("cash_received") val cashReceived: String?,
    val change: String?,
    val reference: String,
    @SerializedName("created_at") val created: String,
    val status: String,
    @SerializedName("void_reason") val voidReason: String?,
)

internal data class IncidentInputDto(
    @SerializedName("product") val productId: Long?,
    val kind: String,
    val description: String,
)

internal data class IncidentReviewDto(val status: String, val note: String)

internal data class IncidentDto(
    val id: Long,
    @SerializedName("product_name") val product: String?,
    @SerializedName("reporter_name") val reporter: String,
    val kind: String,
    val description: String,
    val status: String,
    @SerializedName("created_at") val created: String,
    val history: List<IncidentEventDto>?,
)

internal data class IncidentEventDto(
    @SerializedName("reviewer_name") val reviewer: String,
    val status: String,
    val note: String,
    @SerializedName("created_at") val created: String,
)

internal data class OrderItemDto(
    @SerializedName("product") val productId: Long,
    val sku: String,
    val name: String,
    val quantity: Int,
    val location: String?,
    @SerializedName("location_detail") val locationDetail: LocationDto? = null,
)

internal data class OrderEventDto(
    val id: Long,
    val actor: String?,
    val status: String,
    val note: String?,
    @SerializedName("created_at") val created: String,
)

internal data class OrderInputDto(
    @SerializedName("request_key") val requestKey: String,
    val customer: Long,
    val items: List<OrderLineDto>,
)
internal data class OrderLineDto(val product: Long, val quantity: Int)
internal data class CustomerInputDto(val name: String, val document: String, val email: String, val phone: String)
internal data class CustomerDto(val id: Long, val name: String, val document: String)
internal data class WorkerDto(
    val id: Long,
    val name: String,
    val role: String,
    val active: Boolean,
    val user: Long,
    val document: String,
    val position: String,
)

internal data class StaffInputDto(val user: Long, val document: String, val position: String)
internal data class StaffAccountInputDto(
    val username: String,
    @SerializedName("first_name") val firstName: String,
    @SerializedName("last_name") val lastName: String,
    val email: String,
    val role: String,
    @SerializedName("is_active") val active: Boolean,
    val password: String?,
)
internal data class StaffAccountDto(
    val id: Long,
    val username: String,
    @SerializedName("first_name") val firstName: String,
    @SerializedName("last_name") val lastName: String,
    val email: String,
    val role: String,
    @SerializedName("is_active") val active: Boolean,
)
internal data class ReportDto(
    @SerializedName("active_workers") val activeWorkers: Int,
    val statuses: List<StatusCountDto>,
    val attendance: AttendanceMetricsDto,
    @SerializedName("low_stock") val lowStock: List<StockAlertDto>,
    @SerializedName("top_products") val topProducts: List<SoldProductDto>,
)
internal data class AttendanceMetricsDto(val present: Int, val absent: Int, val late: Int)
internal data class StockAlertDto(
    val sku: String, val name: String, val stock: Int, @SerializedName("minimum_stock") val minimum: Int,
)
internal data class SoldProductDto(val sku: String, val name: String, val quantity: Int)
internal data class CategoryDto(val id: Long, val name: String)
internal data class LocationDto(val id: Long, val zone: String, val aisle: String, val shelf: String)

internal data class ProductDto(
    val id: Long,
    val sku: String,
    val barcode: String?,
    val name: String,
    val description: String,
    @SerializedName("category") val categoryId: Long,
    @SerializedName("category_name") val category: String,
    @SerializedName("location_label") val location: String?,
    val stock: Int,
    @SerializedName("minimum_stock") val minimum: Int,
    val price: String,
    @SerializedName("is_active") val active: Boolean,
    @SerializedName("updated_at") val updated: String,
    @SerializedName(value = "photo_url", alternate = ["image_url"]) val photo: JsonElement? = null,
    @SerializedName("location") val locationId: Long? = null,
)

internal data class MovementInputDto(val delta: Int, val reason: String)
internal data class MovementDto(
    val balance: Int,
    @SerializedName("created_at") val created: String,
)

internal data class DashboardDto(
    val pending: Int,
    val products: Int,
    @SerializedName("low_stock") val lowStock: Int,
    val statuses: List<StatusCountDto>,
    val trend: List<TrendDto>,
    val recent: List<OrderDto>,
    @SerializedName("pending_attendance") val pendingAttendance: Int? = null,
    val present: Int? = null,
    @SerializedName("paid_today") val paidToday: String? = null,
    @SerializedName("paid_count") val paidCount: Int? = null,
    @SerializedName("open_incidents") val openIncidents: Int? = null,
    val assigned: Int? = null,
    val employed: Int? = null,
    val late: Int? = null,
)

internal data class StatusCountDto(val status: String, val count: Int)
internal data class TrendDto(val date: String, val count: Int)

internal data class AttendanceStateDto(
    val linked: Boolean,
    val schedule: ShiftDto?,
    val open: Boolean,
    val pending: Boolean,
    @SerializedName("can_request") val canRequest: Boolean,
)

internal data class ShiftDto(
    val name: String,
    @SerializedName("starts_at") val starts: String,
    @SerializedName("ends_at") val ends: String,
    @SerializedName("working_today") val workingToday: Boolean,
)

internal data class AttendanceRequestDto(
    val id: Long,
    @SerializedName("worker_name") val worker: String,
    @SerializedName("shift_name") val shift: String,
    @SerializedName("date") val day: String,
    val action: String,
    val status: String,
    @SerializedName("requested_at") val requested: String,
    @SerializedName("decided_at") val decided: String?,
    val reviewer: String?,
    val note: String?,
)

internal data class AttendanceRecordDto(
    val id: Long,
    @SerializedName("worker_name") val worker: String,
    @SerializedName("shift_name") val shift: String,
    @SerializedName("date") val day: String,
    @SerializedName("clock_in") val clockIn: String,
    @SerializedName("clock_out") val clockOut: String?,
    @SerializedName("late_minutes") val lateMinutes: Int? = null,
)

internal data class PunchDto(val action: String)
internal data class DecisionDto(val decision: String, val note: String)

internal data class NoticeDto(
    val id: Long,
    val kind: String,
    val message: String,
    @SerializedName("order") val orderId: Long?,
    @SerializedName("product") val productId: Long?,
    @SerializedName("created_at") val created: String,
    @SerializedName("read_at") val readAt: String?,
)

internal data class AssistantInputDto(val question: String, val focus: AssistantFocusDto)

internal data class AssistantFocusDto(
    val scope: String,
    @SerializedName("order_ids") val orderIds: List<Long>,
    @SerializedName("product_ids") val productIds: List<Long>,
)

internal data class AssistantStatusDto(val configured: Boolean, val detail: String?)
internal data class AssistantDto(val answer: String?, val model: String?)

internal data class PushDeviceDto(val token: String, val enabled: Boolean)
