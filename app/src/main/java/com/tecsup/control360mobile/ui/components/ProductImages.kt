package com.tecsup.control360mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.ui.theme.Navy
import com.tecsup.control360mobile.ui.theme.PanelHigh
import com.tecsup.control360mobile.ui.theme.Snow
import java.util.Locale

@Composable
internal fun ProductPicture(
    photoUrl: String?,
    category: String?,
    modifier: Modifier = Modifier,
    labelReference: Boolean = false,
) {
    val context = LocalPlatformContext.current
    var failed by remember(photoUrl) { mutableStateOf(false) }
    val reference = fallbackPhoto(category)
    val useReference = photoUrl == null || failed
    val request = remember(context, photoUrl, useReference, reference) {
        ImageRequest.Builder(context)
            .data(if (useReference) reference else photoUrl)
            .diskCachePolicy(CachePolicy.DISABLED)
            .crossfade(160)
            .build()
    }
    Box(modifier.clip(MaterialTheme.shapes.medium).background(PanelHigh)) {
        AsyncImage(
            model = request,
            contentDescription = if (labelReference && !useReference) "Fotografía del producto" else null,
            modifier = Modifier.fillMaxSize(),
            contentScale = if (labelReference) ContentScale.Fit else ContentScale.Crop,
            onError = { failed = true },
        )
        if (useReference && labelReference) {
            Text(
                "Imagen referencial",
                Modifier.align(Alignment.BottomEnd).padding(8.dp)
                    .background(Navy.copy(alpha = .94f), MaterialTheme.shapes.small)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                color = Snow,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

private fun fallbackPhoto(category: String?): Int {
    val normalized = category.orEmpty().lowercase(Locale.ROOT)
    return when {
        normalized.contains("abarrot") || normalized.contains("aliment") -> R.drawable.photo_grocery
        normalized.contains("bebida") -> R.drawable.photo_beverages
        normalized.contains("limpieza") || normalized.contains("aseo") -> R.drawable.photo_cleaning
        normalized.contains("hogar") -> R.drawable.photo_household
        else -> R.drawable.photo_parcel
    }
}
