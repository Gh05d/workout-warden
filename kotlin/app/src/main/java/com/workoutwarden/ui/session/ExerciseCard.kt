package com.workoutwarden.ui.session

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.ExerciseHistory
import com.workoutwarden.data.ExerciseInstance
import com.workoutwarden.data.PrevSetValue
import com.workoutwarden.domain.Parsed
import com.workoutwarden.domain.parseDecimal
import com.workoutwarden.domain.parseWholeNumber
import com.workoutwarden.domain.plainNumber
import com.workoutwarden.ui.theme.WardenColors
import com.workoutwarden.ui.timer.CountdownTimerDialog
import com.workoutwarden.ui.timer.InlineTimer

/** Exercise.tsx: ink header (rail, name, prescription, info, chevron); body with set rows
 * (or the timer) and MARK COMPLETE. The body is removed when collapsed; the timer duration
 * lives here, so it survives that and the fullscreen view shares it. */
@Composable
fun ExerciseCard(
    exercise: ExerciseInstance,
    finished: Boolean,
    expanded: Boolean,
    fields: Map<Long, SetFields>,
    history: ExerciseHistory?,
    onToggleExpanded: () -> Unit,
    onToggleFinished: () -> Unit,
    onRepsChange: (setId: Long, text: String) -> Unit,
    onWeightChange: (setId: Long, text: String) -> Unit,
    onInfo: () -> Unit,
) {
    val accent = if (finished) WardenColors.secondary else WardenColors.primary
    val prescription = formatPrescription(exercise)
    val hasInfo = exercise.hint != null || exercise.exerciseDescription != null || exercise.video != null
    val chevron by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var timerTarget by rememberSaveable(exercise.id, exercise.prescribedSeconds) { mutableIntStateOf(exercise.prescribedSeconds ?: 0) }
    Column(Modifier.fillMaxWidth().border(1.dp, WardenColors.rule)) {
        Row(
            Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(WardenColors.ink).clickable(onClick = onToggleExpanded).padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
            Column(
                Modifier.weight(1f).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                Text(exercise.exerciseName.uppercase(), color = Color.White, fontSize = 15.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.Bold)
                if (prescription.isNotEmpty()) Text(prescription, color = WardenColors.hintAccent, fontSize = 11.sp, letterSpacing = 1.4.sp)
            }
            if (hasInfo) {
                Box(Modifier.clickable(onClick = onInfo).padding(8.dp)) {
                    Icon(painterResource(R.drawable.ic_info_outline), contentDescription = "Exercise details", tint = WardenColors.hintAccent, modifier = Modifier.size(20.dp))
                }
            }
            Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp).rotate(chevron))
        }
        AnimatedVisibility(expanded, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            Column(Modifier.fillMaxWidth().background(WardenColors.paper).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                val seconds = exercise.prescribedSeconds
                if (seconds != null) {
                    InlineTimer(timerTarget, { timerTarget = it }, ownerKey = "se-${exercise.id}", label = exercise.exerciseName, onExpand = { fullscreen = true })
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        exercise.sets.forEachIndexed { i, set ->
                            val f = fields[set.id] ?: SetFields("", "")
                            val weight = (parseDecimal(f.weight) as? Parsed.Valid)?.value
                            SetRow(
                                index = i + 1,
                                fields = f,
                                prev = history?.prevSetsByIndex?.get(set.setIndex),
                                isPr = isPersonalRecord(weight, history?.maxWeight),
                                onReps = { onRepsChange(set.id, it) },
                                onWeight = { onWeightChange(set.id, it) },
                            )
                        }
                    }
                }
                CompleteButton(finished, onToggleFinished)
            }
        }
    }
    if (fullscreen && exercise.prescribedSeconds != null) {
        CountdownTimerDialog(timerTarget, { timerTarget = it }, ownerKey = "se-${exercise.id}", label = exercise.exerciseName, onClose = { fullscreen = false })
    }
}

@Composable
private fun SetRow(index: Int, fields: SetFields, prev: PrevSetValue?, isPr: Boolean, onReps: (String) -> Unit, onWeight: (String) -> Unit) {
    val filled = fields.reps.isNotBlank() || fields.weight.isNotBlank()
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (filled) WardenColors.paper else WardenColors.cream)
            .border(1.dp, if (filled) WardenColors.ghost else WardenColors.rule)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("SET $index", color = WardenColors.faint, fontSize = 11.sp, letterSpacing = 1.4.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(44.dp))
        SetField(fields.reps, prev?.reps?.toString() ?: "–", "Set $index reps", KeyboardType.Number, parseWholeNumber(fields.reps) is Parsed.Invalid, onReps)
        UnitLabel("REPS")
        Text("×", color = WardenColors.faint, fontSize = 16.sp)
        SetField(fields.weight, prev?.weight?.let(::plainNumber) ?: "–", "Set $index weight in kilograms", KeyboardType.Decimal, parseDecimal(fields.weight) is Parsed.Invalid, onWeight)
        UnitLabel("KG")
        if (isPr) PrBadge()
    }
}

/** [invalid]: the text isn't a number this field stores — it stays on screen, unsaved, marked. */
@Composable
private fun SetField(value: String, placeholder: String, description: String, keyboard: KeyboardType, invalid: Boolean, onChange: (String) -> Unit) {
    val style = TextStyle(color = WardenColors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, fontFeatureSettings = "tnum")
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        textStyle = style,
        modifier = Modifier
            .semantics { contentDescription = description }
            .size(width = 64.dp, height = 46.dp)
            .background(WardenColors.paper)
            .border(if (invalid) 2.dp else 1.dp, if (invalid) WardenColors.warn else WardenColors.ghost),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (value.isEmpty()) Text(placeholder, style = style.copy(color = WardenColors.ghost))
                inner()
            }
        },
    )
}

@Composable
private fun UnitLabel(text: String) {
    Text(text, color = WardenColors.muted, fontSize = 10.sp, letterSpacing = 1.2.sp)
}

@Composable
private fun PrBadge() {
    Row(
        Modifier.background(WardenColors.primary).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(painterResource(R.drawable.ic_star), contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
        Text("PR", color = Color.White, fontSize = 9.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CompleteButton(finished: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (finished) WardenColors.secondary else WardenColors.ink)
            .clickable(onClickLabel = if (finished) "Mark exercise incomplete" else "Mark exercise complete", onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        Icon(
            painterResource(if (finished) R.drawable.ic_check_circle else R.drawable.ic_radio_button_unchecked),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(20.dp),
        )
        Text(if (finished) "COMPLETED" else "MARK COMPLETE", color = Color.White, fontSize = 13.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
    }
}
