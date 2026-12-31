package com.supershade.ui.shade

import android.content.Intent
import android.os.Build
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import com.supershade.haptics.LocalSuperHaptics
import com.supershade.haptics.SuperHaptics
import com.supershade.ui.shade.pixel.PixelHeader
import com.supershade.ui.shade.pixel.PixelQuickSettingsGrid
import com.supershade.ui.shade.pixel.PixelBrightnessSlider
import com.supershade.ui.shade.pixel.PixelMediaCard
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.supershade.settings.SplitGestureMode
import com.supershade.ui.theme.BackdropTheme
import com.supershade.ui.theme.LocalBackdropTheme
import com.supershade.ui.theme.LocalCardBorderWidth
import com.supershade.ui.theme.LocalShadeShapeScheme
import com.supershade.ui.theme.LocalShadeTheme
import com.supershade.ui.theme.ShadeShapeScheme
import com.supershade.ui.theme.getCardBorder
import com.supershade.viewmodel.ShadePanel
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.supershade.domain.notification.model.ShadeCategory
import com.supershade.ui.theme.CyberpunkShadeTheme
import com.supershade.ui.theme.NothingShadeTheme
import com.supershade.ui.theme.OneUiShadeTheme
import com.supershade.ui.theme.PixelShadeTheme
import com.supershade.ui.theme.PureMaterialShadeTheme
import com.supershade.ui.theme.ShadeTheme
import com.supershade.viewmodel.ShadeViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged

@Composable
fun ShadeRoot(
    viewModel: ShadeViewModel,
    onDismiss: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val connectedSsid by viewModel.connectedSsid.collectAsStateWithLifecycle()
    val volumePrompt by viewModel.volumeRestorePrompt.collectAsStateWithLifecycle()
    var isEditingTiles by remember { mutableStateOf(false) }
    val isQsExpanded = state.isQsExpanded || isEditingTiles
    var mediaCollapsed by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    val context = LocalContext.current
    var showPowerMenu by remember { mutableStateOf(false) }

    val categoryCounts by remember {
        derivedStateOf {
            val all = state.allNotifications
            val counts = mutableMapOf<ShadeCategory, Int>()
            all.forEach { n -> counts[n.category] = (counts[n.category] ?: 0) + 1 }
            counts[ShadeCategory.All] = all.size
            counts as Map<ShadeCategory, Int>
        }
    }

    val isAmoled = state.darkThemeMode == com.supershade.ui.theme.DarkThemeMode.AMOLED
    val themeWrapper: @Composable (@Composable () -> Unit) -> Unit = when (state.theme) {
        ShadeTheme.Pixel -> { content ->
            PixelShadeTheme(
                isAmoled = isAmoled,
                darkThemeMode = state.darkThemeMode,
                dayStartHour = state.dayStartHour,       // <-- insert
                nightStartHour = state.nightStartHour,   // <-- insert
                accentColor = state.accentColor,
                monetBlendStrength = state.monetAccentStrength,
                content = content,
            )
        }
        ShadeTheme.PureMaterial -> { content ->
            PureMaterialShadeTheme(
                isAmoled = isAmoled,
                darkThemeMode = state.darkThemeMode,
                dayStartHour = state.dayStartHour,       // <-- insert
                nightStartHour = state.nightStartHour,   // <-- insert
                accentColor = state.accentColor,
                monetBlendStrength = state.monetAccentStrength,
                content = content,
            )
        }
        ShadeTheme.Nothing -> { content ->
            NothingShadeTheme(
                isAmoled = isAmoled,
                darkThemeMode = state.darkThemeMode,
                dayStartHour = state.dayStartHour,       // <-- insert
                nightStartHour = state.nightStartHour,   // <-- insert
                accentColor = state.accentColor,
                monetBlendStrength = state.monetAccentStrength,
                content = content,
            )
        }
        ShadeTheme.Cyberpunk -> { content ->
            CyberpunkShadeTheme(
                isAmoled = isAmoled,
                darkThemeMode = state.darkThemeMode,
                dayStartHour = state.dayStartHour,       // <-- insert
                nightStartHour = state.nightStartHour,   // <-- insert
                accentColor = state.accentColor,
                monetBlendStrength = state.monetAccentStrength,
                content = content,
            )
        }
        else -> { content ->
            OneUiShadeTheme(
                isAmoled = isAmoled,
                darkThemeMode = state.darkThemeMode,
                dayStartHour = state.dayStartHour,       // <-- insert
                nightStartHour = state.nightStartHour,   // <-- insert
                accentColor = state.accentColor,
                monetBlendStrength = state.monetAccentStrength,
                content = content,
            )
        }
    }
    val coroutineScope = rememberCoroutineScope()
    val dragOffset = remember { Animatable(0f) }
    val horizontalPanOffset = remember { Animatable(0f) }
    val density = LocalDensity.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val screenHeightPx = with(density) { screenHeightDp.toPx() }.coerceAtLeast(1f)
    val dismissThresholdPx = with(density) { 54.dp.toPx() }
    val velocityThresholdPxPerSec = with(density) { 450.dp.toPx() }
    val maxHorizontalPanPx = with(density) { 60.dp.toPx() }

    // Top click-through clearance when open (cutout / status bar height)
    val composeView = androidx.compose.ui.platform.LocalView.current
    val rootInsets = androidx.core.view.ViewCompat.getRootWindowInsets(composeView)
    val statusBarTopPx = rootInsets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars())?.top ?: 0
    val cutoutTopPx = rootInsets?.getInsets(androidx.core.view.WindowInsetsCompat.Type.displayCutout())?.top ?: 0
    val topClearancePx: Int = maxOf(statusBarTopPx, cutoutTopPx)
    val topClearanceDp = with(density) { topClearancePx.toDp() }

    var openTimeMs by remember { mutableStateOf(System.currentTimeMillis()) }
    var isSettled by remember { mutableStateOf(false) }

    val pagerState = rememberPagerState(
        initialPage = if (state.activePanel == ShadePanel.QUICK_SETTINGS) 1 else 0,
        pageCount = { 2 }
    )

    val haptics = LocalSuperHaptics.current ?: remember(context) { SuperHaptics(context) }

    val handleTileClick: (com.supershade.domain.tile.TileDefinition) -> Unit = { tile ->
        when (tile.id.lowercase()) {
            "powermenu", "power_menu" -> {
                haptics.sheetDetent()
                showPowerMenu = true
            }
            "screenshot", "take_screenshot" -> {
                haptics.sheetDetent()
                viewModel.takeScreenshot()
            }
            else -> viewModel.toggleTile(tile)
        }
    }

    LaunchedEffect(state.activePanel) {
        val targetPage = if (state.activePanel == ShadePanel.QUICK_SETTINGS) 1 else 0
        if (pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(
                targetPage,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                )
            )
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        val targetPanel = if (pagerState.currentPage == 1) ShadePanel.QUICK_SETTINGS else ShadePanel.NOTIFICATIONS
        if (state.activePanel != targetPanel) {
            haptics.sheetDetent()
            viewModel.setActivePanel(targetPanel)
        }
    }

    // Reset drag position and editing state whenever the shade re-opens or closes.
    LaunchedEffect(state.isOpen) {
        if (state.isOpen) {
            isSettled = false
            openTimeMs = System.currentTimeMillis()
            dragOffset.snapTo(0f)
            horizontalPanOffset.snapTo(0f)
            delay(350L)
            isSettled = true
        } else {
            isSettled = false
            isEditingTiles = false
        }
    }

    val isTogether = state.splitGestureMode.isTogether
    val activePanel = state.activePanel

    val nestedScrollConnection = remember(isTogether, isQsExpanded, activePanel, isEditingTiles) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (isEditingTiles) return Offset.Zero
                val dy = available.y
                // Swiping UP in Together mode while Quick Settings is expanded:
                if (dy < -12f && isTogether && isQsExpanded) {
                    haptics.sheetDetent()
                    viewModel.setQsExpanded(false)
                    return Offset(0f, dy)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (isEditingTiles) return Offset.Zero
                val dy = available.y
                // Pulled down in Together mode: expand Quick Settings
                if (dy > 20f && isTogether && !isQsExpanded) {
                    haptics.sheetDetent()
                    viewModel.setQsExpanded(true)
                    return Offset(0f, dy)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (dragOffset.value < 0f) {
                    dragOffset.animateTo(0f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow))
                }
                return Velocity.Zero
            }
        }
    }

    val shapeScheme = remember(state.theme, state.tileShape) {
        ShadeShapeScheme.forTheme(state.theme, state.tileShape)
    }

    val backdropTheme = state.backdropTheme

    BackHandler(enabled = state.isOpen) {
        if (showPowerMenu) {
            haptics.sheetDetent()
            showPowerMenu = false
        } else if (state.isHistorySheetOpen) {
            haptics.sheetDetent()
            viewModel.closeHistorySheet()
        } else if (state.activeTileDetail != null) {
            viewModel.closeTileDetail()
        } else if (isTogether && state.isQsExpanded) {
            haptics.sheetDetent()
            viewModel.setQsExpanded(false)
        } else {
            // Swallow back presses during the initial 350ms settle window to avoid
            // closing when system shade dismissal injects a back event.
            if (System.currentTimeMillis() - openTimeMs < 350L) return@BackHandler
            haptics.sheetDetent()
            coroutineScope.launch {
                dragOffset.animateTo(-screenHeightPx, tween(180))
                onDismiss()
            }
        }
    }

    CompositionLocalProvider(
        LocalShadeTheme provides state.theme,
        LocalCardBorderWidth provides state.cardBorderWidth,
        LocalShadeShapeScheme provides shapeScheme,
        LocalBackdropTheme provides backdropTheme,
    ) {
        themeWrapper {
            val visibleCount = state.visibleNotifications.size
    var panelHeightPx by remember { mutableIntStateOf(0) }
    var maxPanelHeightPx by remember { mutableIntStateOf(0) }
    var isRetractingFromDismiss by remember { mutableStateOf(false) }
    var retractBaselineCount by remember { mutableIntStateOf(0) }
    var retractBaselineHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(state.isOpen) {
        if (!state.isOpen) {
            isRetractingFromDismiss = false
            retractBaselineCount = 0
            retractBaselineHeightPx = 0
            maxPanelHeightPx = 0
        }
    }

    LaunchedEffect(state.isOpen, visibleCount, panelHeightPx, dragOffset.value) {
        if (!state.isOpen || panelHeightPx <= 0) return@LaunchedEffect

        if (panelHeightPx > maxPanelHeightPx) {
            maxPanelHeightPx = panelHeightPx
        }

        val isManualDragging = kotlin.math.abs(dragOffset.value) > 4f
        val isPullingUpFromFull = !isManualDragging &&
            maxPanelHeightPx > 0 &&
            panelHeightPx < (maxPanelHeightPx - 24)

        if (isPullingUpFromFull && !isRetractingFromDismiss) {
            isRetractingFromDismiss = true
            retractBaselineCount = visibleCount.coerceAtLeast(1)
            retractBaselineHeightPx = panelHeightPx
        } else if (!isPullingUpFromFull && visibleCount >= retractBaselineCount && retractBaselineCount > 0) {
            // Re-calibrated if new notifications arrive and shade settles back down
            isRetractingFromDismiss = false
            retractBaselineCount = 0
            retractBaselineHeightPx = 0
        }
    }

    val targetDismissStepFactor = remember(
        state.isOpen,
        visibleCount,
        panelHeightPx,
        isRetractingFromDismiss,
        retractBaselineCount,
        retractBaselineHeightPx,
    ) {
        when {
            !state.isOpen -> 0f
            !isRetractingFromDismiss -> 1f
            visibleCount <= 0 -> 0f
            else -> {
                val countRatio = (visibleCount.toFloat() / retractBaselineCount.coerceAtLeast(1)).coerceIn(0f, 1f)
                val heightRatio = if (retractBaselineHeightPx > 0 && panelHeightPx > 0) {
                    (panelHeightPx.toFloat() / retractBaselineHeightPx.toFloat()).coerceIn(0f, 1f)
                } else {
                    1f
                }
                // Group dismissal calibrates via height; subsequent item dismissals step count down
                minOf(countRatio, heightRatio).coerceIn(0f, 1f)
            }
        }
    }

    val dismissStepFactor by animateFloatAsState(
        targetValue = targetDismissStepFactor,
        animationSpec = tween(durationMillis = 260), // allows natural linger as cards leave
        label = "dismissStepFactor",
    )
            Box(modifier = Modifier.fillMaxSize()) {
                val opacity = state.backdropOpacity.coerceIn(0.20f, 1.00f)
                val baseScrimAlpha = when {
                    opacity >= 0.99f -> 0.48f
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> (opacity * 0.22f).coerceIn(0.08f, 0.26f)
                    else -> (opacity * 0.42f).coerceIn(0.14f, 0.48f)
                }
                val dragFraction = (kotlin.math.abs(dragOffset.value) / screenHeightPx).coerceIn(0f, 1f)
                //val fastFadeFraction = (dragFraction * 1.9f).coerceIn(0f, 1f)
                val dismissExitProgress by animateFloatAsState(
                    targetValue = if (state.isOpen) 0f else 1f,
                    animationSpec = tween(durationMillis = 140), // faster than the 160-180ms panel exit
                    label = "dismissExitProgress",
                )
                // Combine manual drag with dismiss transition so clearing/dismissing clears the scrim aggressively
                val effectiveFraction = maxOf(dragFraction, dismissExitProgress)
                val fastFadeFraction = (effectiveFraction * 2.8f).coerceIn(0f, 1f)
                val cosineFactor = kotlin.math.cos((Math.PI / 2.0) * Math.pow(fastFadeFraction.toDouble(), 0.65)).toFloat()
                val liveScrimAlpha = (baseScrimAlpha * cosineFactor * cosineFactor * dismissStepFactor).coerceIn(0f, 1f)
                val panelScale = (1f - 0.075f * Math.pow(dragFraction.toDouble(), 1.25).toFloat()).coerceIn(0.92f, 1f)
                val scrimBrush = remember(liveScrimAlpha, dragFraction, dismissStepFactor) {
                    val stepBoost = 1f + (1f - dismissStepFactor) * 0.6f
                    val topAlpha = (liveScrimAlpha * (1f - dragFraction * 0.45f)).coerceIn(0f, 1f)
                    val midAlpha = (liveScrimAlpha * (1f - dragFraction * 0.85f * stepBoost)).coerceIn(0f, 1f)
                    val bottomAlpha = (liveScrimAlpha * (1f - dragFraction * 1.35f * stepBoost)).coerceIn(0f, 1f)
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.03f to Color.Black.copy(alpha = topAlpha),
                        0.55f to Color.Black.copy(alpha = midAlpha),
                        1.0f to Color.Black.copy(alpha = bottomAlpha),
                    )
                }
                val scrimTopInsetDp = if (state.isOpen) topClearanceDp else 0.dp
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = (scrimTopInsetDp - 24.dp).coerceAtLeast(0.dp))
                        .background(scrimBrush)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = isSettled,
                            onClick = {
                                if (isSettled && dragOffset.value == 0f) {
                                    haptics.lightTap()
                                    onDismiss()
                                }
                            }
                        ),
                )

                // Shade panel: expands down from the top, rounded bottom corners, frosted glass backdrop
                AnimatedVisibility(
                    visible = state.isOpen,
                    enter = slideInVertically(spring(dampingRatio = 0.78f, stiffness = 420f)) { -it } + fadeIn(tween(180)),
                    exit  = slideOutVertically(spring(dampingRatio = 0.85f, stiffness = 460f)) { -it } + fadeOut(tween(160)),
                    modifier = Modifier.padding(top = topClearanceDp),
                ) {
                    val glassBackdrop = when {
                        opacity >= 0.99f -> {
                            if (isAmoled) Color(0xFF000000) else MaterialTheme.colorScheme.surface
                        }
                        isAmoled -> Color(0xFF05070A).copy(alpha = opacity)
                        else -> MaterialTheme.colorScheme.surface.copy(alpha = opacity)
                    }
                    val isTogether = state.splitGestureMode.isTogether
                                        val fadeBottom = state.allNotifications.isEmpty() &&
                        if (isTogether) !isQsExpanded else state.activePanel == ShadePanel.NOTIFICATIONS
                    
                    val bottomFactor by animateFloatAsState(
                        targetValue = if (fadeBottom) 0f else 1f,
                        animationSpec = tween(250),
                        label = "emptyShadeFade",
                    )
                    val bottomColor = glassBackdrop.copy(alpha = glassBackdrop.alpha * bottomFactor)
                    
                    val isCombined = isTogether ||
                                     state.splitGestureMode == SplitGestureMode.ALWAYS_NOTIFICATIONS ||
                                     state.splitGestureMode == SplitGestureMode.ALWAYS_QUICK_SETTINGS
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .wrapContentHeight(align = Alignment.Top)
                            .heightIn(max = (screenHeightDp - topClearanceDp).coerceAtLeast(0.dp))
                            .onSizeChanged { panelHeightPx = it.height }
                            .pointerInput(isQsExpanded, isEditingTiles, isTogether, state.activePanel, state.visibleNotifications.size) {
                                if (isEditingTiles) return@pointerInput
                                val px = this.density
                                val edgeZonePx = (28f * px).toInt()
                                val headerZonePx = (72f * px).toInt()
                                val bottomHomeZonePx = (80f * px).toInt()
                                val minSwipeUp = (56f * px).toInt()
                                val slopeMin = 0.55f

                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    // Ignore touches that began during the initial 120ms settle window to avoid catching the opening swipe
                                    if (System.currentTimeMillis() - openTimeMs < 350L) {
                                        return@awaitEachGesture
                                    }
                                    var consumed = false
                                    var lastY = down.position.y
                                    var totalDy = 0f
                                    var hasFiredDismissThresholdHaptic = false
                                    val tracker = VelocityTracker()
                                    tracker.addPosition(down.uptimeMillis, down.position)

                                    val isTouchInHomeBarZone = down.position.y >= (size.height - bottomHomeZonePx)
                                    val hasNotifications = state.visibleNotifications.isNotEmpty()
                                    // Touch is over scrollable feed only if outside top header and bottom home bar zone
                                    val isTouchOverScrollableFeed = !isTouchInHomeBarZone &&
                                                                    down.position.y >= headerZonePx &&
                                                                    down.position.y <= (size.height - bottomHomeZonePx) &&
                                                                    (hasNotifications || (isTogether && !isQsExpanded))

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        tracker.addPosition(change.uptimeMillis, change.position)

                                        val dx = change.position.x - down.position.x
                                        val dy = change.position.y - down.position.y
                                        val deltaY = change.position.y - lastY
                                        lastY = change.position.y

                                        // Side edge inward swipe (AOSP / One UI predictive back navigation)
                                        // Strictly requires dominant horizontal swipe to prevent accidental trigger while scrolling
                                        val isHorizontalDominant = kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.6f
                                        val isEdgeInwardDist = (down.position.x < edgeZonePx && dx > (42f * px)) ||
                                                               (down.position.x > (size.width - edgeZonePx) && dx < -(42f * px))
                                        val isInwardSwipe = isHorizontalDominant && isEdgeInwardDist && kotlin.math.abs(dy) < (40f * px)

                                        if (!consumed && isInwardSwipe) {
                                            change.consume()
                                            consumed = true
                                            haptics.sheetDetent()
                                            if (isTogether && isQsExpanded) {
                                                coroutineScope.launch { viewModel.setQsExpanded(false) }
                                            } else {
                                                coroutineScope.launch {
                                                    dragOffset.animateTo(-screenHeightPx, tween(180))
                                                    onDismiss()
                                                }
                                            }
                                            break
                                        }

                                        // Vertical dismiss drag tracking:
                                        // Active when touch started in bottom home zone, header zone, or empty state
                                        if (!isTouchOverScrollableFeed) {
                                            val isDominantVertical = isTouchInHomeBarZone || kotlin.math.abs(dy) > kotlin.math.abs(dx) * slopeMin
                                            if (isDominantVertical && (dy < -4f || dy > 4f || dragOffset.value != 0f)) {
                                                totalDy = dy
                                                
                                                val nextVal = if (dy > 0f) {
                                                    (dy * 0.32f).coerceIn(0f, 64f * px)
                                                } else {
                                                    dy.coerceAtMost(64f * px)
                                                }
                                                
                                                val threshold = if (isTouchInHomeBarZone) 36f * px else dismissThresholdPx
                                                if (nextVal < -threshold && !hasFiredDismissThresholdHaptic) {
                                                    haptics.sheetDetent()
                                                    hasFiredDismissThresholdHaptic = true
                                                } else if (nextVal >= -threshold * 0.8f) {
                                                    hasFiredDismissThresholdHaptic = false
                                                }
                                                coroutineScope.launch {
                                                    dragOffset.snapTo(nextVal)
                                                }
                                            }

                                            if (!change.pressed) {
                                                val velocity = tracker.calculateVelocity().y
                                                val isFlingUp = if (isTouchInHomeBarZone) {
                                                    velocity < -360f * px && (totalDy < -(10f * px) || dragOffset.value < -(10f * px))
                                                } else {
                                                    velocity < -velocityThresholdPxPerSec && (totalDy < -(18f * px) || dragOffset.value < -(18f * px))
                                                }
                                                val isPulledPastThreshold = if (isTouchInHomeBarZone) {
                                                    dragOffset.value < -(32f * px) || -totalDy >= (32f * px)
                                                } else {
                                                    dragOffset.value < -dismissThresholdPx || -totalDy >= minSwipeUp
                                                }

                                                if (isFlingUp || isPulledPastThreshold) {
                                                    consumed = true
                                                    change.consume()
                                                    if (!isTouchInHomeBarZone && isTogether && isQsExpanded && velocity > -1600f * px && dragOffset.value > -screenHeightPx * 0.35f) {
                                                        haptics.sheetDetent()
                                                        coroutineScope.launch {
                                                            viewModel.setQsExpanded(false)
                                                            dragOffset.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
                                                        }
                                                    } else {
                                                        haptics.sheetDetent()
                                                        coroutineScope.launch {
                                                            dragOffset.animateTo(
                                                                targetValue = -screenHeightPx,
                                                                animationSpec = spring(dampingRatio = 0.88f, stiffness = 480f),
                                                                initialVelocity = velocity.coerceIn(-5000f * px, -600f * px),
                                                            )
                                                            onDismiss()
                                                        }
                                                    }
                                                } else if (dragOffset.value > 0f) {
                                                    coroutineScope.launch {
                                                        dragOffset.animateTo(0f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
                                                    }
                                                } else if (dragOffset.value < 0f) {
                                                    coroutineScope.launch {
                                                        dragOffset.animateTo(0f, spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow))
                                                    }
                                                }
                                                break
                                            }
                                        } else {
                                            // When touching inside scrollable feed, allow child views to handle scroll entirely
                                            if (!change.pressed) {
                                                break
                                            }
                                        }
                                    }
                                }
                            }   
                            .graphicsLayer {
                                translationY = dragOffset.value
                                scaleX = panelScale
                                scaleY = panelScale
                                transformOrigin = TransformOrigin(0.5f, 0f)
                            }
                            .drawBehind {
                                // Fade the last 90dp, around and below the handle, to fully clear
                                val fadeStart = ((size.height - 95.dp.toPx()) / size.height).coerceIn(0.56f, 1f)
                                // Top: fade upward into the clear strip above the panel, so the header stays fully shaded
                                val up = 24.dp.toPx()
                                val total = size.height + up
                                fun at(y: Float) = (y + up) / total
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.0f to glassBackdrop.copy(alpha = 0f),
                                        at(0f) to glassBackdrop,
                                        at(size.height * 0.55f) to glassBackdrop,
                                        at(size.height * fadeStart) to bottomColor,
                                        1.0f to glassBackdrop.copy(alpha = 0f),
                                        startY = -up,
                                        endY = size.height,
                                    ),
                                    topLeft = Offset(0f, -up),
                                    size = androidx.compose.ui.geometry.Size(size.width, total),
                                )
                            },
                    )
 {
                        if (backdropTheme == BackdropTheme.LIQUID_GLASS) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = 0f),
                                                Color.White.copy(alpha = 0.03f),
                                                Color.Transparent,
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
                                                Color.Transparent,
                                            ),
                                            start = Offset.Zero,
                                            end = Offset(1200f, 2200f),
                                        )
                                    ),
                            )
                        }            
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .wrapContentHeight(align = Alignment.Top)
                                .heightIn(max = (screenHeightDp - topClearanceDp).coerceAtLeast(0.dp))
                                .navigationBarsPadding(),
                        ) {
                        // Top Status Bar (Clock, Battery, Lock, Settings, Power, Edit)
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            val onOpenEditAction: () -> Unit = {
                                isEditingTiles = !isEditingTiles
                                if (isEditingTiles) {
                                    viewModel.setQsExpanded(true)
                                    if (state.activePanel != ShadePanel.QUICK_SETTINGS) {
                                        viewModel.setActivePanel(ShadePanel.QUICK_SETTINGS)
                                    }
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(1)
                                    }
                                }
                            }

                            if (state.theme == ShadeTheme.Pixel) {
                                PixelHeader(
                                    statusBar = state.statusBar,
                                    connectedSsid = connectedSsid,
                                    isEditing = isEditingTiles,
                                    onOpenPowerMenu = { showPowerMenu = true },
                                    onOpenEdit = onOpenEditAction,
                                    onOpenDeviceSettings = { onDismiss() },
                                    onOpenSettings = {
                                        try {
                                            val intent = Intent(context, com.supershade.MainActivity::class.java).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                            onDismiss()
                                        } catch (_: Exception) {}
                                    },
                                    onLockScreen = { viewModel.lockScreen() },
                                )
                            } else {
                                StatusBarRow(
                                    statusBar = state.statusBar,
                                    isEditing = isEditingTiles,
                                    onOpenPowerMenu = { showPowerMenu = true },
                                    onOpenEdit = onOpenEditAction,
                                    onOpenDeviceSettings = {
                                        onDismiss()
                                    },
                                    onOpenSettings = {
                                        try {
                                            val intent = Intent(context, com.supershade.MainActivity::class.java).apply {
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                            context.startActivity(intent)
                                            onDismiss()
                                        } catch (_: Exception) {}
                                    },
                                    onLockScreen = { viewModel.lockScreen() },
                                )
                            }
                        }

                        // Active View Content
                        // TOGETHER mode: single unified vertical feed (One UI 8/9 style)
                        // Separate modes: fluid horizontal panel slide
                        if (isTogether) {
                            // ── TOGETHER MODE: QS tiles on top, notifications below, one scrollable feed ──
                            Column(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .fillMaxWidth()
                                    .nestedScroll(nestedScrollConnection)
                                    .verticalScroll(rememberScrollState(), enabled = !isEditingTiles),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (state.theme == ShadeTheme.Pixel) {
                                    // ── Pixel Material Expressive Layout in Together Mode ──
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .draggable(
                                                orientation = Orientation.Vertical,
                                                enabled = !isEditingTiles,
                                                state = rememberDraggableState { delta ->
                                                    if (delta > 6f && !isQsExpanded) {
                                                        haptics.sheetDetent()
                                                        viewModel.setQsExpanded(true)
                                                    } else if (delta < -6f && isQsExpanded) {
                                                        haptics.sheetDetent()
                                                        viewModel.setQsExpanded(false)
                                                    }
                                                }
                                            )
                                    ) {
                                        PixelQuickSettingsGrid(
                                            tiles = state.tiles,
                                            isExpanded = isQsExpanded,
                                            isEditing = isEditingTiles,
                                            onToggleEdit = { isEditingTiles = !isEditingTiles },
                                            onMoveTile = { from, to -> viewModel.moveTile(from, to) },
                                            onRemoveTile = { viewModel.removeTile(it) },
                                            onAddTile = { viewModel.addTile(it) },
                                            onResetTiles = { viewModel.resetTiles() },
                                            onTileClick = handleTileClick,
                                            onTileLongClick = { viewModel.openTileDetail(it) },
                                        )
                                    }

                                    PixelBrightnessSlider(
                                        brightness = state.brightness,
                                        onBrightnessChange = { viewModel.setBrightness(it) },
                                    )

                                    state.media?.let { media ->
                                        PixelMediaCard(
                                                media = media,
                                                onPlayPause = { viewModel.mediaPlayPause() },
                                                onSkipNext = { viewModel.mediaSkipNext() },
                                                onSkipPrevious = { viewModel.mediaSkipPrevious() },
                                                onSeek = { viewModel.mediaSeek(it) },
                                                mediaCollapsed = mediaCollapsed,
                                                onToggleCollapse = { mediaCollapsed = !mediaCollapsed },
                                            )
                                    }
                                } else {
                                    // ── One UI Layout in Together Mode ──
                                    // Compact QS row (always visible at top, draggable to expand/collapse with spring physics)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .draggable(
                                                orientation = Orientation.Vertical,
                                                enabled = !isEditingTiles,
                                                state = rememberDraggableState { delta ->
                                                    if (delta > 10f && !isQsExpanded) {
                                                        haptics.sheetDetent()
                                                        viewModel.setQsExpanded(true)
                                                    } else if (delta < -10f && isQsExpanded) {
                                                        haptics.sheetDetent()
                                                        viewModel.setQsExpanded(false)
                                                    }
                                                }
                                            )
                                    ) {
                                        QuickSettingsGrid(
                                            tiles = state.tiles,
                                            theme = state.theme,
                                            isShizukuConnected = state.isShizukuConnected,
                                            isExpanded = isQsExpanded,
                                            tileShape = state.tileShape,
                                            tileSize = state.tileSize,
                                            tileColumns = state.tileColumns,
                                            showWideCards = isQsExpanded && state.showWideCards,
                                            isEditing = isEditingTiles,
                                            onToggleEdit = { isEditingTiles = !isEditingTiles },
                                            onMoveTile = { from, to -> viewModel.moveTile(from, to) },
                                            onRemoveTile = { viewModel.removeTile(it) },
                                            onAddTile = { viewModel.addTile(it) },
                                            onResetTiles = { viewModel.resetTiles() },
                                            onTileClick = handleTileClick,
                                            onTileLongClick = { viewModel.openTileDetail(it) },
                                            deviceControlMode = state.deviceControlMode,
                                            onRestoreDeviceControl = { viewModel.setDeviceControlMode(com.supershade.settings.DeviceControlMode.SHOW_WHEN_EXPANDED) },
                                        )
                                    }

                                    AnimatedVisibility(
                                        visible = (state.theme == ShadeTheme.OneUI) && (isEditingTiles || (state.deviceControlMode == com.supershade.settings.DeviceControlMode.SHOW_ALWAYS) || (state.deviceControlMode == com.supershade.settings.DeviceControlMode.SHOW_WHEN_EXPANDED && isQsExpanded)),
                                        enter = expandVertically(spring(0.8f, 380f)) + fadeIn(tween(140)),
                                        exit = shrinkVertically(tween(160)) + fadeOut(tween(120)),
                                    ) {
                                        OneUIDeviceControlRow(
                                            mode = state.deviceControlMode,
                                            isExpanded = isQsExpanded,
                                            isEditing = isEditingTiles,
                                            onRemove = { viewModel.setDeviceControlMode(com.supershade.settings.DeviceControlMode.DONT_SHOW) },
                                            onChangeMode = { viewModel.setDeviceControlMode(it) },
                                            onDismissShade = onDismiss,
                                        )
                                    }

                                    // Tactile Sliders Island in Together mode:
                                    // Brightness slider is always accessible at top (matching One UI compact quick panel);
                                    // Volume slider expands smoothly when QS is expanded.
                                    Surface(
                                        shape = shapeScheme.container,
                                        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f),
                                        border = getCardBorder(),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 2.dp),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            BrightnessSlider(
                                                brightness = state.brightness,
                                                onBrightnessChange = { viewModel.setBrightness(it) },
                                                compact = false,
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            AnimatedVisibility(
                                                visible = isQsExpanded,
                                                enter = expandVertically(spring(0.8f, 380f)) + fadeIn(tween(140)),
                                                exit = shrinkVertically(tween(160)) + fadeOut(tween(120)),
                                            ) {
                                                VolumeSlider(
                                                    compact = false,
                                                    onOpenVolumeMixer = { viewModel.openSoundModeDetail() },
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            }
                                        }
                                    }

                                    // Media card
                                    state.media?.let { media ->
                                        MediaCard(
                                                media = media,
                                                onPlayPause = { viewModel.mediaPlayPause() },
                                                onSkipNext = { viewModel.mediaSkipNext() },
                                                onSkipPrevious = { viewModel.mediaSkipPrevious() },
                                                onSeek = { viewModel.mediaSeek(it) },
                                                mediaCollapsed = mediaCollapsed,
                                                onToggleCollapse = { mediaCollapsed = !mediaCollapsed },
                                            )
                                    }
                                }

                                // Category bar + notification feed (inline, not in a nested LazyColumn
                                // since we're inside verticalScroll — so we expand the list inline)
                                val showCategoriesTogether = state.showCategoryBar &&
                                    state.classificationMode != com.supershade.settings.ClassificationMode.UNIFIED &&
                                    state.allNotifications.isNotEmpty()
                                if (showCategoriesTogether) {
                                    val activeCategories = remember(state.classificationMode) {
                                        com.supershade.settings.categoriesForMode(state.classificationMode)
                                    }
                                    CategoryBar(
                                        categories = activeCategories,
                                        selected = state.selectedCategory,
                                        onSelect = { viewModel.selectCategory(it) },
                                        counts = categoryCounts,
                                        mode = state.classificationMode,
                                    )
                                }

                                // In TOGETHER mode we use a non-lazy feed to stay inside the outer scroll
                                AnimatedContent(
                                    targetState = state.selectedCategory,
                                    transitionSpec = {
                                        (fadeIn(animationSpec = tween(180)) + slideInHorizontally(
                                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 450f),
                                            initialOffsetX = { fullWidth -> if (targetState.ordinal > initialState.ordinal) fullWidth / 4 else -fullWidth / 4 }
                                        )).togetherWith(
                                            fadeOut(animationSpec = tween(140)) + slideOutHorizontally(
                                                animationSpec = spring(dampingRatio = 0.85f, stiffness = 450f),
                                                targetOffsetX = { fullWidth -> if (targetState.ordinal > initialState.ordinal) -fullWidth / 4 else fullWidth / 4 }
                                            )
                                        )
                                    },
                                    label = "togetherCategoryTransition",
                                ) { _ ->
                                    TogetherNotificationFeed(
                                        notifications = state.visibleNotifications,
                                        onDismiss = { viewModel.dismissNotification(it) },
                                        onClearAll = { viewModel.clearAllNotifications() },
                                        onNotificationClick = { notification ->
                                            viewModel.launchNotification(notification)
                                            onDismiss()
                                        },
                                        onSnooze = { key, delayMs -> viewModel.snoozeNotification(key, delayMs) },
                                        onHideChannel = { pkg, ch -> viewModel.hideNotificationChannel(pkg, ch) },
                                        onOpenHistory = { viewModel.openHistorySheet() },
                                        pinnedKeys = state.pinnedKeys,
                                        onTogglePin = { viewModel.togglePinNotification(it) },
                                        compact = state.isNotificationCompact,
                                        onReply = { note, _ -> viewModel.recordReply(note) },
                                    )
                                }
                            }
                        } else {

                        // Separate/Combined panels: fluid continuous horizontal page tracking (One UI 9 style)
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            userScrollEnabled = !isEditingTiles,
                            beyondViewportPageCount = 1,
                        ) { page ->
                            val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
                            val clampedOffset = pageOffset.coerceIn(-1f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        alpha = 1f - kotlin.math.abs(clampedOffset) * 0.20f
                                        scaleX = 1f - kotlin.math.abs(clampedOffset) * 0.025f
                                        scaleY = 1f - kotlin.math.abs(clampedOffset) * 0.025f
                                    }
                            ) {
                                if (page == 0) {
                                    val hasVisibleNotifications = state.visibleNotifications.isNotEmpty()
                                    Column(
                                        modifier = Modifier.fillMaxSize(),
                                        verticalArrangement = Arrangement.Top,
                                    ) {
                                        // Media playback card (if active)
                                        state.media?.let { media ->
                                            if (state.theme == ShadeTheme.Pixel) {
                                                PixelMediaCard(
                                                    media = media,
                                                    onPlayPause = { viewModel.mediaPlayPause() },
                                                    onSkipNext = { viewModel.mediaSkipNext() },
                                                    onSkipPrevious = { viewModel.mediaSkipPrevious() },
                                                    onSeek = { viewModel.mediaSeek(it) },
                                                    mediaCollapsed = mediaCollapsed,
                                                    onToggleCollapse = { mediaCollapsed = !mediaCollapsed },
                                                )
                                            } else {
                                                MediaCard(
                                                    media = media,
                                                    onPlayPause = { viewModel.mediaPlayPause() },
                                                    onSkipNext = { viewModel.mediaSkipNext() },
                                                    onSkipPrevious = { viewModel.mediaSkipPrevious() },
                                                    onSeek = { viewModel.mediaSeek(it) },
                                                    mediaCollapsed = mediaCollapsed,
                                                    onToggleCollapse = { mediaCollapsed = !mediaCollapsed },
                                                )
                                            }
                                        }

                                        // Notification category bar
                                        val showCategoriesSplit = state.showCategoryBar &&
                                            state.classificationMode != com.supershade.settings.ClassificationMode.UNIFIED &&
                                            state.allNotifications.isNotEmpty()
                                        if (showCategoriesSplit) {
                                            val activeCategories = remember(state.classificationMode) {
                                                com.supershade.settings.categoriesForMode(state.classificationMode)
                                            }
                                            CategoryBar(
                                                categories = activeCategories,
                                                selected = state.selectedCategory,
                                                onSelect = { viewModel.selectCategory(it) },
                                                counts = categoryCounts,
                                                mode = state.classificationMode,
                                            )
                                        }

                                        // Notification feed: fill remaining space when populated, hug content when empty
                                        AnimatedContent(
                                            targetState = state.selectedCategory,
                                            transitionSpec = {
                                                (fadeIn(animationSpec = tween(180)) + slideInHorizontally(
                                                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 450f),
                                                    initialOffsetX = { fullWidth -> if (targetState.ordinal > initialState.ordinal) fullWidth / 4 else -fullWidth / 4 }
                                                )).togetherWith(
                                                    fadeOut(animationSpec = tween(140)) + slideOutHorizontally(
                                                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 450f),
                                                        targetOffsetX = { fullWidth -> if (targetState.ordinal > initialState.ordinal) -fullWidth / 4 else fullWidth / 4 }
                                                    )
                                                )
                                            },
                                            label = "separateCategoryTransition",
                                            modifier = Modifier
                                                .then(
                                                    if (hasVisibleNotifications) Modifier.weight(1f)
                                                    else Modifier.fillMaxWidth().wrapContentHeight()
                                                )
                                                .nestedScroll(nestedScrollConnection),
                                        ) { _ ->
                                            NotificationFeed(
                                                notifications = state.visibleNotifications,
                                                onDismiss = { viewModel.dismissNotification(it) },
                                                onClearAll = { viewModel.clearAllNotifications() },
                                                onNotificationClick = { notification ->
                                                    viewModel.launchNotification(notification)
                                                    onDismiss()
                                                },
                                                onSnooze = { key, delayMs -> viewModel.snoozeNotification(key, delayMs) },
                                                onHideChannel = { pkg, ch -> viewModel.hideNotificationChannel(pkg, ch) },
                                                onOpenHistory = { viewModel.openHistorySheet() },
                                                pinnedKeys = state.pinnedKeys,
                                                onTogglePin = { viewModel.togglePinNotification(it) },
                                                compact = state.isNotificationCompact,
                                                onReply = { note, _ -> viewModel.recordReply(note) },
                                                modifier = if (hasVisibleNotifications) {
                                                    Modifier.fillMaxSize()
                                                } else {
                                                    Modifier.fillMaxWidth().wrapContentHeight()
                                                },
                                            )
                                        }
                                    }
                                }
                            else {
                                // QUICK SETTINGS PANEL (Full Control Center)
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .nestedScroll(nestedScrollConnection)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    if (state.theme == ShadeTheme.Pixel) {
                                        PixelQuickSettingsGrid(
                                            tiles = state.tiles,
                                            isExpanded = true,
                                            isEditing = isEditingTiles,
                                            onToggleEdit = { isEditingTiles = !isEditingTiles },
                                            onMoveTile = { from, to -> viewModel.moveTile(from, to) },
                                            onRemoveTile = { viewModel.removeTile(it) },
                                            onAddTile = { viewModel.addTile(it) },
                                            onResetTiles = { viewModel.resetTiles() },
                                            onTileClick = handleTileClick,
                                            onTileLongClick = { viewModel.openTileDetail(it) },
                                        )

                                        PixelBrightnessSlider(
                                            brightness = state.brightness,
                                            onBrightnessChange = { viewModel.setBrightness(it) },
                                        )

                                        state.media?.let { media ->
                                            PixelMediaCard(
                                                media = media,
                                                onPlayPause = { viewModel.mediaPlayPause() },
                                                onSkipNext = { viewModel.mediaSkipNext() },
                                                onSkipPrevious = { viewModel.mediaSkipPrevious() },
                                                onSeek = { viewModel.mediaSeek(it) },
                                                mediaCollapsed = mediaCollapsed,
                                                onToggleCollapse = { mediaCollapsed = !mediaCollapsed },
                                            )
                                        }
                                    } else {
                                        QuickSettingsGrid(
                                            tiles = state.tiles,
                                            theme = state.theme,
                                            isShizukuConnected = state.isShizukuConnected,
                                            isExpanded = true,
                                            tileShape = state.tileShape,
                                            tileSize = state.tileSize,
                                            tileColumns = state.tileColumns,
                                            showWideCards = state.showWideCards,
                                            isEditing = isEditingTiles,
                                            onToggleEdit = { isEditingTiles = !isEditingTiles },
                                            onMoveTile = { from, to -> viewModel.moveTile(from, to) },
                                            onRemoveTile = { viewModel.removeTile(it) },
                                            onAddTile = { viewModel.addTile(it) },
                                            onResetTiles = { viewModel.resetTiles() },
                                            onTileClick = handleTileClick,
                                            onTileLongClick = { viewModel.openTileDetail(it) },
                                            deviceControlMode = state.deviceControlMode,
                                            onRestoreDeviceControl = { viewModel.setDeviceControlMode(com.supershade.settings.DeviceControlMode.SHOW_WHEN_EXPANDED) },
                                        )

                                        if (state.theme == ShadeTheme.OneUI) {
                                            OneUIDeviceControlRow(
                                                mode = state.deviceControlMode,
                                                isExpanded = true,
                                                isEditing = isEditingTiles,
                                                onRemove = { viewModel.setDeviceControlMode(com.supershade.settings.DeviceControlMode.DONT_SHOW) },
                                                onChangeMode = { viewModel.setDeviceControlMode(it) },
                                                onDismissShade = onDismiss,
                                            )
                                        }

                                        // Full tactile sliders island (Brightness & Volume)
                                        Surface(
                                            shape = shapeScheme.container,
                                            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f),
                                            border = getCardBorder(),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 3.dp),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                BrightnessSlider(
                                                    brightness = state.brightness,
                                                    onBrightnessChange = { viewModel.setBrightness(it) },
                                                    compact = false,
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                VolumeSlider(
                                                    compact = false,
                                                    onOpenVolumeMixer = { viewModel.openSoundModeDetail() },
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            }
                                        }

                                        // Media playback card (if active)
                                        state.media?.let { media ->
                                            MediaCard(
                                                media = media,
                                                onPlayPause = { viewModel.mediaPlayPause() },
                                                onSkipNext = { viewModel.mediaSkipNext() },
                                                onSkipPrevious = { viewModel.mediaSkipPrevious() },
                                                onSeek = { viewModel.mediaSeek(it) },
                                                mediaCollapsed = mediaCollapsed,
                                                onToggleCollapse = { mediaCollapsed = !mediaCollapsed },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } // end else isTogether

                        // Bottom Panel Switcher Pill (accessibility and quick-switching dock)
                        if (state.showPanelSwitcherPill) {
                            if (!isCombined) {
                                // Separate (Split) mode: Horizontal segmented pill dock
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f),
                                        border = getCardBorder(),
                                    ) {
                                        Row(modifier = Modifier.padding(3.dp)) {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = if (state.activePanel == ShadePanel.NOTIFICATIONS) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .clickable {
                                                        haptics.lightTap()
                                                        viewModel.setActivePanel(ShadePanel.NOTIFICATIONS)
                                                    },
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Text(
                                                        text = "Notifications",
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = if (state.activePanel == ShadePanel.NOTIFICATIONS) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    if (state.allNotifications.isNotEmpty()) {
                                                        Surface(
                                                            shape = CircleShape,
                                                            color = if (state.activePanel == ShadePanel.NOTIFICATIONS) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant,
                                                            modifier = Modifier.size(18.dp),
                                                        ) {
                                                            Box(contentAlignment = Alignment.Center) {
                                                                Text(
                                                                    text = "${state.allNotifications.size}",
                                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                                                    color = if (state.activePanel == ShadePanel.NOTIFICATIONS) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = if (state.activePanel == ShadePanel.QUICK_SETTINGS) MaterialTheme.colorScheme.primary else Color.Transparent,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(50))
                                                    .clickable {
                                                        haptics.lightTap()
                                                        viewModel.setActivePanel(ShadePanel.QUICK_SETTINGS)
                                                    },
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                ) {
                                                    Text(
                                                        text = "Quick Settings",
                                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                        color = if (state.activePanel == ShadePanel.QUICK_SETTINGS) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                // Combined (Together) mode: Vertical compact pill button
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.50f),
                                        border = getCardBorder(),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .clickable {
                                                haptics.lightTap()
                                                if (state.activePanel == ShadePanel.NOTIFICATIONS) {
                                                    viewModel.setActivePanel(ShadePanel.QUICK_SETTINGS)
                                                } else {
                                                    viewModel.setActivePanel(ShadePanel.NOTIFICATIONS)
                                                }
                                            },
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (state.activePanel == ShadePanel.NOTIFICATIONS)
                                                    Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = if (state.activePanel == ShadePanel.NOTIFICATIONS)
                                                    "Quick Settings" else "Notifications",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Bottom drag-handle — swipe up to dismiss with spring physics, or tap for fast quick-close
                        var hasHandleFiredHaptic by remember { mutableStateOf(false) }
                        val handlePullProgress = (-dragOffset.value / dismissThresholdPx).coerceIn(0f, 1.5f)
                        val animatedHandleWidth by animateDpAsState(
                            targetValue = (44 + 24 * handlePullProgress).dp,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow,
                            ),
                            label = "handleWidth",
                        )
                        val animatedHandleAlpha by animateFloatAsState(
                            targetValue = (0.40f + 0.35f * handlePullProgress).coerceIn(0.40f, 0.85f),
                            animationSpec = tween(120),
                            label = "handleAlpha",
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable {
                                    haptics.sheetDetent()
                                    coroutineScope.launch {
                                        dragOffset.animateTo(-screenHeightPx, tween(180))
                                        onDismiss()
                                    }
                                }
                                .padding(top = 4.dp, bottom = 10.dp),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(animatedHandleWidth)
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = animatedHandleAlpha)),
                            )
                        }
                    }

                    // Floating Notification Undo Pill
                    NotificationUndoBar(
                        lastDismissed = state.lastDismissedNotification,
                        onUndo = { viewModel.undoDismissNotification() },
                        onClearUndo = { viewModel.clearUndoNotification() },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 36.dp),
                    )
                }
            }

            // In-shade Tile Detail Sheet (Flashlight multi-level control, Wi-Fi details, Bluetooth devices)
            AnimatedVisibility(
                visible = state.activeTileDetail != null,
                enter = slideInVertically(spring(dampingRatio = 0.82f, stiffness = 420f)) { it } + fadeIn(tween(160)),
                exit = slideOutVertically(tween(180)) { it } + fadeOut(tween(140)),
            ) {
                state.activeTileDetail?.let { detail ->
                    QuickTileDetailSheet(
                        detailState = detail,
                        onDismiss = { viewModel.closeTileDetail() },
                        onSetTorchStrength = { viewModel.setTorchStrength(it) },
                        onToggleTorch = { viewModel.toggleTorchInDetail() },
                        onSetRingerMode = { viewModel.setRingerModeInDetail(it) },
                        onSetStreamVolume = { stream, vol -> viewModel.setStreamVolumeInDetail(stream, vol) },
                        onToggleDnd = { viewModel.toggleDndInDetail() },
                        onSetDndDuration = { viewModel.setDndDuration(it) },
                        onToggleHotspot = { viewModel.toggleHotspotInDetail() },
                    )
                }
            }

            // Quick Power Menu Dialog (Overlaid on top of shade panel)
            AnimatedVisibility(
                visible = showPowerMenu,
                enter = fadeIn(tween(160)) + scaleIn(spring(dampingRatio = 0.82f, stiffness = 420f), initialScale = 0.92f),
                exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.92f),
            ) {
                PowerMenuDialog(
                    onDismiss = { showPowerMenu = false },
                    onLockScreen = {
                        showPowerMenu = false
                        viewModel.lockScreen()
                        onDismiss()
                    },
                    onRestart = {
                        showPowerMenu = false
                        viewModel.restartDevice()
                        onDismiss()
                    },
                    onPowerOff = {
                        showPowerMenu = false
                        viewModel.powerOffDevice()
                        onDismiss()
                    },
                    onSystemPowerDialog = {
                        showPowerMenu = false
                        viewModel.openSystemPowerDialog()
                        onDismiss()
                    },
                    onRestartSystemUI = {
                        showPowerMenu = false
                        viewModel.restartSystemUI()
                        onDismiss()
                    },
                    onRebootRecovery = {
                        showPowerMenu = false
                        viewModel.rebootRecovery()
                        onDismiss()
                    },
                    onRebootBootloader = {
                        showPowerMenu = false
                        viewModel.rebootBootloader()
                        onDismiss()
                    },
                    isShizukuActive = state.isShizukuConnected,
                )
            }

            // In-shade Notification History Sheet (Dismissed notifications log)
            NotificationHistorySheet(
                isOpen = state.isHistorySheetOpen,
                history = state.dismissedHistory,
                onDismiss = { viewModel.closeHistorySheet() },
                onClearHistory = { viewModel.clearDismissedHistory() },
                snoozedRecords = state.snoozedRecords,
                onUnsnooze = { viewModel.unsnoozeNotification(it) },
            )

            volumePrompt?.let { prompt ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { viewModel.dismissVolumeRestorePrompt() },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 6.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 28.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = if (prompt.reason == "dnd_off") "Do Not Disturb is off" else "Restore volume?",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (prompt.reason == "dnd_off") "Restore ringer and media volume, or keep muted." else "Volume is currently muted. Restore sound or leave it muted.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                androidx.compose.material3.TextButton(
                                    onClick = { viewModel.dismissVolumeRestorePrompt() }
                                ) { Text("Keep muted") }
                                androidx.compose.material3.TextButton(
                                    onClick = { viewModel.restoreVolumeFromPrompt(includeMedia = prompt.canRestoreMedia) }
                                ) { Text("Restore") }
                            }
                        }
                    }
                }                
                
                
            }
        }
    }
}
}
