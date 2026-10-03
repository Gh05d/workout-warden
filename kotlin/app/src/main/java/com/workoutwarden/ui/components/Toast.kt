package com.workoutwarden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors
import kotlinx.coroutines.delay

/** RN Toast: ink strip with a coloured rail, auto-dismiss after 3 s, tap to close.
 * Place it inside the screen's Box at the bottom; never use it for errors of an open
 * sheet (it would sit behind the sheet). */
@Composable
fun Toast(message: String, isError: Boolean, onClose: () -> Unit, modifier: Modifier = Modifier) {
    LaunchedEffect(message) {
        delay(3000)
        onClose()
    }
    Row(
        modifier
            .padding(horizontal = 10.dp)
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .background(WardenColors.ink)
            .clickable(onClick = onClose),
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(if (isError) Color(0xFFE53935) else WardenColors.secondary))
        Text(message, color = Color.White, fontSize = 13.sp, letterSpacing = 0.6.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(12.dp))
    }
}
