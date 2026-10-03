package com.workoutwarden.ui.timer

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.R
import com.workoutwarden.timer.TimerButton
import com.workoutwarden.timer.TimerController
import com.workoutwarden.timer.TimerStatus
import com.workoutwarden.timer.editedDuration
import com.workoutwarden.timer.inlineTimerUi
import com.workoutwarden.timer.ownedTimer
import com.workoutwarden.timer.timerDigits
import com.workoutwarden.timer.timerProgress
import com.workoutwarden.ui.components.NumberField
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors

/** InlineTimer.tsx — the card's view of the global timer. Only the owning card shows
 * live state; edit mode only changes [target], the duration the next START uses — the
 * card owns it, so the fullscreen view edits and shows the same value. */
@Composable
fun InlineTimer(target: Int, onTargetChange: (Int) -> Unit, ownerKey: String, label: String, onExpand: () -> Unit) {
    val timer = LocalAppContainer.current.timer
    val snapshot by timer.state.collectAsStateWithLifecycle()
    val owned = ownedTimer(snapshot, ownerKey)
    var editing by rememberSaveable { mutableStateOf(false) }
    var editMin by rememberSaveable { mutableStateOf("") }
    var editSec by rememberSaveable { mutableStateOf("") }
    val ui = inlineTimerUi(owned.status)
    val timeLeft = owned.remaining ?: target
    val total = owned.target ?: target

    KeepScreenOn()
    // Spec: a card removed (collapsed, scrolled-away page, tab left) while its timer rings
    // silences it. A running timer keeps running.
    DisposableEffect(ownerKey) {
        onDispose {
            val s = timer.state.value
            if (s.ownerKey == ownerKey && s.status == TimerStatus.EXPIRED) timer.reset()
        }
    }

    fun onButton(button: TimerButton) = press(timer, button, target, ownerKey, label)

    Column(
        Modifier.fillMaxWidth().background(WardenColors.ink).padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (editing) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                EditField(editMin, "MIN", "Minutes") { editMin = it }
                Text(":", color = WardenColors.primary, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                EditField(editSec, "SEC", "Seconds") { editSec = it }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostButton("CANCEL", R.drawable.ic_close, Modifier.weight(1f)) { editing = false }
                PrimaryButton("SAVE", R.drawable.ic_check, Modifier.weight(1f)) {
                    onTargetChange(editedDuration(editMin, editSec, target))
                    editing = false
                }
            }
            return@Column
        }

        val blink = if (ui.blinking) {
            val t = rememberInfiniteTransition(label = "blink")
            t.animateFloat(1f, 0.25f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "alpha").value
        } else {
            1f
        }
        val (mm, ss) = timerDigits(timeLeft)
        val digitColor = if (owned.status == TimerStatus.EXPIRED) WardenColors.alarm else Color.White
        Row(
            Modifier
                .fillMaxWidth()
                .alpha(blink)
                .clickable(enabled = owned.status == TimerStatus.IDLE, onClickLabel = "Edit duration") {
                    val (m, s) = timerDigits(target)
                    editMin = m.trimStart('0').ifEmpty { "0" }
                    editSec = s.trimStart('0').ifEmpty { "0" }
                    editing = true
                },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Digits(mm, digitColor)
            Text(":", color = WardenColors.primary, fontSize = 56.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
            Digits(ss, digitColor)
        }
        if (ui.showProgress) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(WardenColors.inkSoft)) {
                Box(Modifier.fillMaxWidth(timerProgress(timeLeft, total)).fillMaxHeight().background(WardenColors.primary))
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                ui.showEdit -> GhostButton("EDIT", R.drawable.ic_edit) {
                    val (m, s) = timerDigits(target)
                    editMin = m.trimStart('0').ifEmpty { "0" }
                    editSec = s.trimStart('0').ifEmpty { "0" }
                    editing = true
                }
                ui.showReset -> GhostButton("RESET", R.drawable.ic_refresh) { timer.reset() }
            }
            TimerPrimaryButton(ui.primary, Modifier.weight(1f)) { onButton(ui.primary) }
            Box(
                Modifier.fillMaxHeight().border(1.dp, WardenColors.inkSoft).clickable(onClickLabel = "Open fullscreen timer", onClick = onExpand).padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_fullscreen), contentDescription = "Open fullscreen timer", tint = WardenColors.faint, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** The one place buttons turn into controller calls (shared with the fullscreen view). */
internal fun press(timer: TimerController, button: TimerButton, target: Int, ownerKey: String, label: String) {
    when (button) {
        TimerButton.START -> if (target > 0) timer.start(target, ownerKey, label)
        TimerButton.PAUSE -> timer.pause()
        TimerButton.RESUME -> timer.resume()
        TimerButton.RESET -> timer.reset()
    }
}

@Composable
internal fun Digits(text: String, color: Color, size: TextUnit = 56.sp) {
    Text(text, color = color, fontSize = size, lineHeight = size * 1.08f, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, style = TabularNums)
}

/** The primary action for [button], same label and icon on the card and in fullscreen. */
@Composable
internal fun TimerPrimaryButton(button: TimerButton, modifier: Modifier = Modifier, onClick: () -> Unit) = when (button) {
    TimerButton.START -> PrimaryButton("START", R.drawable.ic_play_arrow, modifier, onClick)
    TimerButton.PAUSE -> PrimaryButton("PAUSE", R.drawable.ic_pause, modifier, onClick)
    TimerButton.RESUME -> PrimaryButton("RESUME", R.drawable.ic_play_arrow, modifier, onClick)
    TimerButton.RESET -> PrimaryButton("RESET", R.drawable.ic_refresh, modifier, onClick)
}

@Composable
internal fun EditField(value: String, unit: String, description: String, onChange: (String) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        NumberField(value, description, modifier = Modifier.width(80.dp)) { onChange(it.take(2)) }
        Text(unit, color = WardenColors.faint, fontSize = 10.sp, letterSpacing = 1.6.sp)
    }
}

@Composable
internal fun GhostButton(text: String, icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 44.dp).border(1.dp, WardenColors.inkSoft).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = WardenColors.ghost, modifier = Modifier.size(18.dp))
        Text(text, color = WardenColors.ghost, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun PrimaryButton(text: String, icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.heightIn(min = 44.dp).background(WardenColors.primary).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Text(text, color = Color.White, fontSize = 12.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
    }
}
