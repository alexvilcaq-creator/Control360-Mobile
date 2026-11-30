package com.tecsup.control360mobile.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.domain.Role
import com.tecsup.control360mobile.ui.components.*
import com.tecsup.control360mobile.ui.theme.Amber
import com.tecsup.control360mobile.ui.theme.Emerald
import com.tecsup.control360mobile.viewmodel.Content
import com.tecsup.control360mobile.viewmodel.ScannerViewModel

@Composable
internal fun ScannerScreen(viewModel: ScannerViewModel, role: Role, open: (Long) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val result by viewModel.result.collectAsStateWithLifecycle()
    var code by rememberSaveable { mutableStateOf("") }
    var warning by remember { mutableStateOf<String?>(null) }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { response ->
        response.contents?.trim()?.takeIf(String::isNotEmpty)?.let {
            if (it.length > 64) {
                warning = "El código supera los 64 caracteres admitidos."
            } else {
                code = it
                viewModel.scan(it)
            }
        }
    }
    val launchCamera: () -> Unit = {
        warning = null
        scanner.launch(ScanOptions().apply {
            setDesiredBarcodeFormats(listOf("EAN_13", "EAN_8", "UPC_A", "UPC_E", "CODE_128", "CODE_39", "ITF", "QR_CODE"))
            setPrompt("Centra el código en el recuadro")
            setBeepEnabled(false)
            setOrientationLocked(false)
        })
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) launchCamera()
        else warning = "Permiso de cámara denegado. Puedes escribir el código o cambiar el permiso en Ajustes."
    }
    ScreenColumn(modifier) {
        PageTitle("Escanear producto", "Busca un código de barras o usa el SKU.")
        Panel {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                IconTile(R.drawable.ic_scan, Emerald, 54.dp)
                Text("Lector de códigos", style = MaterialTheme.typography.titleLarge)
                PrimaryButton(
                    "Abrir cámara",
                    {
                        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
                            warning = "La cámara no está disponible. Puedes escribir el código."
                        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            launchCamera()
                        } else {
                            permission.launch(Manifest.permission.CAMERA)
                        }
                    },
                    Modifier.fillMaxWidth(), icon = R.drawable.ic_scan,
                )
                warning?.let { InfoLine(it, tint = Amber) }
            }
        }
        OutlinedTextField(
            code, { code = it.take(64) }, Modifier.fillMaxWidth(),
            label = { Text("Código o SKU") }, singleLine = true,
            leadingIcon = { Glyph(R.drawable.ic_barcode) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (code.isNotBlank()) viewModel.scan(code) }),
        )
        PrimaryButton(
            "Buscar producto", { viewModel.scan(code) }, Modifier.fillMaxWidth(), code.isNotBlank(),
            result is Content.Loading, R.drawable.ic_search,
        )
        result?.let { current ->
            ContentPanel(current, { viewModel.scan(code) }) { product, cachedAt ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CacheNotice(cachedAt)
                    ProductCard(product, role) { open(product.id) }
                }
            }
        }
    }
}
