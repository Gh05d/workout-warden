package com.workoutwarden.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.domain.activityColor
import com.workoutwarden.ui.components.SectionLabel
import com.workoutwarden.ui.components.WardenCard
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors

/** Square toggle chip: ink + primary when on, paper + faint when off. */
@Composable
fun StatsChip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .background(if (on) WardenColors.ink else WardenColors.paper)
            .border(1.dp, if (on) WardenColors.ink else WardenColors.rule)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (on) WardenColors.primary else WardenColors.faint, fontSize = 10.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun RangeSwitch(range: StatsRange, onSelect: (StatsRange) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        for (r in StatsRange.entries) StatsChip(r.label, on = r == range, modifier = Modifier.weight(1f)) { onSelect(r) }
    }
}

@Composable
private fun Delta(text: String?, up: Boolean) {
    if (text != null) {
        Text(text, color = if (up) WardenColors.secondary else WardenColors.warn, fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold, style = TabularNums)
    }
}

@Composable
fun TilesGrid(tiles: List<Tile>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (pair in tiles.chunked(2)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (tile in pair) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        SectionLabel(tile.label)
                        Text(tile.value, color = WardenColors.ink, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, style = TabularNums)
                        Delta(tile.delta, tile.up)
                    }
                }
            }
        }
    }
}

@Composable
fun ChartCard(title: String, chart: StackChart, unit: ChartUnit, selected: Int?, onUnit: (ChartUnit) -> Unit, onSelect: (Int) -> Unit) {
    WardenCard(padding = 12.dp, gap = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionLabel(title, Modifier.weight(1f))
            for (u in ChartUnit.entries) StatsChip(u.label, on = u == unit) { onUnit(u) }
        }
        StackedBarChart(chart, selected, onSelect, Modifier.height(130.dp))
        chart.bars.getOrNull(selected ?: -1)?.let {
            Text(it.summary, color = WardenColors.ink, fontSize = 11.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold, lineHeight = 16.sp, style = TabularNums)
        }
        if (chart.legend.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (entry in chart.legend) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(8.dp).background(sourceColor(entry.source)))
                        Text(entry.label, color = WardenColors.muted, fontSize = 9.sp, letterSpacing = 1.sp)
                    }
                }
            }
        }
    }
}

/** A tappable list line inside a card: hairline on top (except the first), content, ›. */
@Composable
private fun ListRow(first: Boolean, onClick: (() -> Unit)?, content: @Composable RowScope.() -> Unit) {
    Column {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
            Text(if (onClick != null) "›" else " ", color = WardenColors.faint, fontSize = 14.sp, modifier = Modifier.width(8.dp), textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun RowTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, color = WardenColors.ink, fontSize = 12.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
private fun RowValue(text: String) {
    Text(text, color = WardenColors.ink, fontSize = 12.sp, letterSpacing = 0.8.sp, maxLines = 1, style = TabularNums)
}

@Composable
fun RecordRow(record: Record, first: Boolean, openExercise: (String) -> Unit, openActivity: (String) -> Unit) {
    val slug = record.slug
    val onClick: (() -> Unit)? = when {
        slug == null -> null
        record.target == RecordTarget.EXERCISE -> ({ openExercise(slug) })
        record.target == RecordTarget.ACTIVITY -> ({ openActivity(slug) })
        else -> null
    }
    ListRow(first, onClick) {
        if (record.isNew) {
            Box(Modifier.background(WardenColors.primary).padding(horizontal = 4.dp, vertical = 2.dp)) {
                Text("NEW", color = WardenColors.ink, fontSize = 8.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        RowTitle(record.title, Modifier.weight(1f))
        RowValue(record.value)
    }
}

private const val RECORDS_ON_CARD = 5

@Composable
fun RecordsCard(records: List<Record>, openExercise: (String) -> Unit, openActivity: (String) -> Unit, openRecords: () -> Unit) {
    WardenCard(padding = 12.dp, gap = 0.dp) {
        Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("Records", Modifier.weight(1f))
            Text("ALL-TIME", color = WardenColors.faint, fontSize = 9.sp, letterSpacing = 1.4.sp)
        }
        records.take(RECORDS_ON_CARD).forEachIndexed { i, r -> RecordRow(r, first = i == 0, openExercise, openActivity) }
        if (records.size > RECORDS_ON_CARD) {
            Text(
                "ALL ${records.size} RECORDS ›",
                color = WardenColors.primary,
                fontSize = 10.sp,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().clickable(onClick = openRecords).padding(top = 10.dp, bottom = 2.dp),
            )
        }
    }
}

@Composable
fun ActivitiesCard(rows: List<ActivityRow>, openActivity: (String) -> Unit) {
    WardenCard(padding = 12.dp, gap = 0.dp) {
        SectionLabel("Activities", Modifier.padding(bottom = 4.dp))
        rows.forEachIndexed { i, row ->
            ListRow(first = i == 0, onClick = { openActivity(row.slug) }) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(activityColor(row.slug).fg))
                RowTitle(row.name)
                Text(row.detail, color = WardenColors.muted, fontSize = 11.sp, letterSpacing = 0.6.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TabularNums, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun ExercisesCard(rows: List<ExerciseRow>, openExercise: (String) -> Unit) {
    WardenCard(padding = 12.dp, gap = 0.dp) {
        SectionLabel("Exercises", Modifier.padding(bottom = 4.dp))
        rows.forEachIndexed { i, row ->
            ListRow(first = i == 0, onClick = { openExercise(row.slug) }) {
                RowTitle(row.name, Modifier.weight(1f))
                RowValue(row.value)
                Delta(row.delta, row.up)
            }
        }
    }
}
