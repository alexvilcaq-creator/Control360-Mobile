package com.tecsup.control360mobile.data.remote

import com.tecsup.control360mobile.domain.OperationError
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal fun serverUrl(input: String): HttpUrl {
    val value = input.trim().toHttpUrlOrNull()
    if (value == null || !value.isHttps || value.username.isNotEmpty() ||
        value.password.isNotEmpty() || value.query != null || value.fragment != null
    ) {
        throw OperationError("Ingresa una dirección HTTPS del servidor, sin credenciales ni parámetros.")
    }
    return if (value.encodedPath.endsWith("/")) value else value.newBuilder().addPathSegment("").build()
}

internal const val DEFAULT_ASSISTANT_PATH = "api/v1/mobile/assistant/"

internal fun assistantPath(input: String): String {
    val path = input.trim().trimStart('/')
    if (path.isEmpty()) return ""
    if (path.length > 200 || !path.endsWith("/") ||
        !path.dropLast(1).split('/').all { it.matches(Regex("[A-Za-z0-9_-]+")) }
    ) {
        throw OperationError("Ingresa una ruta relativa al servidor que termine en /.")
    }
    return path
}

internal fun HttpUrl.sameOrigin(other: HttpUrl): Boolean =
    scheme == other.scheme && host == other.host && port == other.port
