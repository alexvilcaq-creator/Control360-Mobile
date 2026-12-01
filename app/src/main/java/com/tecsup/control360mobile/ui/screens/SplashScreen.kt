package com.tecsup.control360mobile.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.ui.theme.Mist
import com.tecsup.control360mobile.ui.theme.Navy

@Composable
internal fun Control360Logo(modifier: Modifier = Modifier, onReady: () -> Unit = {}) {
    AsyncImage(
        model = R.drawable.control360_logo,
        contentDescription = "Control360",
        modifier = modifier,
        contentScale = ContentScale.Fit,
        error = painterResource(R.drawable.ic_brand),
        onSuccess = { onReady() },
        onError = { onReady() },
    )
}

@Composable
internal fun SplashScreen(animateIntro: Boolean, checking: Boolean, onIntroFinished: () -> Unit) {
    val progress = remember { Animatable(if (animateIntro) 0f else 1f) }
    var logoReady by remember { mutableStateOf(false) }
    LaunchedEffect(animateIntro, logoReady) {
        if (animateIntro && logoReady) {
            progress.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
            onIntroFinished()
        }
    }
    Box(Modifier.fillMaxSize().background(Navy).safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Control360Logo(
            Modifier.widthIn(max = 320.dp).fillMaxWidth(.82f).height(224.dp).graphicsLayer {
                alpha = progress.value
                scaleX = .90f + .10f * progress.value
                scaleY = scaleX
            },
            onReady = { logoReady = true },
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
