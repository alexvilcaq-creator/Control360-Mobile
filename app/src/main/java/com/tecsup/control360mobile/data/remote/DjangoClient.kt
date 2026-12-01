package com.tecsup.control360mobile.data.remote

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import com.tecsup.control360mobile.domain.Account
import com.tecsup.control360mobile.domain.OperationError
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

internal interface CookiePersistence {
    fun load(origin: String): List<String>
    fun save(origin: String, cookies: List<String>)
}

internal class DjangoCookieJar(
    private val base: HttpUrl,
    private val persistence: CookiePersistence,
) : CookieJar {
    private val cookies = persistence.load(base.toString())
        .mapNotNull { Cookie.parse(base, it) }
        .filter { it.name in keptNames && it.secure }
        .toMutableList()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!base.sameOrigin(url)) return
        val before = this.cookies.toList()
        for (cookie in cookies.filter { it.name in keptNames && (it.secure || !base.isHttps) }) {
            this.cookies.removeAll { it.name == cookie.name }
            if (cookie.expiresAt > System.currentTimeMillis() && cookie.value.isNotEmpty()) this.cookies += cookie
        }
        if (before != this.cookies) save()
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        if (base.sameOrigin(url)) cookies.filter { it.expiresAt > System.currentTimeMillis() && it.matches(url) }
        else emptyList()

    @Synchronized
    fun hasSession(): Boolean = loadForRequest(checkNotNull(base.resolve("api/v1/auth/me/")))
        .any { it.name == "sessionid" }

    @Synchronized
    fun clear() {
        cookies.clear()
        save()
    }

    private fun save() {
        persistence.save(base.toString(), cookies.filter { it.persistent && it.secure }.map(Cookie::toString))
    }

    private companion object {
        val keptNames = setOf("sessionid", "csrftoken")
    }
}

internal class NetworkError(cause: IOException) :
    OperationError("No se pudo conectar con el servidor. Comprueba la red y vuelve a intentar.", cause = cause)

internal class DjangoClient(
    private val base: HttpUrl,
    private val cookieJar: DjangoCookieJar,
    private val gson: Gson,
    builder: OkHttpClient.Builder = OkHttpClient.Builder(),
) {
    private val writes = Mutex()
    @Volatile private var csrfToken: String? = null

    private val origin = base.newBuilder().encodedPath("/").build().toString().removeSuffix("/")

    private val api = Retrofit.Builder()
        .baseUrl(base)
        .client(
            builder.cookieJar(cookieJar)
                .followRedirects(false)
                .followSslRedirects(false)
                .retryOnConnectionFailure(false)
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .callTimeout(50, TimeUnit.SECONDS)
                .addInterceptor { chain ->
                    val request = chain.request()
                    if (!base.sameOrigin(request.url)) throw IOException("Origen no autorizado")
                    val prepared = request.newBuilder().header("Accept", "application/json")
                    if (request.method !in listOf("GET", "HEAD", "OPTIONS")) {
                        prepared.header("Origin", origin)
                        csrfToken?.let { prepared.header("X-CSRFToken", it) }
                    }
                    chain.proceed(prepared.build())
                }
                .build(),
        )
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
        .create(DjangoApi::class.java)

    fun hasSession(): Boolean = cookieJar.hasSession()

    suspend fun login(username: String, password: String): Account = writes.withLock {
        clear()
        try {
            refreshCsrf()
            val response = read { login(CredentialsDto(username, password)) }
            val account = response.user.toModel()
            csrfToken = response.csrfToken
            if (!hasSession()) throw OperationError("El servidor no entregó una cookie de sesión válida.")
            account
        } catch (error: Exception) {
            clear()
            throw error
        }
    }

    suspend fun me(): Account = read { me().toModel() }

    suspend fun logout() = writes.withLock {
        try {
            if (hasSession()) {
                if (csrfToken.isNullOrBlank()) refreshCsrf()
                read { logout() }
            }
        } finally {
            clear()
        }
    }

    fun clear() {
        csrfToken = null
        cookieJar.clear()
    }

    suspend fun <T> write(block: suspend DjangoApi.() -> T): T = writes.withLock {
        if (!hasSession()) throw OperationError("Tu sesión ha finalizado.", 401)
        if (csrfToken.isNullOrBlank()) refreshCsrf()
        read(block)
    }

    suspend fun <T> read(block: suspend DjangoApi.() -> T): T = try {
        api.block()
    } catch (error: CancellationException) {
        throw error
    } catch (error: HttpException) {
        throw OperationError(messageFor(error), error.code(), error)
    } catch (error: MalformedJsonException) {
        throw invalidResponse(error)
    } catch (error: JsonParseException) {
        throw invalidResponse(error)
    } catch (error: NullPointerException) {
        throw invalidResponse(error)
    } catch (error: IOException) {
        throw NetworkError(error)
    }

    private suspend fun refreshCsrf() {
        csrfToken = read { csrf().csrfToken }.takeIf(String::isNotBlank)
            ?: throw OperationError("El servidor no entregó un token CSRF válido.")
    }

    private fun invalidResponse(cause: Throwable) =
        OperationError("La respuesta del servidor no coincide con el formato esperado.", cause = cause)

    private fun messageFor(error: HttpException): String {
        val code = error.code()
        val body = error.response()?.errorBody()
        val detail = body?.use {
            if (code !in 400..499) return@use null
            runCatching {
                val text = it.charStream().readTextBounded()
                val json = gson.fromJson(text, JsonObject::class.java)
                json.get("detail")?.takeIf { value -> value.isJsonPrimitive }?.asString
                    ?: json.entrySet().firstNotNullOfOrNull { (_, value) ->
                        if (value.isJsonArray && value.asJsonArray.size() > 0) {
                            value.asJsonArray[0].takeIf { item -> item.isJsonPrimitive }?.asString
                        } else null
                    }
            }.getOrNull()?.trim()?.take(260)
        }
        return detail?.takeIf(String::isNotEmpty) ?: when (code) {
            401 -> "Tu sesión ha finalizado. Inicia sesión nuevamente."
            403 -> "Tu cuenta no tiene permiso para esta operación."
            404 -> "El registro solicitado ya no está disponible."
            409 -> "Los datos cambiaron. Actualiza la pantalla e intenta de nuevo."
            429 -> "Hay demasiadas solicitudes. Espera unos minutos para volver a intentar."
            in 500..599 -> "El servidor no pudo completar la solicitud (HTTP $code)."
            else -> "La solicitud no se pudo completar (HTTP $code)."
        }
    }

    private fun java.io.Reader.readTextBounded(): String {
        val buffer = CharArray(4096)
        val size = read(buffer, 0, buffer.size)
        return if (size > 0) String(buffer, 0, size) else ""
    }
}
