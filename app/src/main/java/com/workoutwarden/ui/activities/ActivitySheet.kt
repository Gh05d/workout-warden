package com.workoutwarden.ui.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.Activity
import com.workoutwarden.domain.RATING_EMOJIS
import com.workoutwarden.domain.activityColor
import com.workoutwarden.ui.components.ChoiceChip
import com.workoutwarden.ui.components.FieldLabel
import com.workoutwarden.ui.components.LineField
import com.workoutwarden.ui.components.NumberField
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.TacticalVariant
import com.workoutwarden.ui.theme.TabularNums
import com.workoutwarden.ui.theme.WardenColors
import java.time.LocalDate
import java.util.Locale

/** ActivitySessionModal.tsx — create/edit one entry. The form lives in the ViewModel
 * (survives rotation); errors render inside the sheet. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ActivitySheet(
    edit: ActivityEdit,
    activities: List<Activity>,
    recentSpots: List<String>,
    runSelected: Boolean,
    altinhaSelected: Boolean,
    lastDrills: List<DrillForm>,
    drillSuggestions: List<String>,
    today: LocalDate,
    error: String?,
    saving: Boolean,
    onChange: ((ActivityForm) -> ActivityForm) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    onClearError: () -> Unit,
) {
    val form = edit.form
    val check = form.check(runSelected, altinhaSelected)
    val atToday = form.performedAt >= today.toString()
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = WardenColors.cream,
        dragHandle = null,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (edit.editingId != null) "EDIT ACTIVITY" else "LOG ACTIVITY", fontSize = 13.sp, letterSpacing = 2.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold)

            FieldLabel("Activity")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (a in activities) {
                    val c = activityColor(a.slug)
                    val selected = a.id == form.activityId
                    Box(
                        Modifier
                            .background(if (selected) c.fg else Color.Transparent)
                            .border(1.5.dp, c.fg)
                            .clickable { onChange { it.copy(activityId = a.id) } }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(a.name.uppercase(Locale.ROOT), fontSize = 12.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else c.fg)
                    }
                }
            }

            FieldLabel("Date")
            Row(Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clickable { onChange { it.copy(performedAt = stepDay(it.performedAt, -1, today)) } }.padding(12.dp)) {
                    Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = "Previous day", tint = WardenColors.ink, modifier = Modifier.size(24.dp))
                }
                Text(
                    activityDayLabel(form.performedAt),
                    fontSize = 14.sp,
                    letterSpacing = 1.4.sp,
                    color = WardenColors.ink,
                    fontWeight = FontWeight.Bold,
                    style = TabularNums,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                )
                Box(
                    Modifier
                        .alpha(if (atToday) 0.3f else 1f)
                        .clickable(enabled = !atToday) { onChange { it.copy(performedAt = stepDay(it.performedAt, 1, today)) } }
                        .padding(12.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = "Next day", tint = WardenColors.ink, modifier = Modifier.size(24.dp))
                }
            }

            FieldLabel("Rating")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RATING_EMOJIS.forEachIndexed { i, emoji ->
                    val value = i + 1
                    val selected = form.rating == value
                    Box(
                        Modifier
                            .background(WardenColors.paper)
                            .border(if (selected) 1.5.dp else 1.dp, if (selected) WardenColors.primary else WardenColors.rule)
                            .clickable { onChange { it.copy(rating = if (selected) null else value) } }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(emoji, fontSize = 22.sp, modifier = Modifier.alpha(if (selected) 1f else 0.35f))
                    }
                }
            }

            FieldLabel("Duration (min)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in DURATION_CHIPS) {
                    val selected = form.duration == m.toString()
                    ChoiceChip(m.toString(), selected) { onChange { it.copy(duration = if (selected) "" else m.toString()) } }
                }
                NumberField(form.duration, "Duration in minutes", placeholder = "—") { text -> onChange { it.copy(duration = text) } }
            }
            if (check.durationInvalid) Text("Minutes must be a whole number above 0.", color = WardenColors.warn, fontSize = 12.sp)

            if (runSelected) {
                FieldLabel("Distance (km)")
                NumberField(form.distance, "Distance in kilometers", decimal = true, placeholder = "—") { text -> onChange { it.copy(distance = text) } }
                if (check.distanceInvalid) Text("Distance like 5,2 — above 0, one decimal.", color = WardenColors.warn, fontSize = 12.sp)
            }

            if (altinhaSelected) {
                DrillSection(form.drills, lastDrills, drillSuggestions) { change -> onChange { it.copy(drills = change(it.drills)) } }
            }

            FieldLabel("Spot")
            LineField(form.spot, "Spot", "e.g. Uluwatu / Praia do Forte") { text -> onChange { it.copy(spot = text) } }
            if (recentSpots.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (spot in recentSpots) {
                        val selected = form.spot.trim() == spot
                        ChoiceChip(spot.uppercase(Locale.ROOT), selected) { onChange { it.copy(spot = if (selected) "" else spot) } }
                    }
                }
            }

            FieldLabel("Notes")
            form.notes.forEachIndexed { i, note ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LineField(note, "Note ${i + 1}", "Conditions, people, how it went…", Modifier.weight(1f)) { text ->
                        onChange { f -> f.copy(notes = f.notes.mapIndexed { j, n -> if (j == i) text else n }) }
                    }
                    Box(
                        Modifier
                            .background(WardenColors.paper)
                            .border(1.dp, WardenColors.rule)
                            .clickable { onChange { f -> f.copy(notes = f.notes.filterIndexed { j, _ -> j != i }.ifEmpty { listOf("") }) } }
                            .padding(9.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_remove), contentDescription = "Remove note ${i + 1}", tint = WardenColors.ink, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Row(
                Modifier.clickable { onChange { it.copy(notes = it.notes + "") } }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = WardenColors.primary, modifier = Modifier.size(18.dp))
                Text("ADD NOTE", fontSize = 11.sp, color = WardenColors.primary, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
            }

            if (error != null) {
                Row(Modifier.padding(top = 16.dp).fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.warnBg).clickable(onClick = onClearError)) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(WardenColors.warn))
                    Text(error, color = WardenColors.warn, fontSize = 12.sp, letterSpacing = 0.4.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(10.dp))
                }
            }

            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TacticalButton("Save", onClick = onSave, enabled = form.activityId != 0L && check.ok && !saving, loading = saving, modifier = Modifier.fillMaxWidth())
                if (edit.editingId != null) {
                    TacticalButton("Delete", onClick = onDelete, variant = TacticalVariant.Dark, icon = R.drawable.ic_delete_outline, enabled = !saving, modifier = Modifier.fillMaxWidth())
                }
                TacticalButton("Cancel", onClick = onClose, variant = TacticalVariant.Outline, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
