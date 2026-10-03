package com.workoutwarden.ui.nav

import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination

/** Tab switch like a bottom-nav app: keep each tab's state, one copy per tab (Sessions always opens fresh). */
internal fun NavController.goToTab(tab: Tab) {
    navigate(if (tab == Tab.SESSIONS) Routes.sessions() else tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = !onSessions() }
        launchSingleTop = true
        // Sessions resolves "newest week, first open day" on entry; restoring a saved
        // page would bring back an old weekId/dayIndex (e.g. from START).
        restoreState = tab != Tab.SESSIONS
    }
}

/** Home's START / new-week shortcut into one day of the Sessions tab. Navigates like a
 * tab switch: pushed on top of Home's own stack, the next Home-tab tap would save
 * [home, sessions] as Home's state and restore it straight back — Home unreachable.
 * No restoreState here: the requested week/day must win over a saved Sessions page. */
internal fun NavController.openSessionDay(weekId: Long, dayIndex: Int) {
    navigate(Routes.sessions(weekId, dayIndex)) {
        popUpTo(graph.findStartDestination().id) { saveState = !onSessions() }
        launchSingleTop = true
    }
}

/** Sessions is never restored (it always opens fresh), so saving its back stack on the way
 * out would only keep its ViewModels — one per day page — alive until the process dies. */
private fun NavController.onSessions() = currentBackStackEntry?.destination?.route == Routes.SESSIONS_PATTERN
