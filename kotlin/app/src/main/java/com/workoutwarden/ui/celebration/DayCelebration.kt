package com.workoutwarden.ui.celebration

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.workoutwarden.celebration.CueKey
import com.workoutwarden.celebration.DayScene
import com.workoutwarden.celebration.DayShow
import com.workoutwarden.celebration.OVERSHOOT
import com.workoutwarden.celebration.ShowKind
import com.workoutwarden.celebration.characters.CHARACTERS
import com.workoutwarden.celebration.dayFade
import com.workoutwarden.celebration.dots
import com.workoutwarden.celebration.effectiveT
import com.workoutwarden.celebration.render.PathCache
import com.workoutwarden.celebration.render.drawCharacter
import com.workoutwarden.celebration.render.drawSfx
import com.workoutwarden.celebration.render.measureSfx
import com.workoutwarden.celebration.seg
import com.workoutwarden.celebration.startShowCues
import com.workoutwarden.celebration.track
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors
import kotlinx.coroutines.delay
import kotlin.math.min

private val DOTS_240 = dots(0, 0, 240, 240, 10, 2.2)
private val PANEL_POP = listOf(seg(0, 300, 0.6, 1, OVERSHOOT))

/** Day / activity celebration (DayCelebration.tsx): one crew member on a square sticker
 * panel, ~3.2 s, auto-closes; a tap anywhere skips. Reduced motion shows the HOLD pose, still. */
@Composable
fun DayCelebration(scene: DayScene, reduced: Boolean, onClose: () -> Unit) {
    val container = LocalAppContainer.current
    val def = CHARACTERS.getValue(scene.characterId)
    val bg = scene.bg ?: def.bg
    var t by remember { mutableDoubleStateOf(effectiveT(ShowKind.DAY, reduced, 0.0)) }
    val measurer = rememberTextMeasurer()
    val word = remember(scene.word) { measureSfx(measurer, scene.word, def.sfx.size.toFloat()) }
    val scope = rememberCoroutineScope()

    DisposableEffect(scene) {
        val cues = startShowCues(scope, CueKey.of(scene.characterId), reduced, container.celebrationAudio)
        // Auto-close, tap-skip and back all leave the composition: nothing may keep sounding.
        onDispose { cues.stop() }
    }
    LaunchedEffect(scene) {
        if (reduced) {
            delay(DayShow.DURATION.toLong())
        } else {
            val start = withFrameMillis { it }
            while (t < DayShow.DURATION) withFrameMillis { now -> t = min(DayShow.DURATION, (now - start).toDouble()) }
        }
        onClose()
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = dayFade(t).toFloat() }
            .clickable(interactionSource = null, indication = null, onClickLabel = "Close celebration", onClick = onClose),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().background(WardenColors.ink.copy(alpha = 0.6f)))
        val side = min(maxWidth - 32.dp, 380.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(
                Modifier
                    .graphicsLayer {
                        val s = track(PANEL_POP, t).toFloat()
                        scaleX = s
                        scaleY = s
                    }
                    .border(4.dp, WardenColors.ink)
                    .padding(4.dp)
                    .size(side),
            ) {
                drawRect(bg.color)
                val k = size.width / 240f
                withTransform({ scale(k, k, Offset.Zero) }) {
                    drawPath(PathCache.get(DOTS_240), bg.dot)
                    drawCharacter(def, t, t)
                    drawSfx(word, def.sfx, t)
                }
            }
            Column(Modifier.padding(top = 12.dp).width(side + 8.dp).background(WardenColors.ink)) {
                Box(Modifier.fillMaxWidth().height(3.dp).background(WardenColors.primary))
                Text(
                    scene.caption,
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    color = WardenColors.cream,
                    fontSize = 13.sp,
                    letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
