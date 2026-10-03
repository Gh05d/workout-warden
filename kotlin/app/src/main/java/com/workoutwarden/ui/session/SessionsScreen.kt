package com.workoutwarden.ui.session

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.data.PlanDay
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors
import kotlinx.coroutines.launch

/** Sessions tab: week title, one tab per plan day, a pager with one SessionContent per
 * day. weekId/dayIndex ≤ 0 = newest week of the active plan / first open day. */
@Composable
fun SessionsScreen(weekId: Long, dayIndex: Int) {
    val container = LocalAppContainer.current
    val vm: SessionsViewModel = viewModel { SessionsViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(weekId, dayIndex) { vm.load(weekId, dayIndex) }
    val week = s.weekId
    when {
        s.loading -> FullScreenLoading()
        s.error != null -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) {
            ErrorBanner("Couldn't load sessions", s.error!!)
        }
        week == null || s.days.isEmpty() -> Box(Modifier.fillMaxSize().background(WardenColors.cream).padding(16.dp)) {
            ErrorBanner(null, "This plan has no training days.")
        }
        else -> key(s.generation) {
            val pager = rememberPagerState(initialPage = s.initialPage) { s.days.size }
            val scope = rememberCoroutineScope()
            Column(Modifier.fillMaxSize().background(WardenColors.cream)) {
                Text(
                    s.title,
                    color = Color.White,
                    fontSize = 11.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().background(WardenColors.ink).padding(start = 16.dp, end = 16.dp, top = 4.dp),
                )
                DayTabs(s.days, pager.currentPage) { page -> scope.launch { pager.animateScrollToPage(page) } }
                HorizontalPager(pager, Modifier.weight(1f), key = { s.days[it].dayIndex }) { page ->
                    SessionContent(week, s.days[page].dayIndex, onFinished = vm::refreshTitle)
                }
            }
        }
    }
}

/** Routes.tsx top tabs: scrollable, ink, primary label + 3 dp indicator on the active tab. */
@Composable
private fun DayTabs(days: List<PlanDay>, selected: Int, onSelect: (Int) -> Unit) {
    val scroll = rememberScrollState()
    val tabStarts = remember { mutableStateMapOf<Int, Int>() }
    val margin = with(LocalDensity.current) { 48.dp.roundToPx() }
    // Keep the active day visible: after swiping to Wed–Fri it sits off-screen otherwise.
    LaunchedEffect(selected, tabStarts[selected]) {
        tabStarts[selected]?.let { scroll.animateScrollTo((it - margin).coerceAtLeast(0)) }
    }
    Row(Modifier.fillMaxWidth().background(WardenColors.ink).horizontalScroll(scroll)) {
        days.forEachIndexed { i, day ->
            val active = i == selected
            Column(
                Modifier
                    .width(IntrinsicSize.Max)
                    .onGloballyPositioned { tabStarts[i] = it.positionInParent().x.toInt() }
                    .clickable { onSelect(i) }
                    .padding(horizontal = 14.dp),
            ) {
                Text(
                    dayTabLabel(day).uppercase(),
                    color = if (active) WardenColors.primary else WardenColors.faint,
                    fontSize = 11.sp,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
                Box(Modifier.fillMaxWidth().height(3.dp).background(if (active) WardenColors.primary else Color.Transparent))
            }
        }
    }
}
