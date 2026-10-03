package com.workoutwarden.ui.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.workoutwarden.AppContainer
import com.workoutwarden.ui.home.HomeScreen
import com.workoutwarden.ui.theme.WardenColors
import com.workoutwarden.ui.weeks.WeeksScreen

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }

private val INACTIVE = Color(0xFF9A9A9A) // RN tabBarInactiveTintColor

@Composable
fun WardenApp(container: AppContainer) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    CompositionLocalProvider(LocalAppContainer provides container) {
        Scaffold(
            containerColor = WardenColors.cream,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { TopBar(Routes.titleFor(route)) },
            bottomBar = { BottomBar(route) { tab -> nav.goToTab(tab) } },
        ) { padding ->
            NavHost(nav, startDestination = Tab.HOME.route, modifier = Modifier.padding(padding)) {
                composable(Tab.HOME.route) {
                    HomeScreen(
                        openWeeks = { nav.goToTab(Tab.WEEKS) },
                        openSessions = { weekId, dayIndex -> nav.navigate(Routes.sessions(weekId, dayIndex)) { launchSingleTop = true } },
                    )
                }
                composable(Tab.WEEKS.route) {
                    WeeksScreen(openSession = { weekId, dayIndex -> nav.navigate(Routes.sessionDetail(weekId, dayIndex)) })
                }
                composable(Tab.ACTIVITIES.route) { PhasePlaceholder("Activities", "Arrives in Phase 3b.") }
                composable(
                    Routes.SESSIONS_PATTERN,
                    arguments = listOf(
                        navArgument("weekId") { type = NavType.LongType; defaultValue = -1L },
                        navArgument("dayIndex") { type = NavType.IntType; defaultValue = -1 },
                    ),
                ) { e ->
                    val day = e.arguments?.getInt("dayIndex") ?: -1
                    PhasePlaceholder("Sessions", if (day > 0) "Day $day — arrives in Phase 3b." else "Arrives in Phase 3b.")
                }
                composable(Tab.STATISTICS.route) { PhasePlaceholder("Statistics", "Arrives in Phase 3b.") }
                composable(
                    Routes.SESSION_DETAIL_PATTERN,
                    arguments = listOf(navArgument("weekId") { type = NavType.LongType }, navArgument("dayIndex") { type = NavType.IntType }),
                ) { e ->
                    PhasePlaceholder("Session", "Week ${e.arguments?.getLong("weekId")} · day ${e.arguments?.getInt("dayIndex")} — arrives in Phase 3b.")
                }
            }
        }
    }
}

/** Tab switch like a bottom-nav app: keep each tab's state, one copy per tab. */
private fun NavHostController.goToTab(tab: Tab) {
    navigate(if (tab == Tab.SESSIONS) Routes.sessions() else tab.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun TopBar(title: String) {
    Box(
        Modifier.fillMaxWidth().background(WardenColors.ink).statusBarsPadding().height(56.dp).padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
    }
}

@Composable
private fun BottomBar(route: String?, onSelect: (Tab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(WardenColors.ink).navigationBarsPadding().height(64.dp).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        for (tab in Tab.entries) {
            val selected = route == tab.route
            val tint = if (selected) WardenColors.primary else INACTIVE
            Column(
                Modifier.weight(1f).clickable { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                Icon(painterResource(tab.icon), contentDescription = tab.title, tint = tint, modifier = Modifier.size(24.dp))
                Text(tab.title.uppercase(), color = tint, fontSize = 10.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
