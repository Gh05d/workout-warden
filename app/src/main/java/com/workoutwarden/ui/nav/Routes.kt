package com.workoutwarden.ui.nav

import androidx.annotation.DrawableRes
import com.workoutwarden.R

/** Bottom tabs, in the RN order (Routes.tsx). */
enum class Tab(val route: String, val title: String, @DrawableRes val icon: Int) {
    HOME("home", "Home", R.drawable.ic_home),
    WEEKS("weeks", "Weeks", R.drawable.ic_save_as),
    ACTIVITIES("activities", "Activities", R.drawable.ic_surfing),
    SESSIONS(Routes.SESSIONS_PATTERN, "Sessions", R.drawable.ic_fitness_center),
    STATISTICS("statistics", "Statistics", R.drawable.ic_bar_chart),
}

object Routes {
    /** Sessions tab; optional args pick the week and day page (Phase 3b). Replaces RN's
     * navigate('Sessions', {screen: <label>}) — no route name to go stale. */
    const val SESSIONS_PATTERN = "sessions?weekId={weekId}&dayIndex={dayIndex}"

    /** Any session of any plan/week (Weeks list → detail), no tab involved. */
    const val SESSION_DETAIL_PATTERN = "session/{weekId}/{dayIndex}"

    fun sessions(weekId: Long? = null, dayIndex: Int? = null): String {
        val q = listOfNotNull(weekId?.let { "weekId=$it" }, dayIndex?.let { "dayIndex=$it" })
        return if (q.isEmpty()) "sessions" else "sessions?" + q.joinToString("&")
    }

    fun sessionDetail(weekId: Long, dayIndex: Int): String = "session/$weekId/$dayIndex"

    /** Detail routes of the Statistics dashboard; they live on its stack and keep its tab lit. */
    const val STATS_EXERCISE_PATTERN = "statistics/exercise/{slug}"
    const val STATS_ACTIVITY_PATTERN = "statistics/activity/{slug}"
    const val STATS_RECORDS = "statistics/records"

    fun statsExercise(slug: String): String = "statistics/exercise/$slug"

    fun statsActivity(slug: String): String = "statistics/activity/$slug"

    /** The tab to highlight: the session detail is opened from Weeks and lives on its stack. */
    fun tabFor(route: String?): Tab? = when (route) {
        null -> null
        SESSION_DETAIL_PATTERN -> Tab.WEEKS
        STATS_EXERCISE_PATTERN, STATS_ACTIVITY_PATTERN, STATS_RECORDS -> Tab.STATISTICS
        else -> Tab.entries.firstOrNull { it.route == route }
    }

    fun titleFor(route: String?): String = when {
        route == null -> "Workout Warden"
        route == SESSION_DETAIL_PATTERN -> "Session"
        route == STATS_EXERCISE_PATTERN -> "Exercise"
        route == STATS_ACTIVITY_PATTERN -> "Activity"
        route == STATS_RECORDS -> "Records"
        else -> Tab.entries.firstOrNull { it.route == route }?.title ?: "Workout Warden"
    }
}
