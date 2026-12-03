package com.tecsup.control360mobile.data.repository

import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.tecsup.control360mobile.domain.Account
import com.tecsup.control360mobile.BuildConfig
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.domain.Session
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.security.MessageDigest

internal data class FirebaseProfile(
    val uid: String,
    val name: String,
    val email: String,
    val role: Role,
    val active: Boolean,
) {
    fun session() = Session(Account(firebaseAccountId(uid), email, name, role), firebaseUid = uid)
}

internal fun firebaseAccountId(uid: String): Long = ByteBuffer.wrap(
    MessageDigest.getInstance("SHA-256").digest(uid.toByteArray(Charsets.UTF_8)),
).long.and(Long.MAX_VALUE).coerceAtLeast(1L)

internal class FirebaseAccounts(app: FirebaseApp) {
    init {
        if (BuildConfig.VENDIA_AI_MODEL.isNotEmpty()) {
            installVendiaAppCheck(app)
        }
    }

    private val auth = FirebaseAuth.getInstance(app)
    val database by lazy {
        FirebaseFirestore.getInstance(app).apply {
            firestoreSettings = FirebaseFirestoreSettings.Builder(firestoreSettings)
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
        }
    }
    private val profiles get() = database.collection("personal")

    val uid: String? get() = auth.currentUser?.uid

    suspend fun sendPasswordReset(email: String) {
        val address = email.trim()
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(address).matches()) {
            throw OperationError("Escribe un correo electrónico válido.", 422)
        }
        try {
            withTimeoutOrNull(15_000L) {
                auth.sendPasswordResetEmail(address).await()
                true
            } ?: throw OperationError("Firebase tardó en responder. Vuelve a intentarlo.", 408)
        } catch (_: FirebaseAuthInvalidUserException) {
            return
        } catch (_: FirebaseNetworkException) {
            throw OperationError("Comprueba tu conexión e inténtalo de nuevo.", 503)
        } catch (_: FirebaseTooManyRequestsException) {
            throw OperationError("Hubo muchos intentos. Vuelve a intentarlo más tarde.", 429)
        } catch (_: FirebaseException) {
            throw OperationError("Firebase no pudo tramitar la recuperación. Vuelve a intentarlo.", 503)
        }
    }

    suspend fun login(email: String, password: String): FirebaseProfile {
        if (email.isBlank() || password.isEmpty()) throw OperationError("Ingresa tu correo y contraseña.")
        val user = try {
            auth.signInWithEmailAndPassword(email.trim(), password).await().user
        } catch (_: FirebaseAuthInvalidCredentialsException) {
            throw OperationError("Revisa tu correo y contraseña.", 401)
        } catch (_: FirebaseAuthInvalidUserException) {
            throw OperationError("Revisa tu correo y contraseña.", 401)
        } catch (_: FirebaseNetworkException) {
            throw OperationError("Comprueba tu conexión para iniciar sesión.", 503)
        } catch (_: FirebaseException) {
            throw OperationError("Firebase no pudo iniciar sesión. Vuelve a intentarlo.")
        }
        return verify(user?.uid ?: throw inactive())
    }

    suspend fun verify(uid: String): FirebaseProfile = query {
        val snapshot = withTimeoutOrNull(12_000L) { profiles.document(uid).get(Source.SERVER).await() }
            ?: throw OperationError("Firebase tardó en verificar tu cuenta. Vuelve a intentarlo.", 408)
        snapshot.profile().also {
            if (!it.active || this.uid != uid) throw inactive()
        }
    }

    suspend fun directory(admin: FirebaseProfile): List<FirebaseProfile> = query {
        if (uid != admin.uid || admin.role != Role.ADMIN) throw inactive()
        val accounts = profiles.whereIn("role", listOf(Role.SELLER.code, Role.WAREHOUSE.code))
            .get(Source.SERVER).await().documents.map { it.profile() }
        if (uid != admin.uid) throw inactive()
        accounts.sortedBy(FirebaseProfile::name)
    }

    suspend fun setStaffActive(admin: FirebaseProfile, target: String, active: Boolean) =
        updateStaff(admin, target, mapOf("active" to active))

    suspend fun editStaff(admin: FirebaseProfile, target: String, name: String, role: Role) {
        if (role == Role.ADMIN || name.isBlank()) throw OperationError("Elige Ventas o Almacén y escribe un nombre.", 422)
        updateStaff(admin, target, mapOf("name" to name.trim(), "role" to role.code))
    }

    private suspend fun updateStaff(admin: FirebaseProfile, target: String, changes: Map<String, Any>) = query {
        if (uid != admin.uid || admin.role != Role.ADMIN || uid == target) throw inactive()
        database.runTransaction { transaction ->
            val reference = profiles.document(target)
            val profile = transaction.get(reference).profile()
            if (profile.role == Role.ADMIN) throw inactive()
            transaction.update(reference, changes)
        }.await()
        Unit
    }

    fun revocations(profile: FirebaseProfile): Flow<Unit> = callbackFlow {
        val listener = profiles.document(profile.uid).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            val denied = error?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                error?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
            val changed = snapshot != null && !snapshot.metadata.isFromCache &&
                (!snapshot.exists() || snapshot.get("active") != true || snapshot.get("role") != profile.role.code ||
                    snapshot.getString("name").orEmpty().ifBlank { snapshot.getString("email").orEmpty() } != profile.name)
            if (denied || changed) trySend(Unit)
        }
        awaitClose { listener.remove() }
    }

    fun signOut() = auth.signOut()

    private fun DocumentSnapshot.profile(): FirebaseProfile {
        if (!exists()) throw inactive()
        val email = (get("email") as? String).orEmpty()
        val name = (get("name") as? String).orEmpty().ifBlank { email }
        return FirebaseProfile(id, name, email, Role.fromCode((get("role") as? String).orEmpty()), get("active") == true)
    }

    private suspend fun <T> query(read: suspend () -> T): T = try {
        read()
    } catch (error: FirebaseFirestoreException) {
        when (error.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED, FirebaseFirestoreException.Code.UNAUTHENTICATED -> throw inactive()
            else -> throw OperationError("No se pudieron comprobar los permisos en Firestore. Vuelve a intentarlo.", 503)
        }
    }

    private fun inactive() = OperationError("Tu cuenta necesita un perfil activo autorizado en Vendia.", 403)
}
