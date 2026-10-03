package com.workoutwarden.ui.home

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.workoutwarden.R
import com.workoutwarden.ui.components.ErrorBanner
import com.workoutwarden.ui.components.FullScreenLoading
import com.workoutwarden.ui.components.LoadingOverlay
import com.workoutwarden.ui.components.TacticalButton
import com.workoutwarden.ui.components.TacticalVariant
import com.workoutwarden.ui.components.Toast
import com.workoutwarden.ui.nav.LocalAppContainer
import com.workoutwarden.ui.theme.WardenColors

@Composable
fun HomeScreen(openWeeks: () -> Unit, openSessions: (weekId: Long, dayIndex: Int) -> Unit) {
    val container = LocalAppContainer.current
    val vm: HomeViewModel = viewModel { HomeViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    var switcherOpen by rememberSaveable { mutableStateOf(false) }
    var profileOpen by rememberSaveable { mutableStateOf(false) }
    val resolver = LocalContext.current.contentResolver

    // Reload whenever Home enters composition (tab re-selected) — RN useFocusEffect.
    LaunchedEffect(Unit) { vm.load() }
    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                is HomeEvent.OpenSessions -> openSessions(e.weekId, e.dayIndex)
                HomeEvent.ProfileSaved -> profileOpen = false
                HomeEvent.PlanSwitched -> switcherOpen = false
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.exportBackup { requireNotNull(resolver.openOutputStream(uri)) { "Cannot write $uri" } }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importBackup { requireNotNull(resolver.openInputStream(uri)) { "Cannot read $uri" } }
    }

    if (s.loading) {
        FullScreenLoading()
        return
    }
    Box(Modifier.fillMaxSize().background(WardenColors.cream)) {
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                s.error?.let { ErrorBanner("Something went wrong", it) }
                s.summary?.let { summary ->
                    PlanCard(summary.activePlan) { switcherOpen = true }
                    NextUpCard(nextUp(summary), onStart = { openSessions(it.weekId, it.dayIndex) }, onNewWeek = vm::createNextWeek)
                    summary.currentWeek?.let { ProgressCard(it, s.zone, openWeeks) }
                    if (s.todayKcal > 0) KcalTodayRow(s.todayKcal)
                    WeekStripCard(
                        stripModel(
                            today = s.today,
                            heat = s.heat,
                            activityHeat = s.activityHeat,
                            scheduled = s.scheduledWeekdays,
                            completed = s.completedWeekdays,
                            activePlanId = summary.activePlan.id,
                            slugOf = s.slugOf,
                            sessionsDone = summary.currentWeek?.sessions?.count { it.finished },
                            sessionsTotal = summary.currentWeek?.sessions?.size,
                        ),
                    )
                    HeatmapCard(heatmapModel(s.today, s.heat, s.activityHeat, s.plans, s.activities))
                }
                VibeCard()
            }
            DataSection(
                busy = s.busy,
                soundOn = s.soundOn,
                onExport = { exportLauncher.launch("warden-exported.db") },
                onImport = { importLauncher.launch(arrayOf("*/*")) },
                onProfile = { profileOpen = true },
                onToggleSound = vm::toggleSound,
            )
        }
        s.toast?.let {
            Toast(it, isError = it.startsWith("Import failed") || it.startsWith("Export failed"), onClose = vm::clearToast, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }
    if (switcherOpen) PlanSwitcherSheet(s.plans, s.summary?.activePlan?.id, onSelect = vm::selectPlan, onClose = { switcherOpen = false })
    if (profileOpen) {
        ProfileSheet(
            initial = s.profile,
            error = s.profileError,
            onSave = vm::saveProfile,
            onClose = {
                profileOpen = false
                vm.clearProfileError()
            },
            onClearError = vm::clearProfileError,
        )
    }
    LoadingOverlay(s.busy)
}

@Composable
private fun DataSection(busy: Boolean, soundOn: Boolean, onExport: () -> Unit, onImport: () -> Unit, onProfile: () -> Unit, onToggleSound: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(WardenColors.cream)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(WardenColors.rule))
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("DATA MANAGEMENT", color = WardenColors.faint, fontSize = 11.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TacticalButton("Export", onClick = onExport, variant = TacticalVariant.Dark, icon = R.drawable.ic_file_upload, enabled = !busy, loading = busy, modifier = Modifier.weight(1f))
                TacticalButton("Import", onClick = onImport, icon = R.drawable.ic_file_download, enabled = !busy, modifier = Modifier.weight(1f))
                TacticalButton("Profile", onClick = onProfile, variant = TacticalVariant.Outline, icon = R.drawable.ic_person, enabled = !busy, modifier = Modifier.weight(1f))
            }
            TacticalButton(
                if (soundOn) "Sound: On" else "Sound: Off",
                onClick = onToggleSound,
                variant = if (soundOn) TacticalVariant.Dark else TacticalVariant.Outline,
                icon = if (soundOn) R.drawable.ic_volume_up else R.drawable.ic_volume_off,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}
