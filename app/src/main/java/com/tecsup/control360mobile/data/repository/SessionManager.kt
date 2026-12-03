package com.tecsup.control360mobile.data.repository

import com.google.gson.Gson
import com.tecsup.control360mobile.data.local.EncryptedCookies
import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.data.local.Preferences
import com.tecsup.control360mobile.data.remote.CookiePersistence
import com.tecsup.control360mobile.data.remote.DjangoClient
import com.tecsup.control360mobile.data.remote.DjangoCookieJar
import com.tecsup.control360mobile.data.remote.NetworkError
import com.tecsup.control360mobile.data.remote.assistantPath
import com.tecsup.control360mobile.data.remote.serverUrl
import com.tecsup.control360mobile.domain.Account
import com.tecsup.control360mobile.domain.OperationError
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.domain.Session
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import javax.net.ssl.SSLHandshakeException

internal sealed interface Access {
    data object Checking : Access
    data class SignedOut(val message: String? = null, val retry: Boolean = false) : Access
    data class Active(val session: Session) : Access
    data class FirebaseActive(val profile: FirebaseProfile) : Access {
        val session: Session = profile.session()
    }
}

internal class SessionManager(
    private val preferences: Preferences,
    private val cache: OperationsCache,
    private val cookies: EncryptedCookies,
    private val gson: Gson,
    private val firebase: () -> FirebaseAccounts? = { null },
) {
    private val auth = Mutex()
    private val storage = Mutex()
    private val _access = MutableStateFlow<Access>(Access.Checking)
    val access = _access.asStateFlow()

    @Volatile private var client: DjangoClient? = null

    val current: Session? get() = when (val state = access.value) {
        is Access.Active -> state.session
        is Access.FirebaseActive -> state.session
        else -> null
    }

    suspend fun restore(retry: Boolean = false): Session? = auth.withLock {
        current?.let { return@withLock it }
        if (access.value !is Access.Checking && !(retry && (access.value as? Access.SignedOut)?.retry == true)) {
            return@withLock null
        }
        _access.value = Access.Checking
        val accounts = firebase()
        val firebaseUid = accounts?.uid

        try {
            if (accounts != null && firebaseUid != null) {
                val active = Access.FirebaseActive(accounts.verify(firebaseUid))
                _access.value = active
                return@withLock active.session
            }
            if (accounts != null) {
                _access.value = Access.SignedOut()
                return@withLock null
            }
            val settings = preferences.settings.first()
            if (settings.server.isBlank()) {
                _access.value = Access.SignedOut()
                return@withLock null
            }
            val remote = clientFor(settings.server)
            if (!remote.hasSession()) {
                clearPrivateData()
                _access.value = Access.SignedOut()
                return@withLock null
            }
            val account = withTimeoutOrNull(12_000L) { remote.me() } ?: throw OperationError(
                "El servidor tardó en responder. Puedes recuperar la sesión o iniciar sesión de nuevo.", 408,
            )
            Session(account, settings.server).also { _access.value = Access.Active(it) }
        } catch (error: OperationError) {
            val status = error.status ?: 0
            val transient = error is NetworkError || status == 408 || status == 429 || status >= 500
            if (!transient) {
                if (firebaseUid != null) accounts.signOut() else clearPrivateData()
            }
            _access.value = Access.SignedOut(error.message, retry = transient)
            null
        } finally {
            if (_access.value == Access.Checking) {
                _access.value = Access.SignedOut("No se pudo recuperar la sesión. Vuelve a intentarlo.", retry = true)
            }
        }
    }

    suspend fun login(username: String, password: String) = auth.withLock {
        requireSignedOut()
        if (username.isBlank() || password.isEmpty()) {
            throw OperationError("Ingresa tu usuario y contraseña.")
        }
        val server = preferences.settings.first().server
        if (server.isBlank()) throw OperationError("Configura primero la dirección del servidor.")
        firebase()?.signOut()
        clearPrivateData()
        val remote = clientFor(server)
        val account = try {
            remote.login(username.trim(), password)
        } catch (error: OperationError) {
            val message = when {
                error.cause is SSLHandshakeException -> "El certificado HTTPS del servidor no es de confianza. Verifica la dirección y el certificado."
                error is NetworkError -> "No pudimos contactar con tu servidor. Comprueba que Django esté iniciado y revisa la dirección configurada."
                error.status == 404 -> "No encontramos el inicio de sesión de Control360. Escribe la dirección base de Django."
                else -> throw error
            }
            throw OperationError(message, error.status, error)
        }
        _access.value = Access.Active(Session(account, server))
    }

    suspend fun loginFirebase(email: String, password: String) = auth.withLock {
        requireSignedOut()
        val accounts = firebase() ?: throw OperationError("Configura Firebase en Android para continuar.")
        clearPrivateData()
        try {
            _access.value = Access.FirebaseActive(accounts.login(email, password))
        } finally {
            if (_access.value !is Access.FirebaseActive) accounts.signOut()
        }
    }

    suspend fun watchFirebase(profile: FirebaseProfile) {
        val accounts = firebase() ?: return
        accounts.revocations(profile).first()
        auth.withLock {
            if ((_access.value as? Access.FirebaseActive)?.profile == profile) {
                accounts.signOut()
                _access.value = Access.SignedOut("El acceso de tu cuenta cambió. Vuelve a iniciar sesión.")
                attempt { clearPrivateData() }
            }
        }
    }

    suspend fun demo(role: Role) = auth.withLock {
        requireSignedOut()
        firebase()?.signOut()
        clearPrivateData()
        _access.value = Access.Active(Session(DemoStore.account(role)))
    }

    suspend fun configure(server: String, aiPath: String) = auth.withLock {
        requireSignedOut()
        val url = serverUrl(server)
        val path = assistantPath(aiPath)
        val probe = DjangoClient(url, DjangoCookieJar(url, ConnectionProbeCookies), gson)
        val token = withTimeoutOrNull(12_000L) {
            try {
                probe.read { csrf().csrfToken }
            } catch (error: OperationError) {
                val message = when {
                    error.cause is SSLHandshakeException ->
                        "El certificado HTTPS no es de confianza. Verifica la dirección y el certificado del servidor."
                    error.status == 404 -> "Esa dirección no expone la API de Control360. Usa la dirección base del servidor."
                    else -> "No se pudo verificar Control360 en esa dirección. ${error.message.orEmpty()}"
                }
                throw OperationError(message, error.status, error)
            }
        }
        if (token.isNullOrBlank()) throw OperationError("El servidor no respondió con una conexión válida de Control360.")
        if (url.toString() != preferences.settings.first().server) clearPrivateData()
        preferences.server(url.toString(), path)
        _access.value = Access.SignedOut()
    }

    suspend fun configureAssistant(aiPath: String) {
        preferences.assistant(assistantPath(aiPath))
    }

    suspend fun signOut() = auth.withLock {
        if (_access.value is Access.FirebaseActive) {
            firebase()?.signOut()
            _access.value = Access.SignedOut()
            clearPrivateData()
            return@withLock
        }
        val remote = client
        _access.value = Access.Checking
        val confirmed = withTimeoutOrNull(5_000) {
            attempt { remote?.logout() }.isSuccess
        } ?: false
        clearPrivateData()
        _access.value = Access.SignedOut(
            if (confirmed) null else "Sesión cerrada en el dispositivo. El servidor no confirmó el cierre.",
        )
    }

    suspend fun expire(session: Session) = auth.withLock {
        if (current !== session) return@withLock
        _access.value = Access.Checking
        if (session.isFirebase) firebase()?.signOut()
        try {
            clearPrivateData()
        } finally {
            _access.value = Access.SignedOut("Tu sesión ha finalizado. Vuelve a iniciar sesión.")
        }
    }

    fun check(session: Session) {
        if (current !== session) throw OperationError("La sesión cambió. Vuelve a iniciar sesión.", 401)
    }

    fun client(session: Session): DjangoClient {
        check(session)
        check(!session.isFirebase)
        return checkNotNull(client)
    }

    suspend fun <T> privateData(session: Session, block: suspend () -> T): T = storage.withLock {
        check(session)
        block()
    }

    private fun requireSignedOut() {
        if (current != null || access.value is Access.FirebaseActive) {
            throw OperationError("Cierra la sesión antes de cambiar de cuenta.")
        }
    }

    private suspend fun clientFor(server: String): DjangoClient = withContext(Dispatchers.IO) {
        val url = serverUrl(server)
        DjangoClient(url, DjangoCookieJar(url, cookies), gson).also { client = it }
    }

    private suspend fun clearPrivateData() = storage.withLock {
        withContext(Dispatchers.IO) {
            client?.clear()
            cookies.save("", emptyList())
        }
        client = null
        cache.clear()
        preferences.clearAccount()
    }
}

internal suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Result.failure(error)
}

private object ConnectionProbeCookies : CookiePersistence {
    override fun load(origin: String): List<String> = emptyList()
    override fun save(origin: String, cookies: List<String>) = Unit
}
