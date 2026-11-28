package com.tecsup.control360mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import com.tecsup.control360mobile.BuildConfig
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.GeoPoint
import com.tecsup.control360mobile.domain.WorkSite
import com.tecsup.control360mobile.ui.theme.Amber
import com.tecsup.control360mobile.ui.theme.PanelHigh
import kotlinx.coroutines.delay

@Composable
internal fun WorkSitesMap(
    sites: List<WorkSite>,
    selected: WorkSite,
    onSelect: (String) -> Unit,
) {
    val markers = sites.mapNotNull { site -> site.point?.let { site to it } }
    if (markers.isEmpty()) {
        InfoLine("Guarda coordenadas para ver marcadores. Las direcciones guardadas ya se pueden abrir en Google Maps.", R.drawable.ic_location)
        return
    }
    if (!BuildConfig.MAPS_CONFIGURED) {
        InfoLine("El mapa integrado requiere una clave de Google Maps. Puedes consultar todas las ubicaciones guardadas y abrirlas en Google Maps.", R.drawable.ic_location, Amber)
        return
    }
    val context = LocalContext.current
    val playServicesAvailable = remember(context) {
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    }
    if (!playServicesAvailable) {
        InfoLine("Los servicios de Google Play no están disponibles. Usa «Cómo llegar» para abrir la ubicación.", R.drawable.ic_location, Amber)
        return
    }

    val initial = selected.point ?: markers.first().second
    val camera = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(initial.toLatLng(), 15f)
    }
    var loaded by remember { mutableStateOf(false) }
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(9_000)
        slow = !loaded
    }
    LaunchedEffect(loaded, selected.id, selected.point) {
        val point = selected.point
        if (loaded && point != null) {
            camera.animate(CameraUpdateFactory.newLatLng(point.toLatLng()), durationMs = 650)
        }
    }

    Box(Modifier.fillMaxWidth().height(270.dp).clip(MaterialTheme.shapes.extraLarge).background(PanelHigh)) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = camera,
            mapColorScheme = ComposeMapColorScheme.DARK,
            uiSettings = MapUiSettings(mapToolbarEnabled = false, myLocationButtonEnabled = false, zoomControlsEnabled = true),
            onMapLoaded = { loaded = true },
        ) {
            markers.forEach { (site, point) ->
                key(site.id) {
                    Marker(
                        state = rememberUpdatedMarkerState(point.toLatLng()),
                        title = site.name,
                        snippet = site.address.ifBlank { site.kind.label },
                        zIndex = if (site.id == selected.id) 1f else 0f,
                        onClick = { marker ->
                            onSelect(site.id)
                            marker.showInfoWindow()
                            true
                        },
                    )
                }
            }
        }
        if (!loaded && !slow) {
            CircularProgressIndicator(Modifier.align(Alignment.TopCenter).padding(12.dp).size(22.dp), strokeWidth = 2.dp)
        }
    }
    if (!loaded && slow) {
        InfoLine("El mapa tarda en cargar. Puedes consultar la dirección o abrirla en Google Maps.", R.drawable.ic_cloud, Amber)
    }
}

private fun GeoPoint.toLatLng() = LatLng(latitude, longitude)

@Composable
internal fun WorkSitesLink(onOpen: () -> Unit) {
    Panel(onClick = onOpen, padding = 12.dp) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            IconTile(R.drawable.ic_location, size = 42.dp)
            RowTitle("Mapa de ubicaciones", "Tiendas, sucursales y almacenes", Modifier.weight(1f))
            Glyph(R.drawable.ic_next)
        }
    }
}
