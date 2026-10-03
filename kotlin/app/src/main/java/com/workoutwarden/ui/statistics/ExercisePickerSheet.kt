package com.workoutwarden.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.ExerciseRef
import com.workoutwarden.ui.components.LineField
import com.workoutwarden.ui.theme.WardenColors

/** RN AppPicker as a full-height sheet — with a search field, the catalogue has ~50 entries and grows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisePickerSheet(exercises: List<ExerciseRef>, selected: ExerciseRef?, onSelect: (ExerciseRef) -> Unit, onClose: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val shown = exercises.filter { it.name.contains(query.trim(), ignoreCase = true) }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = WardenColors.cream,
        dragHandle = null,
    ) {
        // Full height: the sheet must not jump down as the search narrows the list.
        Column(Modifier.fillMaxHeight().imePadding()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = WardenColors.muted, modifier = Modifier.padding(end = 8.dp).size(20.dp))
                LineField(query, "Search exercises", "Search exercises", Modifier.weight(1f)) { query = it }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
            LazyColumn {
                items(shown, key = { it.slug }) { ref ->
                    val active = ref == selected
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (active) WardenColors.warnBg else WardenColors.cream)
                            .clickable { onSelect(ref) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(ref.name, color = WardenColors.ink, fontSize = 15.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                        if (active) Icon(painterResource(R.drawable.ic_check_circle), contentDescription = "Selected", tint = WardenColors.primary, modifier = Modifier.size(20.dp))
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
                }
            }
        }
    }
}
