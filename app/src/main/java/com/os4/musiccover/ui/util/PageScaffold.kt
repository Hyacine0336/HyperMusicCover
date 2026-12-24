@file:OptIn(ExperimentalScrollBarApi::class)

package com.os4.musiccover.ui.util

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.os4.musiccover.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * The frame every page in this app is built in.
 *
 * Adapted to follow compose-miuix-ui/miuix `0.9.5-rc06` upstream `AppPageInsets`, `AdaptiveTopAppBar`,
 * and `VerticalScrollBar` conventions.
 */
@Composable
fun PageScaffold(
    title: String,
    isBlurEnabled: Boolean,
    extraBottomPadding: Dp = 0.dp,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    floatingActionButton: @Composable () -> Unit = {},
    dialogs: @Composable () -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
        if (LocalOs4Ui.current) {
            PageScaffoldOs4(
                title = title,
                extraBottomPadding = extraBottomPadding,
                onBack = onBack,
                actions = actions,
                floatingActionButton = floatingActionButton,
                dialogs = dialogs,
                content = content,
            )
        } else {
            PageScaffoldOs3(
                title = title,
                isBlurEnabled = isBlurEnabled,
                extraBottomPadding = extraBottomPadding,
                onBack = onBack,
                actions = actions,
                floatingActionButton = floatingActionButton,
                dialogs = dialogs,
                content = content,
            )
        }
    }
}

@Composable
private fun PageScaffoldOs4(
    title: String,
    extraBottomPadding: Dp,
    onBack: (() -> Unit)?,
    actions: @Composable () -> Unit,
    floatingActionButton: @Composable () -> Unit,
    dialogs: @Composable () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val lazyListState = rememberLazyListState()
    val contentUnderTopBar by remember(lazyListState) {
        computedStateOf { lazyListState.canScrollBackward }
    }
    val backdrop = rememberBlurBackdrop()

    CompositionLocalProvider(LocalPageBackdrop provides backdrop) {
        Scaffold(
            floatingActionButton = floatingActionButton,
            topBar = {
                GlassPageBar(
                    title = title,
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    isContentScrolled = contentUnderTopBar,
                    onBack = onBack,
                    actions = { actions() },
                )
            },
            contentWindowInsets = WindowInsets(0),
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
            ) {
                PageList(
                    lazyListState = lazyListState,
                    scrollBehavior = scrollBehavior,
                    contentPadding = pageContentPadding(
                        innerPadding = innerPadding,
                        outerPadding = PaddingValues(bottom = extraBottomPadding),
                        extraBottom = pageEndGap,
                    ),
                    content = content,
                )
            }
        }
        dialogs()
    }
}

@Composable
private fun PageScaffoldOs3(
    title: String,
    isBlurEnabled: Boolean,
    extraBottomPadding: Dp,
    onBack: (() -> Unit)?,
    actions: @Composable () -> Unit,
    floatingActionButton: @Composable () -> Unit,
    dialogs: @Composable () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val lazyListState = rememberLazyListState()
    val backdrop = rememberBlurBackdrop()
    val blurActive = isBlurEnabled && backdrop != null
    val barColor = if (blurActive) Color.Transparent else MiuixTheme.colorScheme.surface

    Scaffold(
        popupHost = { },
        floatingActionButton = floatingActionButton,
        topBar = {
            BlurredBar(backdrop, blurActive, scrollBehavior) {
                TopAppBar(
                    title = title,
                    modifier = Modifier
                        .background(barColor)
                        .appPageTopBarInsets(),
                    color = Color.Transparent,
                    scrollBehavior = scrollBehavior,
                    defaultWindowInsetsPadding = false,
                    expandable = !LocalIsWideScreen.current,
                    centerObstructionStart = LocalTopAppBarCenterObstructionStart.current(),
                    navigationIcon = { if (onBack != null) PageBackButton(onBack) },
                    actions = { actions() },
                )
            }
        },
        contentWindowInsets = WindowInsets(0),
    ) { innerPadding ->
        Box(modifier = if (blurActive) Modifier.layerBackdrop(backdrop) else Modifier) {
            PageList(
                lazyListState = lazyListState,
                scrollBehavior = scrollBehavior,
                contentPadding = pageContentPadding(
                    innerPadding = innerPadding,
                    outerPadding = PaddingValues(bottom = extraBottomPadding),
                    extraBottom = pageEndGap,
                ),
                content = content,
            )
        }
    }
    dialogs()
}

@Composable
private fun PageList(
    lazyListState: LazyListState,
    scrollBehavior: ScrollBehavior,
    contentPadding: PaddingValues,
    content: LazyListScope.() -> Unit,
) {
    val ld = LocalLayoutDirection.current
    val wide = LocalIsWideScreen.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val startPad = contentPadding.calculateStartPadding(ld)
        val endPad = contentPadding.calculateEndPadding(ld)
        val availWidth = (maxWidth - startPad - endPad).coerceAtLeast(0.dp)
        val extraH = if (wide) ((availWidth - 840.dp) / 2).coerceAtLeast(0.dp) else 0.dp
        val padded = if (extraH > 0.dp) {
            PaddingValues(
                start = startPad + extraH,
                end = endPad + extraH,
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding(),
            )
        } else contentPadding
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                state = lazyListState,
                overscrollEffect = null,
                modifier = Modifier
                    .fillMaxSize()
                    .pageScrollModifiers(showTopAppBar = true, topAppBarScrollBehavior = scrollBehavior),
                contentPadding = padded,
                content = content,
            )
            VerticalScrollBar(
                adapter = rememberScrollBarAdapter(lazyListState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                trackPadding = padded,
                topAppBarScrollBehavior = scrollBehavior,
            )
        }
    }
}

@Composable
fun PageBackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        val layoutDirection = LocalLayoutDirection.current
        val icon = remember { MiuixIcons.Symbol.Back.toImageVector() }
        Icon(
            modifier = Modifier.graphicsLayer {
                if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) scaleX = -1f
            },
            imageVector = icon,
            contentDescription = stringResource(R.string.rules_cancel),
            tint = MiuixTheme.colorScheme.onBackground,
        )
    }
}

@Composable
fun GlassPageBar(
    title: String,
    backdrop: LayerBackdrop?,
    scrollBehavior: ScrollBehavior?,
    onBack: (() -> Unit)? = null,
    expandable: Boolean = true,
    defaultWindowInsetsPadding: Boolean = true,
    isContentScrolled: Boolean? = null,
    titleAlpha: () -> Float = { 1f },
    actions: @Composable RowScope.() -> Unit = {},
) {
    val useDefaultBarInsets = LocalAppPageInsets.current.useDefaultBarInsets
    val chromeTitleAlpha = LocalTopAppBarTitleAlpha.current
    val centerObstructionStart = LocalTopAppBarCenterObstructionStart.current()
    val wide = LocalIsWideScreen.current
    val surface = MiuixTheme.colorScheme.surface
    val bandBrush = remember(surface) { GlassTopAppBarDefaults.bandBrush(surface) }
    val stroke = GlassEdgeStrokes.forTheme(
        isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f,
        light = GlassEdgeStrokes.MiddleLight,
        dark = GlassEdgeStrokes.MiddleDark,
    )
    if (isContentScrolled != null) {
        GlassTopAppBar(
            title = title,
            isContentScrolled = isContentScrolled,
            scrollBehavior = scrollBehavior,
            backdrop = backdrop,
            progressiveBlur = true,
            style = GlassDefaults.style(isInDarkTheme()),
            stroke = stroke,
            bandBrush = bandBrush,
            bandOverhang = GlassTopAppBarDefaults.BandOverhang,
            expandable = expandable && !wide,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding && useDefaultBarInsets,
            contentModifier = Modifier.appPageTopBarInsets(),
            titleAlpha = { titleAlpha() * chromeTitleAlpha() },
            centerObstructionStart = centerObstructionStart,
            navigationIcon = { if (onBack != null) PageBackButtonOs4(onBack) },
            actions = actions,
        )
    } else {
        GlassTopAppBar(
            title = title,
            scrollBehavior = scrollBehavior,
            backdrop = backdrop,
            progressiveBlur = true,
            style = GlassDefaults.style(isInDarkTheme()),
            stroke = stroke,
            bandBrush = bandBrush,
            bandOverhang = GlassTopAppBarDefaults.BandOverhang,
            expandable = expandable && !wide,
            defaultWindowInsetsPadding = defaultWindowInsetsPadding && useDefaultBarInsets,
            contentModifier = Modifier.appPageTopBarInsets(),
            titleAlpha = { titleAlpha() * chromeTitleAlpha() },
            centerObstructionStart = centerObstructionStart,
            navigationIcon = { if (onBack != null) PageBackButtonOs4(onBack) },
            actions = actions,
        )
    }
}

@Composable
private fun PageBackButtonOs4(onBack: () -> Unit) {
    GlassIconButton(onClick = onBack) {
        val layoutDirection = LocalLayoutDirection.current
        val icon = remember { MiuixIcons.Symbol.ChevronBackward.toImageVector() }
        Icon(
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) scaleX = -1f
                },
            imageVector = icon,
            contentDescription = stringResource(R.string.rules_cancel),
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}
