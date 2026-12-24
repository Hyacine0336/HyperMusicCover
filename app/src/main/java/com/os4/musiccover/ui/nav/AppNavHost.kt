// Copyright 2025-2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
//
// Adaptive navigation shell adapted from compose-miuix-ui/miuix example `AppContent.kt`.

package com.os4.musiccover.ui.nav

import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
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
import com.os4.musiccover.ui.util.LocalAppPageInsets
import com.os4.musiccover.ui.util.LocalIsWideScreen
import com.os4.musiccover.ui.util.LocalTopAppBarCenterObstructionStart
import com.os4.musiccover.ui.util.LocalTopAppBarTitleAlpha
import com.os4.musiccover.ui.util.LocalTopLayer
import com.os4.musiccover.ui.util.TopLayerHost
import com.os4.musiccover.ui.util.TopLayerState
import com.os4.musiccover.ui.util.isInMultiWindowMode
import com.os4.musiccover.ui.util.rememberAppPageInsets
import com.os4.musiccover.ui.util.rememberBlurBackdrop
import com.os4.musiccover.ui.util.rememberExpandNavigationRail
import com.os4.musiccover.ui.util.rememberIsWideScreen
import com.os4.musiccover.updater.UpdateCheck
import kotlinx.coroutines.delay
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Badge
import top.yukonga.miuix.kmp.basic.HorizontalDivider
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
import top.yukonga.miuix.kmp.nav.core.NavCornerClipMode
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavMotion
import top.yukonga.miuix.kmp.nav.transition.NavSettleSpec
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavTransition
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.navGraphicsTransition
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.time.Duration.Companion.milliseconds

private val DefaultTopAppBarTitleAlpha: () -> Float = { 1f }
private val DefaultTopAppBarCenterObstructionStart: () -> Dp = { Dp.Unspecified }

private val InstantNavTransition: NavTransition = navGraphicsTransition(
    opaqueDepth = 1f,
    dismissDirection = NavSwipeDirection.None,
    motion = NavMotion(
        programmatic = NavSettleSpec.Tween(durationMillis = 0, easing = LinearEasing),
    ),
) {}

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

    var suppressNavTransition by remember { mutableStateOf(false) }
    LaunchedEffect(backStack.size, backStack.lastOrNull()) {
        if (suppressNavTransition) {
            delay(50.milliseconds)
            suppressNavTransition = false
        }
    }

    fun push(route: Route) {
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
        suppressNavTransition = true
        if (backStack.size > 1) popTo(Route.Main)
        push(route)
    }

    val resumeCounts = remember { mutableStateMapOf<NavKey, Int>() }
    val lastSize = remember { intArrayOf(backStack.size) }
    LaunchedEffect(backStack.size) {
        if (backStack.size < lastSize[0]) {
            backStack.lastOrNull()?.let { resumeCounts[it] = (resumeCounts[it] ?: 0) + 1 }
        }
        lastSize[0] = backStack.size
    }

    fun resumeKey(route: Route): Int = resumeCounts[route] ?: 0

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
        if (useGlassRail) {
            { glassRailState.progress }
        } else {
            DefaultTopAppBarTitleAlpha
        }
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
            DefaultTopAppBarCenterObstructionStart
        }
    }
    val pageInsets = rememberAppPageInsets(
        startAlreadyReserved = isWideScreen && !useGlassRail,
        useDefaultBarInsets = !isWideScreen || useGlassRail,
        overlayStart = overlayStart,
    )
    val topLayer = remember { TopLayerState() }

    val homeLabel = stringResource(R.string.tab_home)
    val settingsLabel = stringResource(R.string.tab_settings)
    val coverLabel = stringResource(R.string.features_cover_title)
    val miniLabel = stringResource(R.string.mini_page_title)
    val shadeLabel = stringResource(R.string.rail_shade_title)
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
    val backdropColor = MiuixTheme.colorScheme.surface
    val navEffects = remember(navCornerRadius, backdropColor) {
        NavDisplayEffects(
            enableCornerClip = true,
            cornerClipRadius = navCornerRadius,
            cornerClipMode = NavCornerClipMode.Leading,
            dimAmount = 0.5f,
            blockInputDuringTransition = true,
            backdropColor = backdropColor,
        )
    }
    val navTransition = if (suppressNavTransition) InstantNavTransition else NavTransitions.MiuixDefault

    CompositionLocalProvider(
        LocalIsWideScreen provides isWideScreen,
        LocalAppPageInsets provides pageInsets,
        LocalTopAppBarTitleAlpha provides DefaultTopAppBarTitleAlpha,
        LocalTopAppBarCenterObstructionStart provides centerObstructionStart,
        LocalTopLayer provides topLayer,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxSize()) {
                if (isWideScreen && !useGlassRail) {
                    val os3RailState = rememberNavigationRailState(
                        initialValue = if (expandRail) NavigationRailValue.Expanded else NavigationRailValue.Collapsed,
                    )
                    LaunchedEffect(expandRail) {
                        if (expandRail) os3RailState.expand() else os3RailState.collapse()
                    }
                    NavigationRail(
                        modifier = Modifier
                            .background(MiuixTheme.colorScheme.surface)
                            .windowInsetsPadding(pageInsets.windowInsets.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)),
                        defaultWindowInsetsPadding = false,
                        state = os3RailState,
                    ) {
                        NavigationRailItem(
                            selected = railSelectedIndex == 0,
                            onClick = {
                                if (backStack.size > 1) {
                                    suppressNavTransition = true
                                    popTo(Route.Main)
                                }
                                mainPager.animateToPage(0)
                            },
                            icon = homeIcon,
                            label = homeLabel,
                        )
                        NavigationRailItem(
                            selected = railSelectedIndex == 1,
                            onClick = {
                                if (backStack.size > 1) {
                                    suppressNavTransition = true
                                    popTo(Route.Main)
                                }
                                mainPager.animateToPage(1)
                            },
                            icon = settingsIcon,
                            label = settingsLabel,
                            badge = if (hasUpdate) ({ Badge() }) else null,
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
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
                        .then(
                            if (isWideScreen && !useGlassRail) {
                                Modifier.consumeWindowInsets(pageInsets.windowInsets.only(WindowInsetsSides.Start))
                            } else {
                                Modifier
                            },
                        )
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
                            transition = navTransition,
                            effects = navEffects,
                        ) {
                            entry<Route.Main>(swipeDismiss = swipeDismiss) {
                                CompositionLocalProvider(
                                    LocalTopAppBarTitleAlpha provides primaryTitleAlpha,
                                    LocalTopAppBarCenterObstructionStart provides DefaultTopAppBarCenterObstructionStart,
                                ) {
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
                                    onOpenLyricStyle = { push(Route.LyricStyle) },
                                    onBack = { pop() },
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
                    }
                    if (useGlassRail) {
                        GlassNavigationRail(
                            items = primaryItems,
                            selectedIndex = railSelectedIndex,
                            onSelect = { index ->
                                if (index < primaryItems.size) {
                                    if (backStack.size > 1) {
                                        suppressNavTransition = true
                                        popTo(Route.Main)
                                    }
                                    mainPager.animateToPage(index)
                                } else {
                                    openFromRail(secondaryRoutes[index - primaryItems.size])
                                }
                            },
                            backdrop = sidebarBackdrop,
                            modifier = Modifier.windowInsetsPadding(pageInsets.windowInsets),
                            state = glassRailState,
                            secondaryItems = secondaryItems,
                        )
                    }
                }
            }
            TopLayerHost(topLayer)
        }
    }
}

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
    is Route.FpAppPick -> "fpAppPick:${if (route.forShortcut) 1 else 0}"
    is Route.FpShortcutPick -> "fpShortcutPick:${Uri.encode(route.pkg)}:${Uri.encode(route.label)}"
    else -> "main"
}

private fun decodeRoute(encoded: String): NavKey? = when {
    encoded == "main" -> Route.Main
    encoded == "about" -> Route.About
    encoded == "help" -> Route.Help
    encoded == "license" -> Route.License
    encoded == "credits" -> Route.Credits
    encoded == "donate" -> Route.Donate
    encoded == "theme" -> Route.Theme
    encoded == "cover" -> Route.Cover
    encoded == "lyricStyle" -> Route.LyricStyle
    encoded == "shade" -> Route.Shade
    encoded == "miniPlayer" -> Route.MiniPlayer
    encoded == "transit" -> Route.Transit
    encoded == "fpQuick" -> Route.FpQuick
    encoded.startsWith("fpAppPick:") -> Route.FpAppPick(encoded.endsWith(":1"))
    encoded.startsWith("fpShortcutPick:") -> {
        val parts = encoded.removePrefix("fpShortcutPick:").split(":", limit = 2)
        if (parts.size == 2) Route.FpShortcutPick(Uri.decode(parts[0]), Uri.decode(parts[1])) else null
    }
    else -> null
}
