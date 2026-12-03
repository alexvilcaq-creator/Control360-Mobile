package com.tecsup.control360mobile.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.tecsup.control360mobile.domain.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.UUID

internal data class FirebaseCatalogSettings(
    val categories: List<Category>,
    val locations: List<WarehouseLocation>,
)

internal data class FirebaseStockMovement(
    val id: String,
    val delta: Int,
    val balance: Int,
    val reason: String,
    val created: String,
)

internal class FirebaseCatalog(private val store: FirebaseStore) {
    private val products get() = store.collection("productos")

    suspend fun categories(): List<Category> = store.rows(store.collection("categorias")).map {
        Category(it.number("id"), it.text("name"))
    }.sortedBy { it.name.lowercase() }

    suspend fun locations(): List<WarehouseLocation> = store.rows(store.collection("ubicaciones")).map {
        WarehouseLocation(it.number("id"), it.text("zone"), it.text("aisle"), it.text("shelf"))
    }.sortedWith(compareBy(WarehouseLocation::zone, WarehouseLocation::aisle, WarehouseLocation::shelf))

    suspend fun list(): List<Product> = coroutineScope {
        val settings = async { settings() }
        val query = if (store.role == Role.ADMIN) products else products.whereEqualTo("active", true)
        val records = store.rows(query)
        val data = settings.await()
        val categories = data.categories.associateBy(Category::id)
        val locations = data.locations.associateBy(WarehouseLocation::id)
        records.map { it.product(categories, locations) }.sortedBy { it.name.lowercase() }
    }

    suspend fun settings(): FirebaseCatalogSettings = coroutineScope {
        val categories = async { categories() }
        val locations = locations()
        FirebaseCatalogSettings(categories.await(), locations)
    }

    suspend fun product(id: Long): Product = coroutineScope {
        val snapshot = store.row("productos", id).required()
        val categoryId = snapshot.number("categoryId")
        val category = async { store.row("categorias", categoryId).required() }
        val location = snapshot.getLong("locationId")?.let { store.row("ubicaciones", it).required() }
        snapshot.product(
            mapOf(categoryId to Category(categoryId, category.await().text("name"))),
            location?.let { mapOf(it.number("id") to WarehouseLocation(it.number("id"), it.text("zone"), it.text("aisle"), it.text("shelf"))) }.orEmpty(),
        )
    }

    suspend fun saveProduct(id: Long?, input: ProductInput): Product {
        store.requireAdmin()
        val price = runCatching { input.price.cashAmount()?.movePointRight(2)?.longValueExact() }.getOrNull()
            ?: throw OperationError("Escribe un precio válido con hasta dos decimales.", 422)
        val productId = id ?: newDocumentId()
        val reference = store.doc("productos", productId)
        val fields = mapOf(
            "name" to input.name.trim(), "description" to input.description.trim(), "sku" to input.sku.trim(),
            "barcode" to input.barcode.trim().ifEmpty { null }, "categoryId" to input.categoryId,
            "locationId" to input.locationId, "priceCents" to price, "minimum" to input.minimum,
            "active" to input.active, "updatedAt" to nowOnServer(),
        )
        val saved = store.transaction { transaction ->
            val current = transaction.get(reference)
            val category = transaction.get(store.doc("categorias", input.categoryId)).required()
            val location = input.locationId?.let {
                transaction.get(store.doc("ubicaciones", it)).required().warehouseLocation()
            }
            if (id == null) {
                if (current.exists()) throw OperationError("Vuelve a guardar el producto.", 409)
                transaction.set(reference, fields + mapOf("id" to productId, "stock" to 0, "photoUrl" to null, "movementId" to null))
            } else {
                current.required()
                transaction.update(reference, fields)
            }
            Product(
                productId, input.sku.trim(), input.barcode.trim().ifEmpty { null }, input.name.trim(), input.description.trim(),
                category.text("name"), input.categoryId, location?.label, current.getLong("stock")?.toInt() ?: 0,
                input.minimum, price.asPrice(), input.active, current.time("updatedAt"), current.getString("photoUrl"), input.locationId,
            )
        }
        val updated = attempt { store.row(reference).time("updatedAt") }.getOrNull()
        return saved.copy(updated = updated ?: saved.updated)
    }

    suspend fun adjustStock(id: Long, delta: Int, reason: String): StockAdjustment {
        store.requireAdmin()
        if (delta == 0 || reason.isBlank()) throw OperationError("Indica las unidades y el motivo del ajuste.", 422)
        val product = store.doc("productos", id)
        val movement = store.collection("movimientosStock").document(UUID.randomUUID().toString())
        val balance = store.transaction { transaction ->
            val current = transaction.get(product).required()
            val previous = current.number("stock")
            val balance = previous + delta.toLong()
            val held = current.getLong("heldStock") ?: 0
            if (balance < 0 || balance + held > Int.MAX_VALUE) {
                throw OperationError("Revisa el saldo disponible y las unidades reservadas antes de ajustar el stock.", 422)
            }
            transaction.update(product, mapOf("stock" to balance, "movementId" to movement.id, "updatedAt" to nowOnServer()))
            transaction.set(movement, mapOf(
                "productId" to id, "previous" to previous, "delta" to delta, "balance" to balance,
                "reason" to reason.trim(), "actorUid" to store.uid, "createdAt" to nowOnServer(),
            ))
            balance.toInt()
        }
        val created = attempt { store.row(movement).time("createdAt") }.getOrNull()
        return StockAdjustment(balance, created.orEmpty())
    }

    suspend fun movements(id: Long): List<FirebaseStockMovement> {
        store.requireAdmin()
        return store.rows(store.collection("movimientosStock").whereEqualTo("productId", id))
            .sortedByDescending { it.getTimestamp("createdAt") }
            .map { FirebaseStockMovement(it.id, it.number("delta").toInt(), it.number("balance").toInt(), it.text("reason"), it.time("createdAt")) }
    }

    suspend fun addCategory(name: String): Category {
        store.requireAdmin()
        val label = name.trim()
        return Category(create("categorias", mapOf("name" to label)), label)
    }

    suspend fun addLocation(zone: String, aisle: String, shelf: String): WarehouseLocation {
        store.requireAdmin()
        val id = create("ubicaciones", mapOf("zone" to zone.trim(), "aisle" to aisle.trim(), "shelf" to shelf.trim()))
        return WarehouseLocation(id, zone.trim(), aisle.trim(), shelf.trim())
    }

    private suspend fun create(collection: String, fields: Map<String, String>): Long {
        val id = newDocumentId()
        val doc = store.doc(collection, id)
        store.transaction {
            if (it.get(doc).exists()) throw OperationError("El registro ya existe. Vuelve a intentarlo.", 409)
            it.set(doc, fields + ("id" to id))
        }
        return id
    }

    private fun DocumentSnapshot.product(categories: Map<Long, Category>, locations: Map<Long, WarehouseLocation>): Product {
        val categoryId = number("categoryId")
        val locationId = getLong("locationId")
        return Product(
            number("id"), text("sku"), getString("barcode"), text("name"), text("description"),
            categories[categoryId]?.name.orEmpty(), categoryId, locations[locationId]?.label,
            number("stock").toInt(), number("minimum").toInt(), number("priceCents").asPrice(),
            flag("active"), time("updatedAt"), getString("photoUrl"), locationId,
            getLong("heldStock")?.toInt() ?: 0,
        )
    }
}

internal fun DocumentSnapshot.warehouseLocation() = WarehouseLocation(number("id"), text("zone"), text("aisle"), text("shelf"))
