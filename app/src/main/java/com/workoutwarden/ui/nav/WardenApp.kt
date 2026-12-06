package com.workoutwarden.ui.nav

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.workoutwarden.AppContainer
import com.workoutwarden.timer.TimerStatus
import com.workoutwarden.ui.activities.ActivitiesScreen
import com.workoutwarden.ui.celebration.CelebrationHost
import com.workoutwarden.ui.home.HomeScreen
import com.workoutwarden.ui.session.SessionDetailScreen
import com.workoutwarden.ui.session.SessionsScreen
import com.workoutwarden.ui.statistics.ActivityDetailScreen
import com.workoutwarden.ui.statistics.ExerciseDetailScreen
import com.workoutwarden.ui.statistics.RecordsScreen
import com.workoutwarden.ui.statistics.StatisticsScreen
import com.workoutwarden.ui.theme.WardenColors
import com.workoutwarden.ui.weeks.WeeksScreen

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }

private val INACTIVE = Color(0xFF9A9A9A) // RN tabBarInactiveTintColor

@Composable
fun WardenApp(container: AppContainer) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val timerState by container.timer.state.collectAsStateWithLifecycle()
    var askedForNotifications by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    LaunchedEffect(timerState.status) {
        if (!askedForNotifications && timerState.status == TimerStatus.RUNNING &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedForNotifications = true
            // A denial only hides the notification — the timer and its alarm keep working.
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    CompositionLocalProvider(LocalAppContainer provides container) {
        Scaffold(
            containerColor = WardenColors.cream,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = { TopBar(Routes.titleFor(route)) },
            bottomBar = { BottomBar(route) { tab -> nav.goToTab(tab) } },
        ) { padding ->
            // consumeWindowInsets: screens using imePadding() must not add the bottom bar height again.
            NavHost(nav, startDestination = Tab.HOME.route, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
                composable(Tab.HOME.route) {
                    HomeScreen(
                        openWeeks = { nav.goToTab(Tab.WEEKS) },
                        openSessions = { weekId, dayIndex -> nav.openSessionDay(weekId, dayIndex) },
                    )
                }
                composable(Tab.WEEKS.route) {
                    WeeksScreen(openSession = { weekId, dayIndex -> nav.navigate(Routes.sessionDetail(weekId, dayIndex)) })
                }
                composable(Tab.ACTIVITIES.route) { ActivitiesScreen() }
                composable(
                    Routes.SESSIONS_PATTERN,
                    arguments = listOf(
                        navArgument("weekId") { type = NavType.LongType; defaultValue = -1L },
                        navArgument("dayIndex") { type = NavType.IntType; defaultValue = -1 },
                    ),
                ) { e ->
                    SessionsScreen(weekId = e.arguments?.getLong("weekId") ?: -1L, dayIndex = e.arguments?.getInt("dayIndex") ?: -1)
                }
                composable(Tab.STATISTICS.route) {
                    StatisticsScreen(
                        openExercise = { nav.navigate(Routes.statsExercise(it)) },
                        openActivity = { nav.navigate(Routes.statsActivity(it)) },
                        openRecords = { nav.navigate(Routes.STATS_RECORDS) },
                    )
                }
                composable(Routes.STATS_EXERCISE_PATTERN, arguments = listOf(navArgument("slug") { type = NavType.StringType })) { e ->
                    ExerciseDetailScreen(e.arguments?.getString("slug").orEmpty())
                }
                composable(Routes.STATS_ACTIVITY_PATTERN, arguments = listOf(navArgument("slug") { type = NavType.StringType })) { e ->
                    ActivityDetailScreen(e.arguments?.getString("slug").orEmpty())
                }
                composable(Routes.STATS_RECORDS) {
                    RecordsScreen(
                        openExercise = { nav.navigate(Routes.statsExercise(it)) },
                        openActivity = { nav.navigate(Routes.statsActivity(it)) },
                    )
                }
                composable(
                    Routes.SESSION_DETAIL_PATTERN,
                    arguments = listOf(navArgument("weekId") { type = NavType.LongType }, navArgument("dayIndex") { type = NavType.IntType }),
                ) { e ->
                    SessionDetailScreen(
                        weekId = e.arguments?.getLong("weekId") ?: -1L,
                        dayIndex = e.arguments?.getInt("dayIndex") ?: -1,
                        onClose = { nav.popBackStack() },
                    )
                }
            }
        }
        CelebrationHost()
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
            val selected = Routes.tabFor(route) == tab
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
