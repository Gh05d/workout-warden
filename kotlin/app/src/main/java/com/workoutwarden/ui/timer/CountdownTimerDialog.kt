package com.workoutwarden.ui.timer

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.R
import com.workoutwarden.domain.formatClock
import com.workoutwarden.timer.TimerStatus
import com.workoutwarden.timer.countdownStatusLabel
import com.workoutwarden.timer.editedDuration
import com.workoutwarden.timer.inlineTimerUi
import com.workoutwarden.timer.litTicks
import com.workoutwarden.timer.ownedTimer
import com.workoutwarden.timer.timerDigits
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors
import kotlin.math.cos
import kotlin.math.sin

private const val TICKS = 60

/** Fullscreen view over the SAME global timer as the card it was opened from (same ownerKey,
 * same [target] the card edits); closing it doesn't stop the timer. A 60-mark bezel drains
 * with the time left; the buttons follow the card's [inlineTimerUi], so both behave alike. */
@Composable
fun CountdownTimerDialog(target: Int, onTargetChange: (Int) -> Unit, ownerKey: String, label: String, onClose: () -> Unit) {
    val timer = LocalAppContainer.current.timer
    val snapshot by timer.state.collectAsStateWithLifecycle()
    val owned = ownedTimer(snapshot, ownerKey)
    var editing by rememberSaveable { mutableStateOf(false) }
    var editMin by rememberSaveable { mutableStateOf("") }
    var editSec by rememberSaveable { mutableStateOf("") }
    val ui = inlineTimerUi(owned.status)
    val timeLeft = owned.remaining ?: target
    val total = owned.target ?: target
    val expired = owned.status == TimerStatus.EXPIRED

    fun startEdit() {
        val (m, s) = timerDigits(target)
        editMin = m.trimStart('0').ifEmpty { "0" }
        editSec = s.trimStart('0').ifEmpty { "0" }
        editing = true
    }

    // decorFitsSystemWindows = false: the dialog window doesn't resize for the keyboard on its
    // own — the content pads itself by the safe-drawing insets (bars + IME), so EDIT's
    // CANCEL/SAVE move up above the keyboard instead of hiding behind it.
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        KeepScreenOn()
        val blink = if (ui.blinking) {
            val t = rememberInfiniteTransition(label = "blink")
            t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "alpha").value
        } else {
            1f
        }
        val accent = if (expired) WardenColors.alarm else WardenColors.primary
        Column(Modifier.fillMaxSize().background(WardenColors.ink).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clickable(onClickLabel = "Close fullscreen timer", onClick = onClose).padding(12.dp)) {
                    Icon(painterResource(R.drawable.ic_close), contentDescription = "Close", tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("COUNTDOWN · ${formatClock(total)}", color = WardenColors.hintAccent, fontSize = 11.sp, letterSpacing = 1.6.sp)
                    Text(
                        label.uppercase(),
                        color = Color.White,
                        fontSize = 16.sp,
                        letterSpacing = 1.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.muted.copy(alpha = 0.4f)))

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                val side = min(maxWidth, maxHeight)
                Box(
                    Modifier
                        .size(side)
                        .clickable(enabled = !editing, interactionSource = null, indication = null, onClickLabel = "Start or pause the timer") {
                            press(timer, ui.primary, target, ownerKey, label)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Bezel(
                        lit = if (expired) TICKS else litTicks(timeLeft, total, TICKS),
                        color = accent,
                        modifier = Modifier.fillMaxSize().alpha(if (expired) blink else 1f),
                    )
                    if (editing) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            EditField(editMin, "MIN", "Minutes") { editMin = it }
                            Text(":", color = WardenColors.primary, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                            EditField(editSec, "SEC", "Seconds") { editSec = it }
                        }
                    } else {
                        // Tied to the bezel, not to text: dp -> sp through the density, so the
                        // system font scale can't push the digits into the marks.
                        val digitSize = with(LocalDensity.current) { (side * 0.22f).toSp() }
                        val (mm, ss) = timerDigits(timeLeft)
                        val digitColor = if (expired) WardenColors.alarm else Color.White
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.alpha(blink), verticalAlignment = Alignment.CenterVertically) {
                                Digits(mm, digitColor, digitSize)
                                Text(":", color = accent, fontSize = digitSize, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 2.dp))
                                Digits(ss, digitColor, digitSize)
                            }
                            Text(
                                countdownStatusLabel(owned.status),
                                color = when (owned.status) {
                                    TimerStatus.RUNNING -> WardenColors.primary
                                    TimerStatus.EXPIRED -> WardenColors.alarm
                                    else -> WardenColors.faint
                                },
                                fontSize = 12.sp,
                                letterSpacing = 3.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth().padding(16.dp).height(60.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (editing) {
                    GhostButton("CANCEL", R.drawable.ic_close, Modifier.weight(1f).fillMaxHeight()) { editing = false }
                    PrimaryButton("SAVE", R.drawable.ic_check, Modifier.weight(1f).fillMaxHeight()) {
                        onTargetChange(editedDuration(editMin, editSec, target))
                        editing = false
                    }
                } else {
                    when {
                        ui.showEdit -> GhostButton("EDIT", R.drawable.ic_edit, Modifier.fillMaxHeight()) { startEdit() }
                        ui.showReset -> GhostButton("RESET", R.drawable.ic_refresh, Modifier.fillMaxHeight()) { timer.reset() }
                    }
                    TimerPrimaryButton(ui.primary, Modifier.weight(1f).fillMaxHeight()) { press(timer, ui.primary, target, ownerKey, label) }
                }
            }
        }
    }
}

/** Dive-watch bezel: [TICKS] square marks, every fifth one longer. The first [lit] marks,
 * clockwise from 12 o'clock, are drawn in [color] — the lit arc shrinks back towards 12. */
@Composable
private fun Bezel(lit: Int, color: Color, modifier: Modifier) {
    val unlit = WardenColors.muted.copy(alpha = 0.35f)
    Canvas(modifier) {
        val r = size.minDimension / 2
        for (i in 0 until TICKS) {
            val major = i % 5 == 0
            val inner = r * (if (major) 0.86f else 0.91f)
            val angle = Math.toRadians(i * 360.0 / TICKS - 90.0)
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            drawLine(
                color = if (i < lit) color else unlit,
                start = Offset(center.x + dx * inner, center.y + dy * inner),
                end = Offset(center.x + dx * r, center.y + dy * r),
                strokeWidth = (if (major) 4.dp else 2.5.dp).toPx(),
                cap = StrokeCap.Butt,
            )
        }
    }
}
