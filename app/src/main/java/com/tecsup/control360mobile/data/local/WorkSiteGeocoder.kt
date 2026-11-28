package com.tecsup.control360mobile.data.local

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import com.tecsup.control360mobile.domain.AddressMatch
import com.tecsup.control360mobile.domain.GeoPoint
import com.tecsup.control360mobile.domain.OperationError
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

internal class WorkSiteGeocoder(private val context: Context) {
    suspend fun find(address: String): List<AddressMatch> {
        val query = address.trim()
        if (query.isEmpty()) throw OperationError("Escribe la dirección que quieres buscar.")
        if (!Geocoder.isPresent()) {
            throw OperationError("Este dispositivo no puede buscar coordenadas. Puedes ingresarlas manualmente.")
        }
        val geocoder = Geocoder(context)
        val matches = try {
            withTimeoutOrNull(8_000) { geocoder.lookup(query) }
                ?: throw OperationError("La búsqueda tardó demasiado. Intenta de nuevo o escribe las coordenadas.")
        } catch (error: IOException) {
            throw OperationError("La búsqueda de direcciones no está disponible en este momento.", cause = error)
        }
        return matches.mapNotNull { result ->
            if (result.hasLatitude() && result.hasLongitude() &&
                result.latitude in -90.0..90.0 && result.longitude in -180.0..180.0
            ) {
                AddressMatch(
                    result.getAddressLine(0)?.takeIf(String::isNotBlank) ?: query,
                    GeoPoint(result.latitude, result.longitude),
                )
            } else null
        }.distinctBy { it.point }
    }

    @Suppress("DEPRECATION")
    private suspend fun Geocoder.lookup(address: String): List<Address> =
        if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine { result ->
                getFromLocationName(address, 3, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        if (result.isActive) result.resume(addresses)
                    }

                    override fun onError(errorMessage: String?) {
                        if (result.isActive) result.resumeWithException(IOException("Geocoder unavailable"))
                    }
                })
            }
        } else {
            runInterruptible(Dispatchers.IO) { getFromLocationName(address, 3).orEmpty() }
        }
}
