package com.workoutwarden.ui.home

import androidx.compose.runtime.Composable
import com.workoutwarden.ui.nav.PhasePlaceholder

@Composable
fun HomeScreen(openWeeks: () -> Unit, openSessions: (weekId: Long, dayIndex: Int) -> Unit) {
    PhasePlaceholder("Home", "Task 8")
}
