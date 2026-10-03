package com.workoutwarden.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.workoutwarden.ui.theme.WardenColors

/** Any session of any week/plan (from the Weeks list) — RN's session modal as a route. */
@Composable
fun SessionDetailScreen(weekId: Long, dayIndex: Int, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().background(WardenColors.cream)) {
        SessionContent(weekId, dayIndex, Modifier.weight(1f), showWeekTitle = true)
        Box(
            Modifier.fillMaxWidth().background(WardenColors.primary).clickable(onClickLabel = "Close session", onClick = onClose).padding(vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("CLOSE", color = Color.White, fontSize = 13.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
        }
    }
}
