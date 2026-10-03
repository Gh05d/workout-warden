package com.workoutwarden.ui.celebration

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.celebration.BANNER_SUB
import com.workoutwarden.celebration.BANNER_WORD
import com.workoutwarden.celebration.CueKey
import com.workoutwarden.celebration.Ease
import com.workoutwarden.celebration.PAGE_H
import com.workoutwarden.celebration.PAGE_W
import com.workoutwarden.celebration.PANELS
import com.workoutwarden.celebration.ShowCues
import com.workoutwarden.celebration.ShowKind
import com.workoutwarden.celebration.WeekShow
import com.workoutwarden.celebration.effectiveT
import com.workoutwarden.celebration.loadWeekRecap
import com.workoutwarden.celebration.recapColumns
import com.workoutwarden.celebration.render.BANNER_SIZE
import com.workoutwarden.celebration.render.BANNER_SUB_SIZE
import com.workoutwarden.celebration.render.drawFinalePage
import com.workoutwarden.celebration.render.measureSfx
import com.workoutwarden.celebration.seg
import com.workoutwarden.celebration.startShowCues
import com.workoutwarden.celebration.tapHintAlpha
import com.workoutwarden.celebration.track
import com.workoutwarden.celebration.weekHeader
import com.workoutwarden.data.WeekRecap
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors
import java.time.Clock
import java.time.LocalDate
import kotlin.math.min

private val HEADER_IN = listOf(seg(0, 450, -140, 0, Ease(0.3, 1.3, 0.6, 1.0)))
private val STATS_IN = listOf(seg(WeekShow.STATS_T0, WeekShow.STATS_T0 + 500, 180, 0, Ease(0.3, 1.2, 0.6, 1.0)))

/** Week finale "manga page" (WeekFinale.tsx). The first tap during the show jumps to the end;
 * a tap after the end closes. No auto-close. Reduced motion renders the finished page, still. */
@Composable
fun WeekFinale(weekId: Long, reduced: Boolean, onClose: () -> Unit, clock: Clock = Clock.systemDefaultZone()) {
    val container = LocalAppContainer.current
    var t by remember { mutableDoubleStateOf(effectiveT(ShowKind.WEEK, reduced, 0.0)) }
    // Where the running week clock starts; null = not running (reduced motion).
    var runFrom by remember { mutableStateOf<Double?>(if (reduced) null else 0.0) }
    var recap by remember { mutableStateOf<WeekRecap?>(null) }
    val cues = remember { mutableStateOf<ShowCues?>(null) }
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()
    val words = remember { PANELS.map { measureSfx(measurer, it.spec.word, it.spec.def.sfx.size.toFloat()) } }
    val banner = remember { measureSfx(measurer, BANNER_WORD, BANNER_SIZE) }
    val sub = remember { measureSfx(measurer, BANNER_SUB, BANNER_SUB_SIZE) }

    LaunchedEffect(weekId) { recap = loadWeekRecap(container, weekId, LocalDate.now(clock)) }
    DisposableEffect(Unit) {
        val c = startShowCues(scope, CueKey.WEEK, reduced, container.celebrationAudio)
        cues.value = c
        onDispose { c.stop() }
    }
    LaunchedEffect(runFrom) {
        val from = runFrom ?: return@LaunchedEffect
        val start = withFrameMillis { it }
        // Loops (tears, confetti) keep going after END; RUN bounds the clock.
        while (t < from + WeekShow.RUN) withFrameMillis { now -> t = from + (now - start) }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(WardenColors.ink)
            .clickable(interactionSource = null, indication = null, onClickLabel = "Week clear — tap to continue") {
                if (t < WeekShow.END) {
                    cues.value?.cancelPending()
                    t = WeekShow.END
                    runFrom = WeekShow.END
                } else {
                    onClose()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val k = min(maxWidth.value / PAGE_W, maxHeight.value / PAGE_H).toFloat()
        Canvas(Modifier.size((PAGE_W * k).dp, (PAGE_H * k).dp)) {
            val px = size.width / PAGE_W.toFloat()
            withTransform({ scale(px, px, Offset.Zero) }) { drawFinalePage(t, words, banner, sub) }
        }
        Column(
            Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .graphicsLayer { translationY = track(HEADER_IN, t).toFloat() * density }
                .background(WardenColors.ink)
                .statusBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Text("MISSION ACCOMPLISHED", color = WardenColors.primary, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
            Text(recap?.let(::weekHeader) ?: "WEEK CLEAR", color = WardenColors.cream, fontSize = 18.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        }
        recap?.let { r ->
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .graphicsLayer { translationY = track(STATS_IN, t).toFloat() * density }
                    .background(WardenColors.ink),
            ) {
                Box(Modifier.fillMaxWidth().height(3.dp).background(WardenColors.primary))
                Column(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        for (c in recapColumns(r)) {
                            Column(Modifier.weight(1f)) {
                                Text(c.value, color = WardenColors.cream, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                Text(c.label, color = WardenColors.faint, fontSize = 9.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Text(
                        "TAP TO CLOSE",
                        Modifier.fillMaxWidth().padding(top = 6.dp).graphicsLayer { alpha = tapHintAlpha(t) },
                        color = WardenColors.primary,
                        fontSize = 9.sp,
                        letterSpacing = 2.4.sp,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
