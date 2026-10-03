package com.workoutwarden.ui.timer

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workoutwarden.R
import com.workoutwarden.domain.formatClock
import com.workoutwarden.timer.TimerButton
import com.workoutwarden.timer.TimerStatus
import com.workoutwarden.timer.countdownToggle
import com.workoutwarden.timer.editedDuration
import com.workoutwarden.timer.ownedTimer
import com.workoutwarden.ui.components.NumberField
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.TacticalVariant
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors

/** CountdownTimer.tsx — fullscreen view over the SAME global timer as the card it was
 * opened from (same ownerKey); closing it doesn't stop the timer. */
@Composable
fun CountdownTimerDialog(durationSec: Int, ownerKey: String, label: String, onClose: () -> Unit) {
    val timer = LocalAppContainer.current.timer
    val snapshot by timer.state.collectAsStateWithLifecycle()
    val owned = ownedTimer(snapshot, ownerKey)
    var target by rememberSaveable(durationSec) { mutableIntStateOf(durationSec) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editMin by rememberSaveable { mutableStateOf("") }
    var editSec by rememberSaveable { mutableStateOf("") }
    val remaining = owned.remaining ?: target
    val toggle = countdownToggle(owned.status)

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        KeepScreenOn()
        Box(Modifier.fillMaxSize().background(WardenColors.ink)) {
            Box(Modifier.align(Alignment.TopEnd).padding(20.dp).clickable(onClickLabel = "Close fullscreen timer", onClick = onClose)) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Close", tint = WardenColors.primary, modifier = Modifier.size(30.dp))
            }
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(48.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val blink = if (owned.status == TimerStatus.EXPIRED) {
                    val t = rememberInfiniteTransition(label = "blink")
                    t.animateFloat(1f, 0f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha").value
                } else {
                    1f
                }
                Box(
                    Modifier
                        .size(200.dp)
                        .alpha(blink)
                        .background(WardenColors.secondary, CircleShape)
                        .clickable(enabled = !editing) { press(timer, toggle, target, ownerKey, label) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (editing) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            NumberField(editMin, "Minutes", modifier = Modifier.width(64.dp)) { editMin = it.take(2) }
                            Text(":", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            NumberField(editSec, "Seconds", modifier = Modifier.width(64.dp)) { editSec = it.take(2) }
                        }
                    } else {
                        Text(formatClock(remaining), color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, style = TabularNums)
                    }
                }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    TacticalButton(
                        when (toggle) {
                            TimerButton.START -> "Start"
                            TimerButton.PAUSE -> "Pause"
                            TimerButton.RESUME -> "Resume"
                            TimerButton.RESET -> "Reset"
                        },
                        onClick = { press(timer, toggle, target, ownerKey, label) },
                        enabled = !editing,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TacticalButton(
                        if (editing) "Done" else "Edit Time",
                        onClick = {
                            if (editing) {
                                target = editedDuration(editMin, editSec)
                            } else {
                                editMin = (target / 60).toString()
                                editSec = (target % 60).toString()
                            }
                            editing = !editing
                        },
                        variant = TacticalVariant.Dark,
                        enabled = owned.status == TimerStatus.IDLE,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TacticalButton("Reset", onClick = { timer.reset() }, variant = TacticalVariant.Outline, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}
