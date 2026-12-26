package com.example.expense_tracker_app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.expense_tracker_app.MainActivity
import com.example.expense_tracker_app.data.Ledger
import com.example.expense_tracker_app.data.SettingKeys
import kotlinx.coroutines.flow.collectLatest

@Composable
fun App(vm: AppViewModel, activity: MainActivity) {
    val user by vm.user.collectAsStateWithLifecycle()
    val ledger by vm.ledger.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        vm.notes.collectLatest { note ->
            val result = snackbar.showSnackbar(note.text, if (note.undo != null) "Undo" else null, duration = if (note.undo != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) note.undo?.let(vm::undo)
        }
    }
    Box(Modifier.fillMaxSize().background(Cream)) {
        val data = ledger
        when {
            user == null -> AuthScreens(vm, activity)
            vm.locked -> LockScreen(vm, activity, user!!)
            data == null -> Box(Modifier.fillMaxSize().background(SkyTop), Alignment.Center) { CircularProgressIndicator(color = Blue) }
            data.setting(SettingKeys.SETUP_DONE) == null -> { SetupScreens(vm, activity, data, user!!); Panels(vm, data) }
            vm.settingsOpen -> { SettingsScreen(vm, activity, data, user!!); Panels(vm, data) }
            else -> { Main(vm, data); Panels(vm, data) }
        }
        // Above the navigation bar, so it never covers a heading.
        val overBar = user != null && !vm.locked && !vm.settingsOpen && data?.setting(SettingKeys.SETUP_DONE) != null
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (overBar) 88.dp else 8.dp))
    }
}

@Composable
private fun Main(vm: AppViewModel, ledger: Ledger) {
    BackHandler(vm.tab != Tab.HOME) { vm.tab = Tab.HOME }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            when (vm.tab) {
                Tab.HOME -> HomeScreen(vm, ledger)
                Tab.TRANSACTIONS -> TransactionsScreen(vm, ledger)
                Tab.PLAN -> PlanScreen(vm, ledger)
                Tab.INSIGHTS -> InsightsScreen(vm, ledger)
            }
        }
        NavBar(vm)
    }
}

@Composable
private fun NavBar(vm: AppViewModel) = Box(Modifier.fillMaxWidth().background(if (vm.tab == Tab.TRANSACTIONS) Color(0xFF5F90AA) else Cream)) {
    Row(
        Modifier.fillMaxWidth().background(Navy, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).navigationBarsPadding().height(80.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab.entries.forEachIndexed { i, tab ->
            if (i == 2) Box(Modifier.weight(1f), Alignment.Center) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(Amber).clickable(role = Role.Button) { vm.panel = Panel.Add }, Alignment.Center) {
                    Glyph("add", "Add a payment", 26.dp, stroke = 2.4f)
                }
            }
            val on = vm.tab == tab
            Column(
                Modifier.weight(1f).height(56.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Tab) { vm.tab = tab }.semantics { selected = on },
                Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Glyph(tab.icon, tint = if (on) Color.White else NavIdle, stroke = if (on) 2.4f else 1.8f)
                Text(tab.label, style = Type.nav, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, color = if (on) Color.White else NavIdle, maxLines = 1, softWrap = false)
            }
        }
    }
}
