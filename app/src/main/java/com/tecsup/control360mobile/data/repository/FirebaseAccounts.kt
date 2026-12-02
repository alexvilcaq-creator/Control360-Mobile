package com.tecsup.control360mobile.data.repository

import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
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
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.Role
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

internal data class FirebaseProfile(
    val uid: String,
    val name: String,
    val email: String,
    val role: Role,
    val active: Boolean,
)

internal class FirebaseAccounts(app: FirebaseApp) {
    private val auth = FirebaseAuth.getInstance(app)
    private val profiles by lazy {
        FirebaseFirestore.getInstance(app).apply {
            firestoreSettings = FirebaseFirestoreSettings.Builder(firestoreSettings)
                .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                .build()
        }.collection("personal")
    }

    val uid: String? get() = auth.currentUser?.uid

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

    fun revocations(profile: FirebaseProfile): Flow<Unit> = callbackFlow {
        val listener = profiles.document(profile.uid).addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            val denied = error?.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                error?.code == FirebaseFirestoreException.Code.UNAUTHENTICATED
            val changed = snapshot != null && !snapshot.metadata.isFromCache &&
                (!snapshot.exists() || snapshot.get("active") != true || snapshot.get("role") != profile.role.code)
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
