package com.tecsup.control360mobile.data.repository

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.Page
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.domain.Session
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import kotlin.random.Random

internal class FirebaseStore(
    val db: FirebaseFirestore,
    val session: Session,
    private val sessions: SessionManager,
) {
    val uid = checkNotNull(session.firebaseUid)
    val role get() = session.account.role
    val name get() = session.account.name

    fun collection(path: String) = db.collection(path)
    fun doc(path: String, id: Long) = collection(path).document(id.toString())

    suspend fun <T> access(block: suspend () -> T): T {
        sessions.check(session)
        try {
            return block().also { sessions.check(session) }
        } catch (error: FirebaseFirestoreException) {
            val (message, status) = when (error.code) {
                FirebaseFirestoreException.Code.PERMISSION_DENIED, FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    "Tu cuenta no tiene permiso para esta operación en Firestore." to 403
                FirebaseFirestoreException.Code.ABORTED ->
                    "Los datos cambiaron mientras guardabas. Vuelve a intentarlo." to 409
                FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
                    "Firestore necesita una configuración adicional para esta consulta." to 503
                else -> "Firestore no pudo completar la operación. Comprueba tu conexión." to 503
            }
            val operation = error.cause as? OperationError
            throw operation ?: OperationError(message, status, error)
        }
    }

    suspend fun rows(query: Query): List<DocumentSnapshot> = access {
        withTimeoutOrNull(15_000L) { query.get(Source.SERVER).await().documents }
            ?: throw OperationError("Firestore tardó en responder. Vuelve a intentarlo.", 408)
    }

    suspend fun row(path: String, id: Long): DocumentSnapshot = row(doc(path, id))

    suspend fun row(reference: DocumentReference): DocumentSnapshot = access {
        withTimeoutOrNull(15_000L) { reference.get(Source.SERVER).await() }
            ?: throw OperationError("Firestore tardó en responder. Vuelve a intentarlo.", 408)
    }

    suspend fun <T> transaction(block: (Transaction) -> T): T = access {
        db.runTransaction { transaction -> block(transaction) }.await()
    }

    fun requireAdmin() {
        if (role != Role.ADMIN) throw OperationError("Solo administración puede realizar esta operación.", 403)
    }
}

internal fun newDocumentId(): Long = Random.nextLong(100_000_000L, 999_999_999_999L)

internal fun DocumentSnapshot.required(): DocumentSnapshot =
    takeIf { exists() } ?: throw OperationError("El registro ya no está disponible.", 404)

internal fun DocumentSnapshot.number(field: String): Long =
    getLong(field) ?: throw OperationError("El registro tiene datos incompletos en Firestore.", 422)

internal fun DocumentSnapshot.text(field: String): String = getString(field).orEmpty()
internal fun DocumentSnapshot.time(field: String): String = getTimestamp(field)?.toDate()?.toInstant()?.toString().orEmpty()
internal fun DocumentSnapshot.flag(field: String): Boolean = getBoolean(field) == true

internal fun Long.asPrice(): String = BigDecimal.valueOf(this, 2).toPlainString()
internal fun nowOnServer(): FieldValue = FieldValue.serverTimestamp()

internal fun <T> List<T>.asPage(page: Int): Page<T> {
    val from = ((page.coerceAtLeast(1) - 1L) * 24L).coerceAtMost(size.toLong()).toInt()
    val until = (from.toLong() + 24L).coerceAtMost(size.toLong()).toInt()
    return Page(subList(from, until), size, until < size)
}
