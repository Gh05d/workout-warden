package com.workoutwarden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors

/** Small ALL-CAPS label above a sheet field. */
@Composable
fun FieldLabel(text: String) {
    Text(text.uppercase(), fontSize = 10.sp, letterSpacing = 1.4.sp, color = WardenColors.faint, modifier = Modifier.padding(top = 8.dp))
}

/** Square chip: paper + rule, primary when selected. */
@Composable
fun ChoiceChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .background(if (selected) WardenColors.primary else WardenColors.paper)
            .border(1.dp, if (selected) WardenColors.primary else WardenColors.rule)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(text, fontSize = 12.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else WardenColors.muted)
    }
}

/** Numeric field without the Android clipping quirk (Compose has none). */
@Composable
fun NumberField(
    value: String,
    description: String,
    decimal: Boolean = false,
    placeholder: String = "",
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        textStyle = TextStyle(color = WardenColors.ink, fontSize = 15.sp, fontFeatureSettings = "tnum"),
        modifier = modifier
            .semantics { contentDescription = description }
            .widthIn(min = 64.dp)
            .height(40.dp)
            .background(WardenColors.paper)
            .border(1.dp, WardenColors.rule)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = WardenColors.ghost, fontSize = 15.sp)
                inner()
            }
        },
    )
}

/** One-line text field (spot, notes). */
@Composable
fun LineField(value: String, description: String, placeholder: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = WardenColors.ink, fontSize = 14.sp),
        modifier = modifier
            .semantics { contentDescription = description }
            .fillMaxWidth()
            .background(WardenColors.paper)
            .border(1.dp, WardenColors.rule)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                if (value.isEmpty()) Text(placeholder, color = WardenColors.ghost, fontSize = 14.sp)
                inner()
            }
        },
    )
}
