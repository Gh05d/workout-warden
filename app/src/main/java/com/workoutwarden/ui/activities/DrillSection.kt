package com.workoutwarden.ui.activities

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.DrillSide
import com.workoutwarden.data.DrillUnit
import com.workoutwarden.ui.components.ChoiceChip
import com.workoutwarden.ui.components.FieldLabel
import com.workoutwarden.ui.components.LineField
import com.workoutwarden.ui.components.NumberField
import com.workoutwarden.ui.theme.WardenColors
import java.util.Locale

/** The practice log of an altinha entry. Optional: a plain game stays without drills,
 * so a routine is only filled in by a tap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DrillSection(
    drills: List<DrillForm>,
    lastDrills: List<DrillForm>,
    suggestions: List<String>,
    onChange: ((List<DrillForm>) -> List<DrillForm>) -> Unit,
) {
    FieldLabel("Practice")
    if (drills.isEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (lastDrills.isNotEmpty()) ChoiceChip("SAME AS LAST TIME", selected = false) { onChange { lastDrills } }
            for (r in ALTINHA_ROUTINES) ChoiceChip(r.label, selected = false) { onChange { r.drills } }
        }
    } else {
        Text("Tricks: 10 tries each, write down the clean ones.", fontSize = 12.sp, color = WardenColors.muted)
    }
    drills.forEachIndexed { i, drill ->
        DrillRow(
            index = i,
            drill = drill,
            suggestions = suggestions,
            onChange = { change -> onChange { list -> list.mapIndexed { j, d -> if (j == i) change(d) else d } } },
            onRemove = { onChange { list -> list.filterIndexed { j, _ -> j != i } } },
        )
    }
    Row(
        Modifier.clickable { onChange { it + DrillForm() } }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null, tint = WardenColors.primary, modifier = Modifier.size(18.dp))
        Text("ADD DRILL", fontSize = 11.sp, color = WardenColors.primary, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DrillRow(
    index: Int,
    drill: DrillForm,
    suggestions: List<String>,
    onChange: ((DrillForm) -> DrillForm) -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().border(1.dp, WardenColors.rule).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LineField(drill.name, "Drill ${index + 1}", "Drill, e.g. Neck stall", Modifier.weight(1f)) { text -> onChange { it.copy(name = text) } }
            Box(
                Modifier.background(WardenColors.paper).border(1.dp, WardenColors.rule).clickable(onClick = onRemove).padding(9.dp),
            ) {
                Icon(painterResource(R.drawable.ic_remove), contentDescription = "Remove drill ${index + 1}", tint = WardenColors.ink, modifier = Modifier.size(20.dp))
            }
        }
        if (drill.name.isEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (name in suggestions) ChoiceChip(name.uppercase(Locale.ROOT), selected = false) { onChange { it.copy(name = name) } }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (side in listOf(DrillSide.LEFT, DrillSide.RIGHT, DrillSide.BOTH)) {
                ChoiceChip(sideLabel(side), selected = drill.side == side) { onChange { it.copy(side = side) } }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            NumberField(drill.amount, "Amount of drill ${index + 1}", placeholder = "—", modifier = Modifier.width(64.dp)) { text -> onChange { it.copy(amount = text) } }
            for (unit in DrillUnit.entries) {
                ChoiceChip(unitLabel(unit), selected = drill.unit == unit) { onChange { it.copy(unit = unit) } }
            }
        }
        if (drill.invalid) Text("Needs a name and a whole number above 0.", color = WardenColors.warn, fontSize = 12.sp)
    }
}
