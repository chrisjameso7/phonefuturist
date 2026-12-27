package com.phonefuturist.labs.ui

import com.kyant.backdrop.backdrops.layerBackdrop
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import com.phonefuturist.labs.i18n.I18n
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Bench("Bench", Icons.Rounded.Speed),
    Compare("Compare", Icons.Rounded.Leaderboard),
    Labs("Labs", Icons.Rounded.Science),
}

/** Screens reachable from a tab. Inspector is opened from Home and Labs. */
enum class Screen { Settings, Pro, Passport, Inspector, Account, Display, Throttle, Battery, Network, Chips, Volume, Camera, Language, Fingerprint, Flight, Thermal, Licences, DisplayLab, CameraLab, CameraScore, CameraSpecs, CameraSpeed, CameraVideo, CameraSharpness }

@Composable
fun PfApp() {
    // Back goes to the page you came from: screens stack on top of each other, and tabs remember
    // the order you visited them in. Saved as names so it survives rotation and process death.
    var stackNames by rememberSaveable { mutableStateOf("") }
    var tabNames by rememberSaveable { mutableStateOf("Home") }
    val stack = stackNames.split(',').filter { it.isNotEmpty() }.mapNotNull { n -> Screen.entries.firstOrNull { it.name == n } }
    val tabs = tabNames.split(',').mapNotNull { n -> Tab.entries.firstOrNull { it.name == n } }.ifEmpty { listOf(Tab.Home) }
    val screen = stack.lastOrNull()
    val tab = tabs.last()
    fun setStack(l: List<Screen>) { stackNames = l.joinToString(",") { it.name } }
    val open: (Screen) -> Unit = { s -> if (stack.lastOrNull() != s) setStack((stack - s) + s) }
    val back: () -> Unit = { if (stack.isNotEmpty()) setStack(stack.dropLast(1)) else if (tabs.size > 1) tabNames = tabs.dropLast(1).joinToString(",") { it.name } }
    val selectTab: (Tab) -> Unit = { t -> setStack(emptyList()); if (t != tab) tabNames = ((tabs - t) + t).joinToString(",") { it.name } }
    BackHandler(enabled = stack.isNotEmpty() || tabs.size > 1, onBack = back)
    val bench: BenchViewModel = viewModel()
    val benchState by bench.state.collectAsState()
    val runBench: () -> Unit = { selectTab(Tab.Bench); bench.start() }
    val openAccount by AuthLinks.openAccount.collectAsState()
    val crashContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(screen, tab) { com.phonefuturist.labs.crash.CrashReports.setScreen(crashContext, screen?.name ?: tab.name) }
    val openScreen by AuthLinks.openScreen.collectAsState()
    LaunchedEffect(openScreen) {
        openScreen?.let { n -> val t = Tab.entries.firstOrNull { it.name == n }; if (t != null) selectTab(t) else Screen.entries.firstOrNull { it.name == n }?.let { open(it) }; AuthLinks.openScreen.value = null }
    }
    // Ask once, the first time a test starts, so the live progress can show outside the app.
    val live by com.phonefuturist.labs.run.LiveRun.live.collectAsState()
    val notifyAsk = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(live != null) {
        if (live != null && android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            notifyAsk.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val proSession by com.phonefuturist.labs.account.AccountRepository.get(ctx).session.collectAsState()
    LaunchedEffect(proSession?.userId) { com.phonefuturist.labs.pro.Pro.refresh(); com.phonefuturist.labs.pro.Pro.syncAccount() }
    LaunchedEffect(openAccount) { if (openAccount) { open(Screen.Account); AuthLinks.openAccount.value = false } }

    if (screen == Screen.Display) {
        // Test patterns take the whole screen: no navigation, no system bars.
        DisplayTestScreen(onExit = back)
        return
    }
    // Arabic reads right to left: mirror the whole layout.
    val dir = if (I18n.current.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val shape = rememberWindowShape()
    val camera = screen in cameraScreens
    // Two panes: the tab stays on one side and what you open shows on the other. PF Bench has its own
    // two columns, PF Volume needs the whole screen, and a half-open phone gives the camera its top half.
    val alone = screen == null && tab == Tab.Bench || screen == Screen.Volume || shape.tabletop && camera
    val listShown = shape.twoPane && !alone
    val listWidth = shape.listWidth(rtl = dir == LayoutDirection.Rtl)
    val hasScore = remember(tab, screen) { com.phonefuturist.labs.fingerprint.LabStore.camera(ctx) != null }
    val page = screen ?: if (!shape.twoPane) null else when (tab) {
        Tab.Home -> if (hasScore) Screen.CameraScore else Screen.CameraLab
        Tab.Labs -> Screen.CameraLab
        Tab.Compare -> Screen.Chips
        Tab.Bench -> null
    }
    val pageWidth = if (listShown) shape.width - listWidth else shape.width
    CompositionLocalProvider(LocalLayoutDirection provides dir, LocalWindowShape provides shape) {
    WhatsNewDialog()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        // Content runs full height and the pill floats above it as frosted glass that blurs
        // whatever scrolls underneath. Hidden during tests.
        val hazeState = remember { HazeState() }
        // Android 13+: the page is recorded as a backdrop so the tab bar can refract it (real Liquid Glass).
        val liquid = com.phonefuturist.labs.ui.liquid.LiquidGlassSupported
        val pageBackdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
        Box(Modifier.fillMaxSize()) {
            // One layout for every shape, so folding or turning the phone keeps the open page and its test going.
            Row(
                Modifier.fillMaxSize()
                    .then(if (liquid) Modifier.layerBackdrop(pageBackdrop) else Modifier.haze(hazeState))
                    .background(MaterialTheme.colorScheme.background).statusBarsPadding()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            ) {
                AnimatedVisibility(visible = listShown, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
                    CompositionLocalProvider(LocalOpenPage provides page) {
                        // A choice from the list replaces the open page instead of piling up behind it.
                        Box(Modifier.width(listWidth).fillMaxHeight()) { Content(null, tab, 0, { setStack(listOf(it)) }, back, bench, runBench, wide = false) }
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    // Long lines are hard to read, so one-column pages stop growing on tablets.
                    val ownColumns = alone && !camera || page == Screen.Inspector && pageWidth >= 700.dp
                    Box(Modifier.widthIn(max = if (ownColumns || shape.tabletop) Dp.Infinity else 640.dp).fillMaxSize()) {
                        Content(page, tab, stack.size, open, back, bench, runBench, wide = shape.twoPane && ownColumns)
                    }
                }
            }
            // The pill and the island stay on the list side, away from the fold and the open page.
            Box(Modifier.fillMaxHeight().then(if (shape.twoPane) Modifier.width(listWidth) else Modifier.fillMaxSize())) {
                // The island: a test running somewhere else in the app.
                val l = live
                val onRunScreen = l != null && ((l.screen == "Bench" && tab == Tab.Bench && screen == null) || screen?.name == l.screen)
                androidx.compose.animation.AnimatedVisibility(
                    visible = l != null && !onRunScreen,
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 6.dp),
                    enter = fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.6f),
                    exit = fadeOut() + androidx.compose.animation.scaleOut(targetScale = 0.6f),
                ) {
                    if (l != null) RunIsland(l) { if (l.screen == "Bench") selectTab(Tab.Bench) else Screen.entries.firstOrNull { it.name == l.screen }?.let(open) }
                }
                // The pill hides while a test runs so nothing competes with it.
                androidx.compose.animation.AnimatedVisibility(
                    visible = (screen == null || listShown) && benchState !is BenchState.Running,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically(spring(dampingRatio = 0.75f, stiffness = 380f)) { it * 2 } + fadeIn(),
                    exit = slideOutVertically(spring(dampingRatio = 1f, stiffness = 500f)) { it * 2 } + fadeOut(),
                ) {
                    if (liquid) {
                        com.phonefuturist.labs.ui.liquid.LiquidTabBar(
                            backdrop = pageBackdrop,
                            tabs = Tab.entries.map { com.phonefuturist.labs.ui.liquid.LiquidTab(it.label, it.icon) },
                            selected = tab.ordinal,
                            onSelect = { selectTab(Tab.entries[it]) },
                            modifier = Modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
                        )
                    } else {
                        FloatingPill(
                            haze = hazeState,
                            current = tab,
                            onSelect = selectTab,
                            modifier = Modifier.navigationBarsPadding().padding(bottom = 16.dp),
                        )
                    }
                }
            }
        }
    }
    }
}

private val cameraScreens = setOf(Screen.CameraScore, Screen.CameraSpeed, Screen.CameraVideo, Screen.CameraSharpness)

/** Black capsule at the top while a test runs in the background: progress ring, test and percent. */
@Composable
private fun RunIsland(l: com.phonefuturist.labs.run.LiveRun.Live, onClick: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(Color.Black).clickable(onClick = onClick)
            .padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        androidx.compose.material3.CircularProgressIndicator(
            progress = { l.progress }, modifier = Modifier.size(18.dp), strokeWidth = 2.5.dp,
            color = MaterialTheme.colorScheme.primary, trackColor = Color.White.copy(alpha = 0.15f),
        )
        Text("${com.phonefuturist.labs.i18n.I18n.t(l.test)} · ${Math.round(l.progress * 100)}%", color = Color.White, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

private data class Nav(val screen: Screen?, val tab: Tab, val depth: Int)

@Composable
private fun Content(screen: Screen?, tab: Tab, depth: Int, open: (Screen) -> Unit, back: () -> Unit, bench: BenchViewModel, runBench: () -> Unit, wide: Boolean) {
    AnimatedContent(
        targetState = Nav(screen, tab, depth),
        transitionSpec = {
            val from = initialState
            val to = targetState
            val dir = when {
                to.depth > from.depth -> 1                           // opening a screen: push from the right
                to.depth < from.depth -> -1                          // going back: pop to the right
                to.screen != null || from.screen != null -> 1
                else -> if (to.tab.ordinal >= from.tab.ordinal) 1 else -1 // tabs slide the way you moved
            }
            val slide = spring<IntOffset>(dampingRatio = 0.9f, stiffness = 420f)
            val fade = spring<Float>(dampingRatio = 1f, stiffness = 500f)
            (slideInHorizontally(slide) { w -> dir * w / 4 } + fadeIn(fade) + scaleIn(fade, initialScale = 0.98f)) togetherWith
                (slideOutHorizontally(slide) { w -> -dir * w / 6 } + fadeOut(fade))
        },
        label = "screen",
    ) { (s, t, d) ->
      androidx.compose.runtime.CompositionLocalProvider(LocalBack provides (if (d > 0) back else null)) {
        when {
            s == Screen.Inspector -> InspectorScreen(large = wide)
            s == Screen.Account -> AccountScreen(open)
            s == Screen.Throttle -> ThrottleScreen()
            s == Screen.Battery -> BatteryScreen()
            s == Screen.Network -> NetworkScreen()
            s == Screen.Chips -> ChipsScreen()
            s == Screen.Volume -> VolumeScreen()
            s == Screen.Camera -> ProGate(com.phonefuturist.labs.pro.ProFeature.CameraXray, "Camera X-ray", "See how much your camera app processes photos.") { CameraXrayScreen() }
            s == Screen.CameraLab -> CameraLabScreen(open)
            s == Screen.CameraScore -> CameraScoreScreen(open)
            s == Screen.CameraSpecs -> CameraSpecsScreen()
            s == Screen.CameraSpeed -> ProGate(com.phonefuturist.labs.pro.ProFeature.CameraSpeed, "Camera speed", "Start-up, focus, shutter lag and shot to shot, measured.") { CameraSpeedScreen() }
            s == Screen.CameraVideo -> ProGate(com.phonefuturist.labs.pro.ProFeature.CameraVideo, "Video", "The real frame rate, dropped frames and bitrate of any video mode.") { CameraVideoScreen() }
            s == Screen.CameraSharpness -> ProGate(com.phonefuturist.labs.pro.ProFeature.CameraSharpness, "Sharpness and noise", "The finest detail your camera resolves.") { CameraSharpnessScreen() }
            s == Screen.Language -> LanguageScreen()
            s == Screen.Pro -> ProScreen(open)
            s == Screen.Settings -> SettingsScreen(open)
            s == Screen.Passport -> PassportScreen()
            s == Screen.Fingerprint -> FingerprintScreen()
            s == Screen.Flight -> FlightScreen()
            s == Screen.Thermal -> ThermalScreen(open)
            s == Screen.Licences -> LicencesScreen()
            s == Screen.DisplayLab -> DisplayLabScreen()
            t == Tab.Home -> HomeScreen(open = open, onRunBench = runBench)
            t == Tab.Bench -> BenchScreen(bench, large = wide)
            t == Tab.Compare -> LeaderboardScreen()
            else -> LabsScreen(open = open)
        }
      }
    }
}

@Composable
private fun FloatingPill(haze: HazeState, current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier
            .clip(CircleShape)
            .frosted(haze)
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), CircleShape),
        shape = CircleShape,
        color = Color.Transparent,
    ) {
        Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Tab.entries.forEach { t ->
                val on = t == current
                val press = remember { MutableInteractionSource() }
                val pressed by press.collectIsPressedAsState()
                val scale by animateFloatAsState(if (pressed) 0.92f else 1f, spring(dampingRatio = 0.6f, stiffness = 600f), label = "press")
                val bg by animateColorAsState(if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent, spring(stiffness = 400f), label = "bg")
                val tint by animateColorAsState(if (on) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurfaceVariant, spring(stiffness = 400f), label = "tint")
                Row(
                    modifier = Modifier
                        .graphicsLayer { scaleX = scale; scaleY = scale }
                        .clip(CircleShape)
                        .background(bg)
                        .semantics { role = Role.Tab; selected = on }
                        .clickable(interactionSource = press, indication = null) { onSelect(t) }
                        .animateContentSize(spring(dampingRatio = 0.8f, stiffness = 420f))
                        .padding(horizontal = if (on) 16.dp else 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(t.icon, contentDescription = if (on) null else t.label, tint = tint, modifier = Modifier.size(22.dp))
                    AnimatedVisibility(
                        visible = on,
                        enter = fadeIn(spring(stiffness = 400f)) + expandHorizontally(spring(dampingRatio = 0.85f, stiffness = 420f)),
                        exit = fadeOut(spring(stiffness = 600f)) + shrinkHorizontally(spring(dampingRatio = 1f, stiffness = 600f)),
                    ) {
                        Text(t.label, Modifier.padding(start = 8.dp), color = tint, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
    }
}
