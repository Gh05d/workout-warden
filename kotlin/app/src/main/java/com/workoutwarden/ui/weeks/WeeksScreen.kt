@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package com.workoutwarden.ui.weeks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.R
import com.workoutwarden.data.Week
import com.workoutwarden.domain.planColor
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.components.LoadingOverlay
import com.workoutwarden.ui.components.Pill
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.Toast
import com.workoutwarden.ui.home.shortLocalDate
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors
import java.time.ZoneId

@Composable
fun WeeksScreen(openSession: (weekId: Long, dayIndex: Int) -> Unit) {
    val container = LocalAppContainer.current
    val vm: WeeksViewModel = viewModel { WeeksViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) { vm.load() }

    when {
        s.loading -> FullScreenLoading()
        s.loadError != null -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) { ErrorBanner("Couldn't load weeks", s.loadError!!) }
        else -> Box(Modifier.fillMaxSize().background(WardenColors.cream)) {
            if (s.sections.isEmpty()) {
                EmptyState(onAddWeek = vm::addWeek, enabled = s.activePlanId != null, submitting = s.updating)
            } else {
                PullToRefreshBox(isRefreshing = s.refreshing, onRefresh = vm::refresh) {
                    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (section in s.sections) {
                            stickyHeader(key = "h-${section.title}") {
                                Text(
                                    section.title,
                                    color = WardenColors.faint,
                                    fontSize = 11.sp,
                                    letterSpacing = 2.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.fillMaxWidth().background(WardenColors.cream).padding(vertical = 8.dp),
                                )
                            }
                            items(section.weeks, key = { it.id }) { week ->
                                WeekCard(week, s.zone, isCurrent = week.id == s.currentWeekId, onOpenSession = { day -> openSession(week.id, day) }, onDelete = { confirmDelete = week.id })
                            }
                        }
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .size(56.dp)
                        .alpha(if (s.updating || s.activePlanId == null) 0.45f else 1f)
                        .background(WardenColors.primary, CircleShape)
                        .clickable(enabled = !s.updating && s.activePlanId != null, onClick = vm::addWeek),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = "Add new week", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
            s.toast?.let { Toast(it, s.toastIsError, vm::clearToast, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp)) }
        }
    }
    confirmDelete?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete Week") },
            text = { Text("Delete Week $id? Logged sets will be lost.") },
            confirmButton = { TextButton(onClick = { vm.deleteWeek(id); confirmDelete = null }) { Text("Delete", color = WardenColors.warn) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
    LoadingOverlay(s.updating)
}

/** WeekStrip.tsx: header (rail, WEEK n, plan pill, CURRENT tag, range, progress), tap
 * expands the session list; each session opens the detail route; DELETE WEEK at the end. */
@Composable
private fun WeekCard(week: Week, zone: ZoneId, isCurrent: Boolean, onOpenSession: (Int) -> Unit, onDelete: () -> Unit) {
    var open by rememberSaveable(week.id) { mutableStateOf(false) }
    val c = planColor(week.planId)
    val m = weekCardModel(week, zone)
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (week.finished) Color(0xFFF6FAF6) else WardenColors.paper)
            .border(1.dp, if (week.finished) Color(0xFFD8E5D8) else WardenColors.rule),
    ) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clickable { open = !open }) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(c.fg))
            Column(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("WEEK ${week.id}", fontSize = 13.sp, color = WardenColors.ink, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                    Pill(week.planName, c.bg, c.fg)
                    Spacer(Modifier.weight(1f))
                    if (isCurrent) {
                        Text("CURRENT", color = Color.White, fontSize = 9.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, modifier = Modifier.background(WardenColors.primary).padding(horizontal = 7.dp, vertical = 2.dp))
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    Text(m.dateRange, fontSize = 12.sp, color = WardenColors.muted, modifier = Modifier.weight(1f))
                    Text("${m.done}/${m.total}", fontSize = 12.sp, color = WardenColors.muted, letterSpacing = 0.8.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.fillMaxWidth().height(3.dp).background(Color(0xFFEEEEEE))) {
                    Box(Modifier.fillMaxWidth(m.fraction).fillMaxHeight().background(if (week.finished) WardenColors.secondary else c.fg))
                }
            }
            Box(Modifier.width(36.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Icon(painterResource(if (open) R.drawable.ic_expand_less else R.drawable.ic_expand_more), contentDescription = null, tint = WardenColors.faint, modifier = Modifier.size(22.dp))
            }
        }
        AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
                if (week.sessions.isEmpty()) {
                    Text("No sessions in this week.", color = WardenColors.muted, fontStyle = FontStyle.Italic, modifier = Modifier.padding(12.dp))
                }
                for (session in week.sessions) {
                    Row(
                        Modifier.fillMaxWidth().alpha(if (session.finished) 0.7f else 1f).clickable { onOpenSession(session.dayIndex) }.padding(horizontal = 6.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            painterResource(if (session.finished) R.drawable.ic_check_circle else R.drawable.ic_radio_button_unchecked),
                            contentDescription = null,
                            tint = if (session.finished) WardenColors.secondary else WardenColors.faint,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(session.sessionName, fontSize = 14.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold)
                            session.weekdayLabel?.let { Text(it, fontSize = 11.sp, color = WardenColors.faint, letterSpacing = 0.5.sp) }
                        }
                        shortLocalDate(session.trainedAt, zone)?.let { Text(it, fontSize = 12.sp, color = WardenColors.muted) }
                        Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = WardenColors.faint, modifier = Modifier.size(20.dp))
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onDelete).padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(painterResource(R.drawable.ic_delete_outline), contentDescription = null, tint = WardenColors.muted, modifier = Modifier.size(16.dp))
                    Text("DELETE WEEK", fontSize = 10.sp, color = WardenColors.muted, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun EmptyState(onAddWeek: () -> Unit, enabled: Boolean, submitting: Boolean) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(64.dp).background(WardenColors.warnBg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_calendar_today), contentDescription = null, tint = WardenColors.primary, modifier = Modifier.size(32.dp))
            }
            Text("NO WEEKS YET", fontSize = 14.sp, letterSpacing = 2.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold)
            Text(
                "A week bundles the sessions of your active plan. Start your first one to begin logging sets, reps and weight.",
                fontSize = 13.sp,
                color = WardenColors.muted,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp,
            )
            TacticalButton("Start Your First Week", onClick = onAddWeek, icon = R.drawable.ic_play_arrow, enabled = enabled, loading = submitting, modifier = Modifier.fillMaxWidth())
        }
    }
}
