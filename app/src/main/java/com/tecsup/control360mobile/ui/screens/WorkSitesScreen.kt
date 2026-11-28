package com.tecsup.control360mobile.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.AddressMatch
import com.tecsup.control360mobile.domain.WorkSite
import com.tecsup.control360mobile.domain.WorkSiteDraft
import com.tecsup.control360mobile.domain.WorkSiteKind
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.*
import com.tecsup.control360mobile.viewmodel.Content
import com.tecsup.control360mobile.viewmodel.WorkSiteAction
import com.tecsup.control360mobile.viewmodel.WorkSitesViewModel

@Composable
internal fun WorkSitesScreen(viewModel: WorkSitesViewModel, modifier: Modifier = Modifier) {
    val content by viewModel.sites.collectAsStateWithLifecycle()
    val action by viewModel.action.collectAsStateWithLifecycle()
    val lookup by viewModel.lookup.collectAsStateWithLifecycle()
    val sites = (content as? Content.Ready)?.data.orEmpty()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var editSiteId by rememberSaveable { mutableStateOf<String?>(null) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    var feedback by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    fun openEditor(id: String?) {
        viewModel.dismissAction()
        viewModel.clearLookup()
        feedback = null
        editSiteId = id
        editorOpen = true
    }

    LaunchedEffect(action.savedId, action.removedId) {
        action.savedId?.let {
            selectedId = it
            editorOpen = false
            viewModel.clearLookup()
            viewModel.dismissAction()
            feedback = "Ubicación guardada en este dispositivo."
        }
        action.removedId?.let {
            if (selectedId == it) selectedId = null
            removeId = null
            viewModel.dismissAction()
            feedback = "Ubicación eliminada."
        }
    }

    ScreenColumn(modifier) {
        IllustratedHeader(
            "Ubicaciones", "Tiendas, sucursales y almacenes",
            R.drawable.art_storefront, R.drawable.ic_location,
        )
        feedback?.let { InfoLine(it, R.drawable.ic_info) }
        ContentPanel(content, viewModel::refresh) { locations, _ ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val selected = locations.firstOrNull { it.id == selectedId } ?: locations.firstOrNull()
                if (selected == null) {
                    StatePanel(
                        "Aún no hay ubicaciones",
                        "Agrega una dirección comercial o las coordenadas de tu tienda o almacén.",
                        R.drawable.ic_location, Sky, "Agregar ubicación", { openEditor(null) },
                    )
                } else {
                    WorkSitesMap(locations, selected) { selectedId = it; feedback = null }
                    SelectedWorkSite(
                        selected,
                        onDirections = {
                            val directions = "https://www.google.com/maps/dir/".toUri().buildUpon()
                                .appendQueryParameter("api", "1")
                                .appendQueryParameter("destination", selected.directionsDestination)
                                .build()
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, directions))
                            } catch (_: ActivityNotFoundException) {
                                feedback = "Instala Google Maps o un navegador para abrir la ruta."
                            }
                        },
                        onEdit = { openEditor(selected.id) },
                        onRemove = { viewModel.dismissAction(); removeId = selected.id },
                    )
                    SectionHeading("Lugares guardados", "Agregar") { openEditor(null) }
                    locations.forEach { site ->
                        WorkSiteCard(site, selected.id == site.id) { selectedId = site.id; feedback = null }
                    }
                }
            }
        }
    }

    if (editorOpen) {
        WorkSiteEditor(
            sites.firstOrNull { it.id == editSiteId },
            action,
            lookup,
            onFind = viewModel::findAddress,
            onResetLookup = viewModel::clearLookup,
            onDismiss = {
                if (!action.busy) {
                    editorOpen = false
                    viewModel.dismissAction()
                    viewModel.clearLookup()
                }
            },
            onSave = { viewModel.save(editSiteId, it) },
        )
    }

    removeId?.let { id ->
        val site = sites.firstOrNull { it.id == id }
        if (site != null) {
            AlertDialog(
                onDismissRequest = { if (!action.busy) removeId = null },
                title = { Text("Eliminar ubicación") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Se quitará «${site.name}» de los lugares guardados en este dispositivo.")
                        action.error?.let { InfoLine(it, R.drawable.ic_warning, Coral) }
                    }
                },
                confirmButton = { TextButton({ viewModel.remove(id) }, enabled = !action.busy) { Text("Eliminar") } },
                dismissButton = { TextButton({ removeId = null }, enabled = !action.busy) { Text("Volver") } },
            )
        }
    }
}

@Composable
private fun SelectedWorkSite(
    site: WorkSite,
    onDirections: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    Panel(color = PanelHigh) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconTile(R.drawable.ic_location, Emerald)
                RowTitle(site.name, site.kind.label, Modifier.weight(1f))
            }
            if (site.address.isNotBlank()) Text(site.address, color = Mist, style = MaterialTheme.typography.bodyMedium)
            site.point?.let { Text(site.directionsDestination, color = Mist, style = MaterialTheme.typography.bodySmall) }
            PrimaryButton("Cómo llegar", onDirections, Modifier.fillMaxWidth(), icon = R.drawable.ic_up_right)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onEdit) { Text("Editar") }
                TextButton(onRemove) { Text("Eliminar", color = Coral) }
            }
        }
    }
}

@Composable
private fun WorkSiteCard(site: WorkSite, current: Boolean, select: () -> Unit) {
    Panel(
        modifier = Modifier.semantics { selected = current },
        onClick = select,
        padding = 12.dp,
        color = if (current) PanelHigh else Petrol,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            IconTile(
                if (site.kind == WorkSiteKind.WAREHOUSE) R.drawable.ic_inventory else R.drawable.ic_home,
                if (current) Emerald else Sky, 39.dp,
            )
            RowTitle(site.name, site.kind.label, Modifier.weight(1f))
            Glyph(if (current) R.drawable.ic_check else R.drawable.ic_next, tint = if (current) Emerald else Mist)
        }
    }
}

@Composable
private fun WorkSiteEditor(
    initial: WorkSite?,
    action: WorkSiteAction,
    lookup: Content<List<AddressMatch>>?,
    onFind: (String) -> Unit,
    onResetLookup: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (WorkSiteDraft) -> Unit,
) {
    var name by rememberSaveable(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var kind by rememberSaveable(initial?.id) { mutableStateOf(initial?.kind ?: WorkSiteKind.WAREHOUSE) }
    var address by rememberSaveable(initial?.id) { mutableStateOf(initial?.address.orEmpty()) }
    var lat by rememberSaveable(initial?.id) { mutableStateOf(initial?.point?.latitude?.toString().orEmpty()) }
    var lng by rememberSaveable(initial?.id) { mutableStateOf(initial?.point?.longitude?.toString().orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Agregar ubicación" else "Editar ubicación") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                OutlinedTextField(
                    name, { name = it.take(70) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true,
                )
                FilterRow {
                    WorkSiteKind.entries.forEach { item -> SelectFilter(item.label, item == kind) { kind = item } }
                }
                OutlinedTextField(
                    address,
                    { address = it.take(240); onResetLookup() },
                    Modifier.fillMaxWidth(),
                    label = { Text("Dirección comercial") },
                    minLines = 1,
                    maxLines = 3,
                )
                OutlinedButton(
                    { onFind(address) },
                    enabled = address.isNotBlank() && lookup !is Content.Loading && !action.busy,
                ) { Text(if (lookup is Content.Loading) "Buscando…" else "Buscar coordenadas") }
                when (lookup) {
                    is Content.Ready -> if (lookup.data.isEmpty()) {
                        Text("No encontramos coincidencias. Revisa la dirección o escribe las coordenadas.",
                            color = Mist, style = MaterialTheme.typography.bodySmall)
                    } else {
                        Text("Selecciona la dirección correcta", style = MaterialTheme.typography.labelLarge)
                        lookup.data.forEach { result ->
                            TextButton({
                                address = result.address.take(240)
                                lat = result.point.latitude.toString()
                                lng = result.point.longitude.toString()
                                onResetLookup()
                            }) { Text(result.address) }
                        }
                    }
                    is Content.Failed -> InfoLine(lookup.message, R.drawable.ic_warning, Amber)
                    else -> Unit
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        lat, { lat = it.take(23) }, Modifier.weight(1f),
                        label = { Text("Latitud") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    )
                    OutlinedTextField(
                        lng, { lng = it.take(23) }, Modifier.weight(1f),
                        label = { Text("Longitud") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    )
                }
                Text("Se guarda en este dispositivo.", style = MaterialTheme.typography.bodySmall, color = Mist)
                action.error?.let { InfoLine(it, R.drawable.ic_warning, Coral) }
            }
        },
        confirmButton = {
            TextButton(
                { onSave(WorkSiteDraft(name, kind, address, lat, lng)) },
                enabled = !action.busy,
            ) { Text(if (action.busy) "Guardando…" else "Guardar") }
        },
        dismissButton = { TextButton(onDismiss, enabled = !action.busy) { Text("Volver") } },
    )
}
