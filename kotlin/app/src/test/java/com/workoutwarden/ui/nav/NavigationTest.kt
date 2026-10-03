package com.workoutwarden.ui.nav

import android.content.Context
import androidx.navigation.NavType
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.navigation.navArgument
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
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
}
