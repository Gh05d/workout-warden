package com.workoutwarden.ui.weeks

import androidx.compose.runtime.Composable
import com.workoutwarden.ui.nav.PhasePlaceholder

@Composable
fun WeeksScreen(openSession: (weekId: Long, dayIndex: Int) -> Unit) {
    PhasePlaceholder("Weeks", "Task 9")
}
