package com.phonefuturist.labs.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import com.phonefuturist.labs.account.AuthLinks
import androidx.lifecycle.viewmodel.compose.viewModel
import com.phonefuturist.labs.bench.BenchState
import com.phonefuturist.labs.bench.BenchViewModel

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Bench("Bench", Icons.Rounded.Speed),
    Compare("Compare", Icons.Rounded.Leaderboard),
    Labs("Labs", Icons.Rounded.Science),
}

/** Screens reachable from a tab. Inspector is opened from Home and Labs. */
enum class Screen { Inspector, Account, Display, Throttle, Battery, Network, Chips, Volume, Camera }

@Composable
fun PfApp(windowSize: WindowSizeClass) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var screen by rememberSaveable { mutableStateOf<Screen?>(null) }
    BackHandler(enabled = screen != null || tab != Tab.Home) {
        if (screen != null) screen = null else tab = Tab.Home
    }
    val open: (Screen) -> Unit = { screen = it }
    val bench: BenchViewModel = viewModel()
    val benchState by bench.state.collectAsState()
    val runBench: () -> Unit = { tab = Tab.Bench; screen = null; bench.start() }
    val openAccount by AuthLinks.openAccount.collectAsState()
    LaunchedEffect(openAccount) { if (openAccount) { screen = Screen.Account; AuthLinks.openAccount.value = false } }
    val large = windowSize.widthSizeClass != WindowWidthSizeClass.Compact

    if (screen == Screen.Display) {
        // Test patterns take the whole screen: no navigation, no system bars.
        DisplayTestScreen(onExit = { screen = null })
        return
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (large) {
            // Foldables and tablets: Material navigation rail on the left, list-detail content.
            Row(Modifier.fillMaxSize()) {
                NavigationRail(
                    modifier = Modifier.statusBarsPadding(),
                    containerColor = MaterialTheme.colorScheme.background,
                    header = {
                        FloatingActionButton(onClick = runBench, containerColor = MaterialTheme.colorScheme.primary) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Run PF Bench")
                        }
                    },
                ) {
                    Spacer(Modifier.height(12.dp))
                    Tab.entries.forEach { t ->
                        NavigationRailItem(
                            selected = tab == t && screen == null,
                            onClick = { tab = t; screen = null },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.label) },
                        )
                    }
                }
                Box(Modifier.weight(1f).statusBarsPadding()) { Content(tab, screen, open, bench, runBench, large = true) }
            }
        } else {
            // Phones: content full height, the pill floats above it. No blur, hidden during tests.
            Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().statusBarsPadding()) { Content(tab, screen, open, bench, runBench, large = false) }
                // The pill hides while a test runs so nothing competes with it.
                if (screen == null && benchState !is BenchState.Running) {
                    FloatingPill(
                        current = tab,
                        onSelect = { tab = it },
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Content(tab: Tab, screen: Screen?, open: (Screen) -> Unit, bench: BenchViewModel, runBench: () -> Unit, large: Boolean) {
    AnimatedContent(targetState = screen to tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { (s, t) ->
        when {
            s == Screen.Inspector -> InspectorScreen(large = large)
            s == Screen.Account -> AccountScreen()
            s == Screen.Throttle -> ThrottleScreen()
            s == Screen.Battery -> BatteryScreen()
            s == Screen.Network -> NetworkScreen()
            s == Screen.Chips -> ChipsScreen()
            s == Screen.Volume -> VolumeScreen()
            s == Screen.Camera -> CameraXrayScreen()
            t == Tab.Home -> HomeScreen(open = open, onRunBench = runBench, large = large)
            t == Tab.Bench -> BenchScreen(bench, large = large)
            t == Tab.Compare -> LeaderboardScreen()
            else -> LabsScreen(open = open)
        }
    }
}

@Composable
private fun FloatingPill(current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
    ) {
        Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Tab.entries.forEach { t ->
                val on = t == current
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .semantics { role = Role.Tab; selected = on }
                        .clickable { onSelect(t) }
                        .padding(horizontal = if (on) 16.dp else 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        t.icon,
                        contentDescription = if (on) null else t.label,
                        tint = if (on) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    if (on) Text(t.label, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
