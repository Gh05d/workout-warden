package com.workoutwarden.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors

/** Stand-in for screens that arrive in Phase 3b. */
@Composable
fun PhasePlaceholder(title: String, detail: String) {
    Column(
        Modifier.fillMaxSize().background(WardenColors.cream).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title.uppercase(), color = WardenColors.ink, fontSize = 14.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = WardenColors.muted, fontSize = 13.sp)
    }
}
