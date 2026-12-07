package com.workoutwarden.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.R
import com.workoutwarden.data.ExerciseInstance
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.components.LoadingOverlay
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.TacticalVariant
import com.workoutwarden.ui.components.Toast
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors

/** Session.tsx body for one (week, day): progress pill, circuit groups, Finish/Update Day. */
@Composable
fun SessionContent(weekId: Long, dayIndex: Int, modifier: Modifier = Modifier, showWeekTitle: Boolean = false, onFinished: () -> Unit = {}) {
    val container = LocalAppContainer.current
    val focus = LocalFocusManager.current
    val vm: SessionViewModel = viewModel(key = "session-$weekId-$dayIndex") { SessionViewModel(container, weekId, dayIndex) }
    val s by vm.state.collectAsStateWithLifecycle()
    var info by remember { mutableStateOf<ExerciseInstance?>(null) }
    LaunchedEffect(vm) { vm.load() }
    LaunchedEffect(s.finishCount) { if (s.finishCount > 0) onFinished() }
    val session = s.session
    Box(modifier.fillMaxSize().background(WardenColors.cream)) {
        when {
            s.loading -> FullScreenLoading()
            session == null -> Box(Modifier.padding(16.dp)) { ErrorBanner("Couldn't load the session", s.error ?: "Session not found") }
            else -> Column(
                // imePadding *outside* the scroll: the viewport shrinks for the keyboard, so the
                // focused set field is scrolled into view instead of typed into blind.
                Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(30.dp),
            ) {
                if (showWeekTitle) {
                    s.week?.let { Text(sessionWeekTitle(it, s.zone), color = WardenColors.ink, fontSize = 13.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold) }
                }
                if (session.equipment.isNotEmpty()) EquipmentStrip(session.equipment)
                ProgressPill(sessionProgress(session.exercises.map { s.finished[it.id] ?: it.finished }))
                for (group in groupByCircuit(session.exercises)) {
                    CircuitGroup(group.circuitRounds) {
                        for (ex in group.exercises) {
                            ExerciseCard(
                                exercise = ex,
                                finished = s.finished[ex.id] ?: ex.finished,
                                expanded = s.expanded[ex.id] ?: !ex.finished,
                                fields = s.fields,
                                history = s.history[ex.exerciseId],
                                onToggleExpanded = { vm.toggleExpanded(ex.id) },
                                onToggleFinished = { vm.toggleFinished(ex.id) },
                                onRepsChange = vm::onRepsChange,
                                onWeightChange = vm::onWeightChange,
                                onInfo = {
                                    // Else closing the sheet hands focus back to the last set field and the keyboard pops up.
                                    focus.clearFocus()
                                    info = ex
                                },
                            )
                        }
                    }
                }
                TacticalButton(
                    if (session.finished) "Update Day" else "Finish Day",
                    onClick = vm::finishDay,
                    variant = if (session.finished) TacticalVariant.Green else TacticalVariant.Primary,
                    icon = if (session.finished) R.drawable.ic_check_circle else R.drawable.ic_flag,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        s.toast?.let { Toast(it, s.toastIsError, vm::clearToast, Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp)) }
    }
    info?.let { ExerciseInfoSheet(it, onClose = { info = null }) }
    LoadingOverlay(s.busy)
}

/** What to put out before starting: label + one square hairline tag per item. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EquipmentStrip(items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("EQUIPMENT", color = WardenColors.muted, fontSize = 10.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (item in items) {
                Text(
                    item.uppercase(),
                    color = WardenColors.ink,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
private fun ProgressPill(p: SessionProgress) {
    Box(Modifier.fillMaxWidth().background(WardenColors.ink)) {
        Box(Modifier.matchParentSize()) {
            Box(Modifier.fillMaxWidth(if (p.total == 0) 0f else p.done.toFloat() / p.total).fillMaxHeight().background(WardenColors.primary))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${p.done} / ${p.total} DONE", color = Color.White, fontSize = 12.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
            Text("${p.percent}%", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, letterSpacing = 1.4.sp)
        }
    }
}

/** Circuit block: 3 dp primary rule on the left + "× N ROUNDS" badge (drawn, not measured
 * intrinsically — the cards inside hold text fields). */
@Composable
private fun CircuitGroup(rounds: Int?, content: @Composable ColumnScope.() -> Unit) {
    if (rounds == null || rounds <= 0) {
        Column(verticalArrangement = Arrangement.spacedBy(30.dp), content = content)
        return
    }
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawRect(WardenColors.primary, size = Size(3.dp.toPx(), size.height)) }
            .padding(start = 11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "× $rounds ROUNDS",
            color = Color.White,
            fontSize = 11.sp,
            letterSpacing = 1.4.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.background(WardenColors.primary).padding(horizontal = 8.dp, vertical = 2.dp),
        )
        content()
    }
}
