package com.workoutwarden.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.Plan
import com.workoutwarden.data.Week
import com.workoutwarden.domain.planColor
import com.workoutwarden.ui.components.Pill
import com.workoutwarden.ui.components.SectionLabel
import com.workoutwarden.ui.components.WardenCard
import com.workoutwarden.ui.theme.WardenColors
import java.time.ZoneId

/** PlanCard.tsx: active plan with its colour rail; tap opens the switcher. */
@Composable
fun PlanCard(plan: Plan, onClick: () -> Unit) {
    val c = planColor(plan.id)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.paper).border(1.dp, WardenColors.rule).clickable(onClick = onClick)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(c.fg))
        Column(Modifier.padding(16.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Active plan", c.bg, c.fg)
                Spacer(Modifier.weight(1f))
                Icon(painterResource(R.drawable.ic_swap_horiz), contentDescription = "Switch plan", tint = WardenColors.primary, modifier = Modifier.size(22.dp))
            }
            Text(plan.name, color = c.fg, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            plan.description?.let { Text(it, color = WardenColors.muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

/** NextSessionCard.tsx. */
@Composable
fun NextUpCard(next: NextUp, onStart: (NextUp.Start) -> Unit, onNewWeek: () -> Unit) {
    val click = when (next) {
        is NextUp.Start -> Modifier.clickable { onStart(next) }
        is NextUp.NewWeek -> Modifier.clickable(onClick = onNewWeek)
        NextUp.Missing -> Modifier
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.paper).border(1.dp, WardenColors.rule).then(click)) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(WardenColors.primary))
        Column(Modifier.padding(16.dp).weight(1f)) {
            SectionLabel("Next up", Modifier.padding(bottom = 4.dp))
            when (next) {
                NextUp.Missing -> Text("No next session found", fontStyle = FontStyle.Italic, color = WardenColors.ink)
                is NextUp.NewWeek -> {
                    Text(next.title, color = Color(0xFF222222), fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(next.meta, color = WardenColors.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Icon(painterResource(R.drawable.ic_add_circle), contentDescription = null, tint = WardenColors.primary, modifier = Modifier.size(28.dp))
                    }
                }
                is NextUp.Start -> {
                    Text(next.title, color = Color(0xFF222222), fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(next.meta, color = WardenColors.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Row(
                            Modifier.background(WardenColors.primary).padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("START", color = Color.White, fontSize = 12.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
                            Icon(painterResource(R.drawable.ic_play_arrow), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

/** ProgressCard.tsx: sessions-finished bar of the current week; tap opens Weeks. */
@Composable
fun ProgressCard(week: Week, zone: ZoneId, onClick: () -> Unit) {
    val p = weekProgress(week, zone)
    WardenCard(Modifier.clickable(onClick = onClick), gap = 8.dp) {
        SectionLabel("Week ${week.id}")
        Box(Modifier.fillMaxWidth().height(28.dp).background(Color(0xFFEEEEEE))) {
            Box(Modifier.fillMaxWidth(p.fraction).fillMaxHeight().background(WardenColors.primary))
            Text(
                "${p.done}/${p.total}",
                color = Color(0xFF222222),
                fontSize = 12.sp,
                letterSpacing = 1.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (p.dateRange.isNotEmpty()) Text(p.dateRange, color = WardenColors.muted, fontSize = 13.sp)
    }
}

/** Home "BURNED TODAY" line — only when something was burned today. */
@Composable
fun KcalTodayRow(kcal: Int) {
    Row(
        Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("BURNED TODAY", color = WardenColors.faint, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text("~$kcal KCAL", color = WardenColors.ink, fontSize = 13.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
    }
}
