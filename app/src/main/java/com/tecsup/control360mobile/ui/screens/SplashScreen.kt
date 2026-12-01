package com.tecsup.control360mobile.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.ui.theme.Mist
import com.tecsup.control360mobile.ui.theme.Navy
import com.tecsup.control360mobile.ui.theme.Snow

@Composable
internal fun VendiaLogo(modifier: Modifier = Modifier, large: Boolean = false) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(if (large) 16.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.ic_vendia_mark), null, Modifier.size(if (large) 64.dp else 36.dp))
        Text(
            stringResource(R.string.app_name),
            color = Snow,
            style = if (large) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SplashScreen(animateIntro: Boolean, checking: Boolean, onIntroFinished: () -> Unit) {
    val progress = remember { Animatable(if (animateIntro) 0f else 1f) }
    LaunchedEffect(animateIntro) {
        if (animateIntro) {
            progress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            onIntroFinished()
        }
    }
    Box(Modifier.fillMaxSize().background(Navy).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        VendiaLogo(
            Modifier.graphicsLayer {
                alpha = progress.value
                scaleX = .90f + .10f * progress.value
                scaleY = scaleX
            },
            large = true,
        )
        if (!animateIntro && checking) {
            Column(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(Modifier.size(21.dp), strokeWidth = 2.dp)
                Text("Verificando la sesión…", color = Mist, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
