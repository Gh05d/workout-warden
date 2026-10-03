package com.workoutwarden.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.BuildConfig
import com.workoutwarden.ui.theme.WardenColors

/** Stand-in until Phase 3 builds the real Home screen. */
@Composable
fun PlaceholderHome() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WardenColors.cream)
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "WORKOUT WARDEN",
            color = WardenColors.ink,
            fontSize = 22.sp,
            letterSpacing = 2.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "KOTLIN · PHASE 0 · ${BuildConfig.VERSION_NAME}",
            color = WardenColors.muted,
            fontSize = 11.sp,
            letterSpacing = 1.6.sp,
        )
    }
}
