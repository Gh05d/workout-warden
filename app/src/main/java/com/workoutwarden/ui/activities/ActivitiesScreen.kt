@file:OptIn(ExperimentalFoundationApi::class)

package com.workoutwarden.ui.activities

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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.R
import com.workoutwarden.data.ActivitySession
import com.workoutwarden.domain.activityColor
import com.workoutwarden.domain.formatTotals
import com.workoutwarden.domain.groupByIsoWeek
import com.workoutwarden.domain.ratingEmoji
import com.workoutwarden.domain.splitNotes
import com.workoutwarden.domain.weeklyBarData
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors
import java.util.Locale

/** Activities.tsx: weekly bars, entries grouped by ISO week with totals, FAB, sheet. */
@Composable
fun ActivitiesScreen() {
    val container = LocalAppContainer.current
    val vm: ActivitiesViewModel = viewModel { ActivitiesViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    when {
        s.loading -> FullScreenLoading()
        s.loadError != null -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) {
            ErrorBanner("Couldn't load activities", s.loadError!!)
        }
        else -> Box(Modifier.fillMaxSize().background(WardenColors.cream)) {
            if (s.sessions.isEmpty()) {
                EmptyState(vm::openCreate)
            } else {
                val groups = groupByIsoWeek(s.sessions)
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item(key = "bars") { WeeklyBarsCard(weeklyBarData(s.sessions, s.today), s.slugOf) }
                    for (g in groups) {
                        stickyHeader(key = "w-${g.key}") {
                            Column(Modifier.fillMaxWidth().background(WardenColors.cream).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(g.label, fontSize = 11.sp, color = WardenColors.faint, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                                Text(formatTotals(g.totals), fontSize = 10.sp, color = WardenColors.muted, letterSpacing = 1.sp, style = TabularNums)
                            }
                        }
                        items(g.sessions, key = { it.id }) { session -> ActivityRow(session) { vm.openEdit(session) } }
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp)
                        .size(56.dp)
                        .background(WardenColors.primary, CircleShape)
                        .clickable(onClickLabel = "Log activity", onClick = vm::openCreate),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = "Log activity", tint = Color.White, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
    s.edit?.let { edit ->
        ActivitySheet(
            edit = edit,
            activities = s.activities,
            recentSpots = s.recentSpots[edit.form.activityId].orEmpty(),
            runSelected = s.runSelected,
            altinhaSelected = s.altinhaSelected,
            lastDrills = lastDrills(s.sessions, edit.editingId),
            drillSuggestions = drillSuggestions(s.sessions),
            today = s.today,
            error = s.sheetError,
            saving = s.saving,
            onChange = vm::updateForm,
            onSave = vm::save,
            onDelete = vm::delete,
            onClose = vm::closeSheet,
            onClearError = vm::clearSheetError,
        )
    }
}

@Composable
private fun ActivityRow(session: ActivitySession, onClick: () -> Unit) {
    val c = activityColor(session.activitySlug)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.paper).border(1.dp, WardenColors.rule).clickable(onClick = onClick)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(c.fg))
        Column(Modifier.weight(1f).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(session.activityName.uppercase(Locale.ROOT), fontSize = 12.sp, letterSpacing = 1.4.sp, color = c.fg, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                ratingEmoji(session.rating)?.let { Text(it, fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp)) }
                Text(activityDayLabel(session.performedAt), fontSize = 11.sp, color = WardenColors.muted, letterSpacing = 1.sp, style = TabularNums)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (meta in activityRowMeta(session)) Text(meta, fontSize = 11.sp, color = WardenColors.muted, letterSpacing = 1.sp)
            }
            if (session.drills.isNotEmpty()) {
                Text(drillSummary(session.drills), fontSize = 12.sp, color = WardenColors.ink, lineHeight = 17.sp, style = TabularNums)
            }
            for (line in splitNotes(session.note)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("–", fontSize = 13.sp, color = WardenColors.muted, lineHeight = 18.sp)
                    Text(line, fontSize = 13.sp, color = WardenColors.ink, lineHeight = 18.sp, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun EmptyState(onCreate: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(64.dp).background(WardenColors.warnBg, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_surfing), contentDescription = null, tint = WardenColors.primary, modifier = Modifier.size(32.dp))
            }
            Text("NO ACTIVITIES YET", fontSize = 14.sp, letterSpacing = 2.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold)
            Text(
                "Surf sessions, runs, climbs and altinha games live here — logged free-form, no plan attached.",
                fontSize = 13.sp,
                color = WardenColors.muted,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp,
            )
            TacticalButton("Log Your First Session", onClick = onCreate, icon = R.drawable.ic_add, modifier = Modifier.fillMaxWidth())
        }
    }
}
