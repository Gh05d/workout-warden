package com.workoutwarden.ui.home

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.domain.Sex
import com.workoutwarden.domain.UserProfile
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.TacticalVariant
import com.workoutwarden.ui.theme.WardenColors
import java.time.Year

private val SESSION_CHIPS = listOf(45, 60, 75, 90)

/** ProfileModal.tsx. The parent owns visibility and [error]; the sheet seeds its form
 * from [initial] each time it opens. Errors render here, inside the sheet. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileSheet(initial: UserProfile?, error: String?, onSave: (UserProfile) -> Unit, onClose: () -> Unit, onClearError: () -> Unit) {
    // remember, not rememberSaveable: ProfileForm isn't Bundle-saveable. Rotation keeps
    // the sheet open (parent's saveable flag) but re-seeds the form from [initial].
    var form by remember(initial) { mutableStateOf(ProfileForm.from(initial)) }
    val profile = form.toProfile(Year.now().value)
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = WardenColors.cream,
        dragHandle = null,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("PROFILE", fontSize = 13.sp, letterSpacing = 2.sp, color = WardenColors.ink, fontWeight = FontWeight.Bold)
            Text(
                "Drives the ~kcal approximation (MET × BMR). Saving fills in estimates for past entries that have none.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = WardenColors.muted,
            )
            FieldLabel("Weight (kg)")
            NumField(form.weight, "Weight in kilograms", decimal = true) { form = form.copy(weight = it) }
            FieldLabel("Height (cm)")
            NumField(form.height, "Height in centimeters") { form = form.copy(height = it) }
            FieldLabel("Birth year")
            NumField(form.birthYear, "Birth year") { form = form.copy(birthYear = it) }
            FieldLabel("Sex")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("MALE", form.sex == Sex.Male) { form = form.copy(sex = Sex.Male) }
                Chip("FEMALE", form.sex == Sex.Female) { form = form.copy(sex = Sex.Female) }
            }
            FieldLabel("Workout duration (min) — flat estimate per plan session")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in SESSION_CHIPS) Chip(m.toString(), form.sessionMinutes == m.toString()) { form = form.copy(sessionMinutes = m.toString()) }
                NumField(form.sessionMinutes, "Workout duration in minutes") { form = form.copy(sessionMinutes = it) }
            }
            if (error != null) {
                Row(Modifier.padding(top = 16.dp).fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.warnBg).clickable(onClick = onClearError)) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(WardenColors.warn))
                    Text(error, color = WardenColors.warn, fontSize = 12.sp, letterSpacing = 0.4.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(10.dp))
                }
            }
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TacticalButton("Save", onClick = { profile?.let(onSave) }, enabled = profile != null, modifier = Modifier.fillMaxWidth())
                TacticalButton("Cancel", onClick = onClose, variant = TacticalVariant.Outline, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(text.uppercase(), fontSize = 10.sp, letterSpacing = 1.4.sp, color = WardenColors.faint, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .background(if (selected) WardenColors.primary else WardenColors.paper)
            .border(1.dp, if (selected) WardenColors.primary else WardenColors.rule)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(text, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else WardenColors.muted)
    }
}

/** Numeric field: no clipping (the RN Android TextInput quirk doesn't exist in Compose). */
@Composable
private fun NumField(value: String, description: String, decimal: Boolean = false, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        textStyle = TextStyle(color = WardenColors.ink, fontSize = 15.sp),
        modifier = Modifier
            .semantics { contentDescription = description }
            .widthIn(min = 64.dp)
            .height(40.dp)
            .background(WardenColors.paper)
            .border(1.dp, WardenColors.rule)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) { inner() } },
    )
}
