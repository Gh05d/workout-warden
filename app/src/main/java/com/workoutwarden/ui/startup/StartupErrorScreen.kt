package com.workoutwarden.ui.startup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.theme.WardenColors

/** Shown instead of a splash that never goes away when the startup gate fails. */
@Composable
fun StartupErrorScreen(message: String, onRetry: () -> Unit) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(WardenColors.ink)
            .safeDrawingPadding(),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, alignment = Alignment.CenterVertically),
        ) {
            Text(
                text = "STARTUP FAILED",
                color = WardenColors.primary,
                fontSize = 13.sp,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(text = message, color = Color.White, fontSize = 15.sp)
            TacticalButton(
                title = "Retry",
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Startup gate running. Hidden behind the system splash on the first start;
 * only visible while a retry is in progress. */
@Composable
fun StartupLoadingScreen() {
    Box(
        modifier = Modifier.fillMaxSize().background(WardenColors.ink),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = WardenColors.primary)
    }
}
