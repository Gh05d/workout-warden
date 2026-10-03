package com.workoutwarden.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.ui.theme.WardenColors

/** Full-screen splash image + title, drawn on top of the app and faded out over it. */
@Composable
fun FullSplash(onFinished: () -> Unit) {
    val imageAlpha = remember { Animatable(0f) }
    val splashAlpha = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        runSplashSequence(
            fadeInImage = { ms -> imageAlpha.animateTo(1f, tween(ms, easing = LinearEasing)) },
            fadeOutSplash = { ms -> splashAlpha.animateTo(0f, tween(ms, easing = LinearEasing)) },
        )
        onFinished()
    }
    // ink underneath = seamless hand-over from the ink system splash
    Box(
        Modifier
            .fillMaxSize()
            // Taps and TalkBack must not reach the app drawn underneath the splash.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
            .clearAndSetSemantics {}
            .graphicsLayer { alpha = splashAlpha.value }
            .background(WardenColors.ink),
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = imageAlpha.value }) {
            Image(
                painter = painterResource(R.drawable.splash_full),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Column(
                // Splash.tsx: titleContainer {top: 60} inside the ImageBackground
                // = 60 dp below the screen top (edge-to-edge), over the sky.
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 60.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "WORKOUT WARDEN",
                    color = WardenColors.primary,
                    fontSize = 34.sp,
                    lineHeight = 34.sp,
                    letterSpacing = 4.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "STRENGTH JOURNAL",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    letterSpacing = 6.sp,
                )
            }
        }
    }
}
