package com.workoutwarden.ui.nav

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavType
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.navigation.navArgument
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Back-stack behaviour of the bottom-nav helpers on a graph with WardenApp's routes. */
@RunWith(AndroidJUnit4::class)
class NavigationTest {
    private fun nav() = TestNavHostController(ApplicationProvider.getApplicationContext<Context>()).apply {
        navigatorProvider.addNavigator(ComposeNavigator())
        graph = createGraph(startDestination = Tab.HOME.route) {
            composable(Tab.HOME.route) {}
            composable(Tab.WEEKS.route) {}
            composable(Tab.ACTIVITIES.route) {}
            composable(
                Routes.SESSIONS_PATTERN,
                arguments = listOf(
                    navArgument("weekId") { type = NavType.LongType; defaultValue = -1L },
                    navArgument("dayIndex") { type = NavType.IntType; defaultValue = -1 },
                ),
            ) {}
            composable(Tab.STATISTICS.route) {}
            composable(Routes.SESSION_DETAIL_PATTERN) {}
            composable(Routes.STATS_EXERCISE_PATTERN) {}
            composable(Routes.STATS_ACTIVITY_PATTERN) {}
            composable(Routes.STATS_RECORDS) {}
        }
    }

    private val TestNavHostController.route get() = currentBackStackEntry?.destination?.route

    @Test
    fun `Home tab returns home after START opened a session day`() {
        val nav = nav()
        nav.openSessionDay(weekId = 3, dayIndex = 2)
        assertEquals(Routes.SESSIONS_PATTERN, nav.route)
        nav.goToTab(Tab.HOME)
        assertEquals(Tab.HOME.route, nav.route)
    }

    @Test
    fun `START lands on the requested day`() {
        val nav = nav()
        nav.openSessionDay(weekId = 3, dayIndex = 2)
        val args = nav.currentBackStackEntry!!.arguments!!
        assertEquals(3L, args.getLong("weekId"))
        assertEquals(2, args.getInt("dayIndex"))
    }

    @Test
    fun `switching tabs and back keeps working`() {
        val nav = nav()
        nav.goToTab(Tab.WEEKS)
        nav.goToTab(Tab.HOME)
        assertEquals(Tab.HOME.route, nav.route)
        nav.goToTab(Tab.SESSIONS)
        nav.goToTab(Tab.HOME)
        assertEquals(Tab.HOME.route, nav.route)
    }

    @Test
    fun `the Sessions tab always opens fresh — newest week, first open day`() {
        // After START (week 3, day 2) and a detour via Home, tapping the Sessions tab must
        // not restore that old page: a week created meanwhile would never show up.
        val nav = nav()
        nav.openSessionDay(weekId = 3, dayIndex = 2)
        nav.goToTab(Tab.HOME)
        nav.goToTab(Tab.SESSIONS)
        val args = nav.currentBackStackEntry!!.arguments!!
        assertEquals(-1L, args.getLong("weekId"))
        assertEquals(-1, args.getInt("dayIndex"))
    }

    /** WardenApp's routes with a ViewModelStore, plus the ComposeNavigator: popped entries
     * stay alive until their exit transition completes, which a test has to do by hand. */
    private fun vmNav(): Pair<TestNavHostController, ComposeNavigator> {
        val compose = ComposeNavigator()
        val nav = TestNavHostController(ApplicationProvider.getApplicationContext<Context>()).apply {
            setViewModelStore(ViewModelStore())
            navigatorProvider.addNavigator(compose)
            graph = createGraph(startDestination = Tab.HOME.route) {
                composable(Tab.HOME.route) {}
                composable(Tab.WEEKS.route) {}
                composable(
                    Routes.SESSIONS_PATTERN,
                    arguments = listOf(
                        navArgument("weekId") { type = NavType.LongType; defaultValue = -1L },
                        navArgument("dayIndex") { type = NavType.IntType; defaultValue = -1 },
                    ),
                ) {}
            }
        }
        return nav to compose
    }

    /** Leaves the current tab for [to], finishing the old entry's exit transition. */
    private fun leave(nav: TestNavHostController, compose: ComposeNavigator, to: Tab): ProbeViewModel {
        val entry = nav.currentBackStackEntry!!
        val probe = ViewModelProvider(entry)[ProbeViewModel::class.java]
        nav.goToTab(to)
        compose.onTransitionComplete(entry)
        return probe
    }

    @Test
    fun `leaving Sessions releases its screen state`() {
        // Sessions is never restored, so a saved copy of its back stack would only keep its
        // ViewModels (one per day page) alive until the process dies — one more per visit.
        val (nav, compose) = vmNav()
        nav.goToTab(Tab.SESSIONS)
        assertTrue(leave(nav, compose, Tab.HOME).cleared)
    }

    @Test
    fun `leaving Weeks keeps its state for the way back`() {
        val (nav, compose) = vmNav()
        nav.goToTab(Tab.WEEKS)
        assertFalse(leave(nav, compose, Tab.HOME).cleared)
    }

    @Test
    fun `a statistics detail sits on the dashboard and back returns to it`() {
        val nav = nav()
        nav.goToTab(Tab.STATISTICS)
        nav.navigate(Routes.STATS_RECORDS)
        nav.navigate(Routes.statsExercise("bench-press"))
        assertEquals(Routes.STATS_EXERCISE_PATTERN, nav.route)
        assertEquals("bench-press", nav.currentBackStackEntry!!.arguments!!.getString("slug"))
        nav.popBackStack()
        assertEquals(Routes.STATS_RECORDS, nav.route)
        nav.popBackStack()
        assertEquals(Tab.STATISTICS.route, nav.route)
    }

    @Test
    fun `leaving a statistics detail for another tab reaches that tab`() {
        val nav = nav()
        nav.goToTab(Tab.STATISTICS)
        nav.navigate(Routes.statsActivity("run"))
        nav.goToTab(Tab.HOME)
        assertEquals(Tab.HOME.route, nav.route)
    }
}

class ProbeViewModel : ViewModel() {
    var cleared = false

    override fun onCleared() {
        cleared = true
    }
}
