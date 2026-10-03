package com.workoutwarden.ui.session

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.R
import com.workoutwarden.data.ExerciseInstance
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.theme.WardenColors

/** Youtube.tsx without the embedded player: prescription, ABOUT, HINT, and the video
 * opened in whatever app handles YouTube links (NewPipe on the Google-free phone). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseInfoSheet(exercise: ExerciseInstance, onClose: () -> Unit) {
    val context = LocalContext.current
    val videoUrl = youtubeWatchUrl(exercise.video)
    val prescription = formatPrescription(exercise)
    var videoFailed by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RectangleShape,
        containerColor = WardenColors.cream,
        dragHandle = null,
    ) {
        Row(Modifier.fillMaxWidth().background(WardenColors.ink).padding(horizontal = 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = "Close", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            Text(
                exercise.exerciseName.uppercase(),
                color = Color.White,
                fontSize = 14.sp,
                letterSpacing = 1.6.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(40.dp))
        }
        // weight(fill = false): a long ABOUT text scrolls instead of pushing CLOSE out of the sheet.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (prescription.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(width = 4.dp, height = 24.dp).background(WardenColors.primary))
                    Text(prescription, color = WardenColors.primaryDeep, fontSize = 13.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
                }
            }
            exercise.exerciseDescription?.let { about ->
                Column(
                    Modifier.fillMaxWidth().background(WardenColors.paper).border(1.dp, WardenColors.rule).padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("ABOUT", color = WardenColors.muted, fontSize = 10.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
                    Text(about, color = WardenColors.ink, fontSize = 14.sp, lineHeight = 21.sp)
                }
            }
            exercise.hint?.let { hint ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).border(1.dp, WardenColors.rule).background(WardenColors.paper)) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(WardenColors.primary))
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("HINT", color = WardenColors.primary, fontSize = 10.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Bold)
                        Text(hint, color = WardenColors.ink, fontSize = 14.sp, lineHeight = 20.sp)
                    }
                }
            }
            if (prescription.isEmpty() && exercise.hint == null && exercise.exerciseDescription == null) {
                Text(
                    "No additional notes for this exercise.",
                    color = WardenColors.muted,
                    fontSize = 13.sp,
                    fontStyle = FontStyle.Italic,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
            if (videoUrl != null) {
                TacticalButton(
                    "Watch video",
                    onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(videoUrl)))
                        } catch (_: ActivityNotFoundException) {
                            videoFailed = true
                        }
                    },
                    icon = R.drawable.ic_play_arrow,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (videoFailed) Text("No app on this phone can open the video.", color = WardenColors.warn, fontSize = 12.sp)
            }
        }
        Box(Modifier.fillMaxWidth().background(WardenColors.primary).clickable(onClick = onClose).padding(vertical = 16.dp), contentAlignment = Alignment.Center) {
            Text("CLOSE", color = Color.White, fontSize = 13.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        }
    }
}
