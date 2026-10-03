package com.workoutwarden.ui.home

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.Plan
import com.workoutwarden.domain.planColor
import com.workoutwarden.ui.components.Pill
import com.workoutwarden.ui.theme.WardenColors

/** PlanSwitcherModal.tsx as a full-height sheet. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanSwitcherSheet(plans: List<Plan>, activePlanId: Long?, onSelect: (Long) -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = WardenColors.paper,
        dragHandle = null,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Switch Plan", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = WardenColors.ink, modifier = Modifier.weight(1f))
            Icon(painterResource(R.drawable.ic_close), contentDescription = "Close", tint = WardenColors.muted, modifier = Modifier.size(24.dp).clickable(onClick = onClose))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in plans) {
                val active = p.id == activePlanId
                val c = planColor(p.id)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .background(if (active) Color(0xFFFFF8EE) else WardenColors.cream)
                        .then(if (active) Modifier.border(1.dp, WardenColors.primary) else Modifier)
                        .clickable { if (active) onClose() else onSelect(p.id) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(c.fg))
                    Column(Modifier.weight(1f).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(p.name, c.bg, c.fg, fontSize = 11)
                        p.description?.let { Text(it, color = WardenColors.muted, fontSize = 13.sp) }
                    }
                    if (active) {
                        Icon(painterResource(R.drawable.ic_check_circle), contentDescription = "Active", tint = WardenColors.primary, modifier = Modifier.padding(end = 12.dp).size(24.dp))
                    }
                }
            }
            if (plans.size == 1) {
                Text("Only one plan installed.", fontSize = 12.sp, color = WardenColors.faint, fontStyle = FontStyle.Italic, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
            }
        }
    }
}
