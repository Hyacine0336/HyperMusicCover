package com.os4.musiccover.ui.nav

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.os4.musiccover.MainScreen
import com.os4.musiccover.R
import com.os4.musiccover.app.AppPicker
import com.os4.musiccover.app.FpQuickPage
import com.os4.musiccover.app.MiniPlayerPage
import com.os4.musiccover.app.ShortcutPicker
import com.os4.musiccover.app.TransitPage
import com.os4.musiccover.ui.screen.about.AboutPageContent
import com.os4.musiccover.ui.screen.about.CreditsPageContent
import com.os4.musiccover.ui.screen.about.HelpPageContent
import com.os4.musiccover.ui.screen.about.LicensePageContent
import com.os4.musiccover.ui.screen.donate.DonatePageContent
import com.os4.musiccover.ui.screen.features.CoverPageView
import com.os4.musiccover.ui.screen.features.LyricStylePageView
import com.os4.musiccover.ui.screen.features.ShadePageView
import com.os4.musiccover.ui.screen.settings.ThemePageView
import com.os4.musiccover.ui.util.LocalIsWideScreen
import com.os4.musiccover.ui.util.LocalRailOverlayStart
import com.os4.musiccover.ui.util.LocalTopBarCenterObstructionStart
import com.os4.musiccover.ui.util.LocalTopBarTitleAlpha
import com.os4.musiccover.ui.util.LocalUseGlassRail
import com.os4.musiccover.ui.util.isInMultiWindowMode
import com.os4.musiccover.ui.util.rememberBlurBackdrop
import com.os4.musiccover.ui.util.rememberExpandNavigationRail
import com.os4.musiccover.ui.util.rememberIsWideScreen
import com.os4.musiccover.updater.UpdateCheck
import kotlinx.coroutines.delay
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.NavigationRailValue
import top.yukonga.miuix.kmp.basic.rememberNavigationRailState
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassNavigationRail
import top.yukonga.miuix.kmp.glass.GlassNavigationRailDefaults
import top.yukonga.miuix.kmp.glass.rememberGlassNavigationRailState
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ControlCenter
import top.yukonga.miuix.kmp.icon.symbol.HomeScreen
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.LockScreen
import top.yukonga.miuix.kmp.icon.symbol.Music1
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The app's one window: the pager stays the root entry, and every sub-page is a route over it.
 *
 * This replaced the Activity-per-screen arrangement. The reason for that arrangement was the
 * platform transition and back handling; miuix's navigation host provides both here, and unlike
 * separate windows it can show the page underneath while a swipe is in flight - which is what
 * makes the horizontal swipe-back follow the finger instead of revealing a blank window.
 *
 * Swipe-back is on unconditionally (there is no setting for it), on every entry but the root.
 */
@Composable
internal fun AppNavHost(
    themeMode: ColorSchemeMode,
    cardGlass: Boolean,
    isFloatingNavbar: Boolean,
    isLiquidGlass: Boolean,
    isBlurEnabled: Boolean,
    useOs4Ui: Boolean,
    settingsEpoch: Int,
    onThemeModeChange: (ColorSchemeMode) -> Unit,
    onCardGlassChange: (Boolean) -> Unit,
    onFloatingNavbarChange: (Boolean) -> Unit,
    onLiquidGlassChange: (Boolean) -> Unit,
    onBlurEnabledChange: (Boolean) -> Unit,
    onUseOs4UiChange: (Boolean) -> Unit,
    onShowWelcome: () -> Unit,
) {
    val backStack = rememberSaveable(saver = NavStackSaver) { navBackStackOf(Route.Main) }
    val pagerState = rememberPagerState(pageCount = { 2 })
    val mainPager = rememberMainPagerController(pagerState)

    var hasUpdate by remember { mutableStateOf(UpdateCheck.result != null) }
    LaunchedEffect(settingsEpoch) {
        hasUpdate = UpdateCheck.result != null
        repeat(120) {
            if (hasUpdate || UpdateCheck.isFresh()) return@LaunchedEffect
            delay(500)
            hasUpdate = UpdateCheck.result != null
        }
    }

    fun push(route: Route) {
        // A second click before the transition starts would otherwise put the same key on the
        // stack twice, which NavDisplay rejects outright.
        if (backStack.lastOrNull() == route) return
        backStack.add(route)
    }

    fun pop() {
        if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
    }

    fun popTo(route: Route) {
        while (backStack.size > 1 && backStack.lastOrNull() != route) {
            backStack.removeAt(backStack.lastIndex)
        }
    }

    fun openFromRail(route: Route) {
        if (backStack.lastOrNull() == route) return
        if (backStack.size > 1) popTo(Route.Main)
        push(route)
    }

    // The pages that re-ask the module when they come back to the front used the Activity
    // onResume for that. There is no onResume per route now, so the host counts a pop back onto
    // a route - and only a pop: a push must not re-query the page being covered.
    val resumeCounts = remember { mutableStateMapOf<NavKey, Int>() }
    val lastSize = remember { intArrayOf(backStack.size) }
    LaunchedEffect(backStack.size) {
        if (backStack.size < lastSize[0]) {
            backStack.lastOrNull()?.let { resumeCounts[it] = (resumeCounts[it] ?: 0) + 1 }
        }
        lastSize[0] = backStack.size
    }

    fun resumeKey(route: Route): Int = resumeCounts[route] ?: 0

    // What the fingerprint pickers answered. The route stack carries the choice back to FpQuick,
    // which adds it to the slot it was opening; the picker routes themselves are transient.
    var pickedEntry by remember { mutableStateOf<JSONObject?>(null) }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val swipeDismiss = if (rtl) NavSwipeDirection.RightToLeft else NavSwipeDirection.LeftToRight
    val isWideScreen = rememberIsWideScreen()
    val useGlassRail = isWideScreen && useOs4Ui
    val expandRail = rememberExpandNavigationRail()
    val glassRailState = rememberGlassNavigationRailState(initialExpanded = expandRail)
    LaunchedEffect(expandRail) { glassRailState.expanded = expandRail }
    LaunchedEffect(useGlassRail, glassRailState.expanded) {
        mainPager.snapTransitions = useGlassRail && glassRailState.expanded
    }
    val sidebarBackdrop = if (useGlassRail) rememberBlurBackdrop() else null
    val overlayStart: () -> Dp = remember(useGlassRail, glassRailState) {
        if (useGlassRail) {
            { (GlassNavigationRailDefaults.Margin + GlassNavigationRailDefaults.ExpandedWidth) * glassRailState.progress }
        } else {
            { 0.dp }
        }
    }
    val primaryTitleAlpha: () -> Float = remember(useGlassRail, glassRailState) {
        if (useGlassRail) { { glassRailState.progress } } else { { 1f } }
    }
    val centerObstructionStart: () -> Dp = remember(useGlassRail, glassRailState) {
        if (useGlassRail) {
            {
                if (!glassRailState.expanded && glassRailState.collapsedWidth > 0.dp) {
                    glassRailState.collapsedStart
                } else {
                    Dp.Unspecified
                }
            }
        } else {
            { Dp.Unspecified }
        }
    }

    val homeLabel = stringResource(R.string.tab_home)
    val settingsLabel = stringResource(R.string.tab_settings)
    val coverLabel = stringResource(R.string.features_cover_title)
    val miniLabel = stringResource(R.string.mini_page_title)
    val shadeLabel = stringResource(R.string.features_shade_title)
    val themeLabel = stringResource(R.string.settings_theme)
    val aboutLabel = stringResource(R.string.about)

    val homeIcon = remember { MiuixIcons.Symbol.HomeScreen.toImageVector() }
    val settingsIcon = remember { MiuixIcons.Symbol.Settings.toImageVector() }
    val coverIcon = remember { MiuixIcons.Symbol.Music1.toImageVector() }
    val miniIcon = remember { MiuixIcons.Symbol.LockScreen.toImageVector() }
    val shadeIcon = remember { MiuixIcons.Symbol.ControlCenter.toImageVector() }
    val themeIcon = remember { MiuixIcons.Symbol.Theme.toImageVector() }
    val aboutIcon = remember { MiuixIcons.Symbol.Info.toImageVector() }

    val primaryItems = remember(homeLabel, settingsLabel, hasUpdate) {
        listOf(
            GlassNavigationItem(icon = homeIcon, label = homeLabel),
            GlassNavigationItem(
                icon = settingsIcon,
                label = settingsLabel,
                badge = if (hasUpdate) ({ Badge() }) else null,
            ),
        )
    }
    val secondaryRoutes = remember {
        listOf(Route.Cover, Route.MiniPlayer, Route.Shade, Route.Theme, Route.About)
    }
    val secondaryItems = remember(coverLabel, miniLabel, shadeLabel, themeLabel, aboutLabel) {
        listOf(
            GlassNavigationItem(icon = coverIcon, label = coverLabel),
            GlassNavigationItem(icon = miniIcon, label = miniLabel),
            GlassNavigationItem(icon = shadeIcon, label = shadeLabel),
            GlassNavigationItem(icon = themeIcon, label = themeLabel),
            GlassNavigationItem(icon = aboutIcon, label = aboutLabel),
        )
    }
    val currentRoute = backStack.lastOrNull()
    val railSelectedIndex = when (currentRoute) {
        Route.Main -> mainPager.selectedPage
        else -> {
            val sec = secondaryRoutes.indexOf(currentRoute)
            if (sec >= 0) primaryItems.size + sec else -1
        }
    }
    val navCornerRadius = if (isInMultiWindowMode()) 0.dp else rememberNavSystemCornerRadius()
    val navEffects = NavDisplayEffects(
        enableCornerClip = true,
        cornerClipRadius = navCornerRadius,
        dimAmount = 0.5f,
        backdropColor = MiuixTheme.colorScheme.surface,
    )

    CompositionLocalProvider(
        LocalIsWideScreen provides isWideScreen,
        LocalUseGlassRail provides useGlassRail,
        LocalRailOverlayStart provides overlayStart,
        LocalTopBarCenterObstructionStart provides centerObstructionStart,
    ) {
        Row(Modifier.fillMaxSize()) {
            if (isWideScreen && !useGlassRail) {
                val os3RailState = rememberNavigationRailState(
                    initialValue = if (expandRail) NavigationRailValue.Expanded else NavigationRailValue.Collapsed,
                )
                LaunchedEffect(expandRail) {
                    if (expandRail) os3RailState.expand() else os3RailState.collapse()
                }
                NavigationRail(
                    modifier = Modifier.background(MiuixTheme.colorScheme.surface),
                    state = os3RailState,
                ) {
                    NavigationRailItem(
                        selected = railSelectedIndex == 0,
                        onClick = {
                            if (backStack.size > 1) popTo(Route.Main)
                            mainPager.animateToPage(0)
                        },
                        icon = homeIcon,
                        label = homeLabel,
                    )
                    NavigationRailItem(
                        selected = railSelectedIndex == 1,
                        onClick = {
                            if (backStack.size > 1) popTo(Route.Main)
                            mainPager.animateToPage(1)
                        },
                        icon = settingsIcon,
                        label = settingsLabel,
                        badge = if (hasUpdate) ({ Badge() }) else null,
                    )
                    secondaryRoutes.forEachIndexed { idx, route ->
                        val item = secondaryItems[idx]
                        NavigationRailItem(
                            selected = railSelectedIndex == primaryItems.size + idx,
                            onClick = { openFromRail(route) },
                            icon = item.icon,
                            label = item.label.orEmpty(),
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (useGlassRail) Modifier.background(MiuixTheme.colorScheme.surface) else Modifier)
                    .then(if (isWideScreen) Modifier.clipToBounds() else Modifier),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (sidebarBackdrop != null) Modifier.layerBackdrop(sidebarBackdrop) else Modifier),
                ) {
                    NavDisplay(
                        backStack = backStack,
                        modifier = Modifier.fillMaxSize(),
                        onBack = { pop() },
                        transition = NavTransitions.MiuixDefault,
                        effects = navEffects,
                    ) {
                        entry<Route.Main>(swipeDismiss = NavSwipeDirection.None) {
                            CompositionLocalProvider(LocalTopBarTitleAlpha provides primaryTitleAlpha) {
                                MainScreen(
                                    themeMode = themeMode,
                                    isFloatingNavbar = isFloatingNavbar,
                                    isLiquidGlass = isLiquidGlass,
                                    isBlurEnabled = isBlurEnabled,
                                    resumeKey = settingsEpoch + resumeKey(Route.Main),
                                    backEnabled = backStack.size == 1,
                                    mainPager = mainPager,
                                    hasUpdate = hasUpdate,
                                    onNavigate = { push(it) },
                                    onThemeModeChange = onThemeModeChange,
                                    onFloatingNavbarChange = onFloatingNavbarChange,
                                    onLiquidGlassChange = onLiquidGlassChange,
                                    onBlurEnabledChange = onBlurEnabledChange,
                                    onShowWelcome = onShowWelcome,
                                )
                            }
                        }

            entry<Route.About>(swipeDismiss = swipeDismiss) {
                AboutPageContent(
                    onBack = { pop() },
                    openLicensePage = { push(Route.License) },
                    openCreditsPage = { push(Route.Credits) },
                    isBlurEnabled = isBlurEnabled,
                    isCurrent = { backStack.lastOrNull() == Route.About },
                )
            }

            entry<Route.Help>(swipeDismiss = swipeDismiss) {
                HelpPageContent(onBack = { pop() }, isBlurEnabled = isBlurEnabled)
            }

            entry<Route.License>(swipeDismiss = swipeDismiss) {
                LicensePageContent(onBack = { pop() }, isBlurEnabled = isBlurEnabled)
            }

            entry<Route.Credits>(swipeDismiss = swipeDismiss) {
                CreditsPageContent(onBack = { pop() }, isBlurEnabled = isBlurEnabled)
            }

            entry<Route.Donate>(swipeDismiss = swipeDismiss) {
                DonatePageContent(onBack = { pop() }, isBlurEnabled = isBlurEnabled)
            }

            entry<Route.Theme>(swipeDismiss = swipeDismiss) {
                ThemePageView(
                    currentMode = themeMode,
                    onModeChange = onThemeModeChange,
                    useOs4Ui = useOs4Ui,
                    os4Supported = isRuntimeShaderSupported(),
                    onUseOs4UiChange = onUseOs4UiChange,
                    cardGlass = cardGlass,
                    onCardGlassChange = onCardGlassChange,
                    isFloatingNavbar = isFloatingNavbar,
                    onFloatingNavbarChange = onFloatingNavbarChange,
                    isLiquidGlass = isLiquidGlass,
                    onLiquidGlassChange = onLiquidGlassChange,
                    isBlurEnabled = isBlurEnabled,
                    onBlurEnabledChange = onBlurEnabledChange,
                    onBack = { pop() },
                )
            }

            entry<Route.Cover>(swipeDismiss = swipeDismiss) {
                CoverPageView(
                    isBlurEnabled = isBlurEnabled,
                    refreshKey = settingsEpoch + resumeKey(Route.Cover),
                    onBack = { pop() },
                    onOpenLyricStyle = { push(Route.LyricStyle) },
                )
            }

            entry<Route.LyricStyle>(swipeDismiss = swipeDismiss) {
                LyricStylePageView(
                    isBlurEnabled = isBlurEnabled,
                    refreshKey = settingsEpoch + resumeKey(Route.LyricStyle),
                    onBack = { pop() },
                )
            }

            entry<Route.Shade>(swipeDismiss = swipeDismiss) {
                ShadePageView(
                    isBlurEnabled = isBlurEnabled,
                    refreshKey = settingsEpoch + resumeKey(Route.Shade),
                    onBack = { pop() },
                )
            }

            entry<Route.MiniPlayer>(swipeDismiss = swipeDismiss) {
                MiniPlayerPage(
                    blur = isBlurEnabled,
                    refreshKey = settingsEpoch + resumeKey(Route.MiniPlayer),
                    onBack = { pop() },
                )
            }

            entry<Route.Transit>(swipeDismiss = swipeDismiss) {
                TransitPage(
                    blur = isBlurEnabled,
                    refreshKey = settingsEpoch + resumeKey(Route.Transit),
                    onBack = { pop() },
                )
            }

            entry<Route.FpQuick>(swipeDismiss = swipeDismiss) {
                FpQuickPage(
                    blur = isBlurEnabled,
                    refreshKey = settingsEpoch + resumeKey(Route.FpQuick),
                    onBack = { pop() },
                    onPickApp = { forShortcut -> push(Route.FpAppPick(forShortcut)) },
                    pickedEntry = pickedEntry,
                    onPickedEntry = { pickedEntry = null },
                )
            }

            entry<Route.FpAppPick>(swipeDismiss = swipeDismiss) { route ->
                AppPicker(
                    blur = isBlurEnabled,
                    forShortcut = route.forShortcut,
                    onBack = { pop() },
                ) { app ->
                    if (route.forShortcut) {
                        push(Route.FpShortcutPick(app.pkg, app.label))
                    } else {
                        pickedEntry = JSONObject()
                            .put("t", "app")
                            .put("pkg", app.pkg)
                            .put("label", app.label)
                        pop()
                    }
                }
            }

            entry<Route.FpShortcutPick>(swipeDismiss = swipeDismiss) { route ->
                ShortcutPicker(
                    blur = isBlurEnabled,
                    pkg = route.pkg,
                    onBack = { pop() },
                ) { shortcut ->
                    pickedEntry = JSONObject()
                        .put("t", "shortcut")
                        .put("pkg", route.pkg)
                        .put("id", shortcut.id)
                        .put("label", shortcut.label)
                        .put("app", route.label)
                    popTo(Route.FpQuick)
                }
            }
        }
            if (useGlassRail) {
                GlassNavigationRail(
                    items = primaryItems,
                    selectedIndex = railSelectedIndex,
                    onSelect = { index ->
                        if (index < primaryItems.size) {
                            if (backStack.size > 1) popTo(Route.Main)
                            mainPager.animateToPage(index)
                        } else {
                            openFromRail(secondaryRoutes[index - primaryItems.size])
                        }
                    },
                    backdrop = sidebarBackdrop,
                    state = glassRailState,
                    secondaryItems = secondaryItems,
                )
            }
        }
    }
    }
    }
}

/**
 * The stack across a configuration change. Routes are small and fixed, so a flat string per entry
 * is enough; the two picker routes are the only ones with arguments.
 */
private val NavStackSaver = Saver<NavBackStack, ArrayList<String>>(
    save = { stack -> ArrayList(stack.map(::encodeRoute)) },
    restore = { encoded ->
        val seed: List<NavKey> = encoded.mapNotNull(::decodeRoute).ifEmpty { listOf(Route.Main) }
        seed.toMutableStateList()
    },
)

private fun encodeRoute(route: NavKey): String = when (route) {
    Route.Main -> "main"
    Route.About -> "about"
    Route.Help -> "help"
    Route.License -> "license"
    Route.Credits -> "credits"
    Route.Donate -> "donate"
    Route.Theme -> "theme"
    Route.Cover -> "cover"
    Route.LyricStyle -> "lyricStyle"
    Route.Shade -> "shade"
    Route.MiniPlayer -> "miniPlayer"
    Route.Transit -> "transit"
    Route.FpQuick -> "fpQuick"
    is Route.FpAppPick -> "fpApp/${route.forShortcut}"
    is Route.FpShortcutPick -> "fpShortcut/${Uri.encode(route.pkg)}/${Uri.encode(route.label)}"
    else -> "main"
}

private fun decodeRoute(encoded: String): Route? {
    val parts = encoded.split('/')
    return when (parts[0]) {
        "main" -> Route.Main
        "about" -> Route.About
        "help" -> Route.Help
        "license" -> Route.License
        "credits" -> Route.Credits
        "donate" -> Route.Donate
        "theme" -> Route.Theme
        "cover" -> Route.Cover
        "lyricStyle" -> Route.LyricStyle
        "shade" -> Route.Shade
        "miniPlayer" -> Route.MiniPlayer
        "transit" -> Route.Transit
        "fpQuick" -> Route.FpQuick
        "fpApp" -> Route.FpAppPick(parts.getOrNull(1)?.toBoolean() ?: false)
        "fpShortcut" -> Route.FpShortcutPick(
            Uri.decode(parts.getOrNull(1).orEmpty()),
            Uri.decode(parts.getOrNull(2).orEmpty()),
        )
        else -> null
    }
}
