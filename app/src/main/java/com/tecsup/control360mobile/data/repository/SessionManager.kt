package com.tecsup.control360mobile.data.repository

import com.google.gson.Gson
import com.tecsup.control360mobile.data.local.EncryptedCookies
import com.tecsup.control360mobile.data.local.OperationsCache
import com.tecsup.control360mobile.data.local.Preferences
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

internal sealed interface Access {
    data object Checking : Access
    data class SignedOut(val message: String? = null, val retry: Boolean = false) : Access
    data class Active(val session: Session) : Access
}

internal class SessionManager(
    private val preferences: Preferences,
    private val cache: OperationsCache,
    private val cookies: EncryptedCookies,
    private val gson: Gson,
) {
    private val auth = Mutex()
    private val storage = Mutex()
    private val _access = MutableStateFlow<Access>(Access.Checking)
    val access = _access.asStateFlow()

    @Volatile private var client: DjangoClient? = null

    val current: Session? get() = (access.value as? Access.Active)?.session

    suspend fun restore(retry: Boolean = false): Session? = auth.withLock {
        current?.let { return@withLock it }
        if (access.value !is Access.Checking && !(retry && (access.value as? Access.SignedOut)?.retry == true)) {
            return@withLock null
        }
        _access.value = Access.Checking
        val settings = preferences.settings.first()
        if (settings.server.isBlank()) {
            _access.value = Access.SignedOut()
            return@withLock null
        }

        try {
            val remote = clientFor(settings.server)
            if (!remote.hasSession()) {
                clearPrivateData()
                _access.value = Access.SignedOut()
                return@withLock null
            }
            Session(remote.me(), settings.server).also { _access.value = Access.Active(it) }
        } catch (error: OperationError) {
            val transient = error is NetworkError || (error.status ?: 0) >= 500 || error.status == 429
            if (!transient) clearPrivateData()
            _access.value = Access.SignedOut(error.message, retry = transient)
            null
        }
    }

    suspend fun login(username: String, password: String) = auth.withLock {
        requireSignedOut()
        if (username.isBlank() || password.isEmpty()) {
            throw OperationError("Ingresa tu usuario y contraseña.")
        }
        val server = preferences.settings.first().server
        if (server.isBlank()) throw OperationError("Configura primero la dirección del servidor.")
        clearPrivateData()
        val remote = clientFor(server)
        val account = remote.login(username.trim(), password)
        _access.value = Access.Active(Session(account, server))
    }

    suspend fun demo(role: Role) = auth.withLock {
        requireSignedOut()
        clearPrivateData()
        val account = Account(-1L - role.ordinal, "demo_${role.code}", "Alex Demo", role)
        _access.value = Access.Active(Session(account))
    }

    suspend fun configure(server: String, aiPath: String) = auth.withLock {
        requireSignedOut()
        val url = serverUrl(server).toString()
        val path = assistantPath(aiPath)
        if (url != preferences.settings.first().server) clearPrivateData()
        preferences.server(url, path)
        _access.value = Access.SignedOut()
    }

    suspend fun configureAssistant(aiPath: String) {
        preferences.assistant(assistantPath(aiPath))
    }

    suspend fun signOut() = auth.withLock {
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
        clearPrivateData()
        _access.value = Access.SignedOut("Tu sesión ha finalizado. Vuelve a iniciar sesión.")
    }

    fun check(session: Session) {
        if (current !== session) throw OperationError("La sesión cambió. Vuelve a iniciar sesión.", 401)
    }

    fun client(session: Session): DjangoClient {
        check(session)
        return checkNotNull(client)
    }

    suspend fun <T> privateData(session: Session, block: suspend () -> T): T = storage.withLock {
        check(session)
        block()
    }

    private fun requireSignedOut() {
        if (current != null) throw OperationError("Cierra la sesión antes de cambiar de cuenta.")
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
