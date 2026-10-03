package com.workoutwarden.domain

/** "1:30" (RN formatTime) — prescriptions, timer digits in the notification. */
fun formatClock(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
