package com.tecsup.control360mobile.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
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
import androidx.compose.ui.res.painterResource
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
    sku: String? = null,
) {
    val illustration = productIllustration(sku)
    var failed by remember(photoUrl, sku) { mutableStateOf(false) }
    val useReference = illustration != null || photoUrl.isNullOrBlank() || failed
    Box(modifier.clip(MaterialTheme.shapes.medium).background(PanelHigh)) {
        if (illustration != null) {
            Image(painterResource(illustration), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            val context = LocalPlatformContext.current
            val source = if (useReference) fallbackPhoto(category) else photoUrl
            val request = remember(context, source) {
                ImageRequest.Builder(context)
                    .data(source)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .crossfade(160)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = if (labelReference && !useReference) "Fotografía del producto" else null,
                modifier = Modifier.fillMaxSize(),
                contentScale = if (labelReference) ContentScale.Fit else ContentScale.Crop,
                onError = { failed = true },
            )
        }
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

@DrawableRes
internal fun productIllustration(sku: String?): Int? = when (sku?.trim()?.uppercase(Locale.ROOT)) {
    "BEB-011" -> R.drawable.product_beb_011
    "BEB-012" -> R.drawable.product_beb_012
    "ABA-011" -> R.drawable.product_aba_011
    "ABA-012" -> R.drawable.product_aba_012
    "LAC-011" -> R.drawable.product_lac_011
    "LIM-011" -> R.drawable.product_lim_011
    "HIG-011" -> R.drawable.product_hig_011
    "SNA-011" -> R.drawable.product_sna_011
    else -> null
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
