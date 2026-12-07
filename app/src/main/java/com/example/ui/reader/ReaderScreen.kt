package com.example.ui.reader

import android.app.Activity
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R
import com.example.data.engine.DocumentErrorReason
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CoralError
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.WarmIvory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun ReaderScreen(
    sessionState: ReaderSessionState,
    isMangaMode: Boolean,
    onPageSelected: (Int) -> Unit,
    onRequestHighRes: (Int, Float) -> Unit,
    onToggleMangaMode: () -> Unit,
    onClose: () -> Unit
) {
    BackHandler {
        onClose()
    }

    var hudVisible by remember { mutableStateOf(false) }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }

    // Manage immersive system bars cleanly
    val view = LocalView.current
    DisposableEffect(hudVisible, view) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hudVisible) {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("reader_screen")
    ) {
        when (sessionState) {
            is ReaderSessionState.Idle,
            is ReaderSessionState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { hudVisible = !hudVisible })
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = AmberGold)
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.loading_document),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SlateMuted
                        )
                    }
                }
            }

            is ReaderSessionState.Error -> {
                ReaderErrorView(
                    reason = sessionState.reason,
                    onBack = onClose
                )
            }

            is ReaderSessionState.Ready -> {
                androidx.compose.runtime.key(sessionState.comic.uriString, sessionState.totalPages) {
                val pagerState = rememberPagerState(
                    initialPage = sessionState.initialPage,
                    pageCount = { sessionState.totalPages }
                )
                val scope = rememberCoroutineScope()

                LaunchedEffect(pagerState) {
                    snapshotFlow { pagerState.settledPage }
                        .distinctUntilChanged()
                        .collect { page ->
                            isCurrentPageZoomed = false
                            onPageSelected(page)
                        }
                }

                HorizontalPager(
                    state = pagerState,
                    reverseLayout = isMangaMode,
                    beyondViewportPageCount = 1,
                    userScrollEnabled = !isCurrentPageZoomed,
                    key = { index -> index },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("reader_pager")
                ) { pageIndex ->
                    val bitmap = sessionState.loadedPages[pageIndex]
                    val isCurrent = pagerState.currentPage == pageIndex

                    ZoomableComicPage(
                        bitmap = bitmap,
                        pageIndex = pageIndex,
                        isCurrentPage = isCurrent,
                        onToggleHud = { hudVisible = !hudVisible },
                        onZoomStateChanged = { zoomed ->
                            if (isCurrent) {
                                isCurrentPageZoomed = zoomed
                            }
                        },
                        onRequestHighRes = { zoomScale ->
                            onRequestHighRes(pageIndex, zoomScale)
                        }
                    )
                }

                // Minimalist Top HUD Bar
                AnimatedVisibility(
                    visible = hudVisible,
                    enter = fadeIn(tween(180)) + slideInVertically { -it },
                    exit = fadeOut(tween(180)) + slideOutVertically { -it },
                    modifier = Modifier.align(Alignment.TopCenter)
                ) {
                    ReaderTopBar(
                        title = sessionState.comic.title,
                        isMangaMode = isMangaMode,
                        onToggleMangaMode = onToggleMangaMode,
                        onBack = onClose
                    )
                }

                // Minimalist Bottom HUD Bar with page indicator & slider
                AnimatedVisibility(
                    visible = hudVisible,
                    enter = fadeIn(tween(180)) + slideInVertically { it },
                    exit = fadeOut(tween(180)) + slideOutVertically { it },
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    ReaderBottomBar(
                        currentPage = pagerState.currentPage,
                        totalPages = sessionState.totalPages,
                        isMangaMode = isMangaMode,
                        onSeekToPage = { targetPage ->
                            scope.launch {
                                pagerState.scrollToPage(targetPage)
                            }
                        }
                    )
                }
                }
            }
        }
    }
}

@Composable
private fun ZoomableComicPage(
    bitmap: Bitmap?,
    pageIndex: Int,
    isCurrentPage: Boolean,
    onToggleHud: () -> Unit,
    onZoomStateChanged: (Boolean) -> Unit,
    onRequestHighRes: (Float) -> Unit
) {
    var scale by remember(pageIndex) { mutableFloatStateOf(1f) }
    var offset by remember(pageIndex) { mutableStateOf(Offset.Zero) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && scale != 1f) {
            scale = 1f
            offset = Offset.Zero
        } else if (isCurrentPage) {
            onZoomStateChanged(scale > 1.02f)
        }
    }

    LaunchedEffect(scale) {
        if (isCurrentPage) {
            onZoomStateChanged(scale > 1.02f)
        }
        if (scale > 1.35f) {
            delay(160)
            onRequestHighRes(scale)
        }
    }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val containerWidthPx = with(density) { maxWidth.toPx() }
        val containerHeightPx = with(density) { maxHeight.toPx() }

        fun clampOffset(targetOffset: Offset, targetScale: Float): Offset {
            if (targetScale <= 1.01f) return Offset.Zero
            val maxX = ((containerWidthPx * targetScale) - containerWidthPx) / 2f
            val maxY = ((containerHeightPx * targetScale) - containerHeightPx) / 2f
            return Offset(
                x = targetOffset.x.coerceIn(-maxX.coerceAtLeast(0f), maxX.coerceAtLeast(0f)),
                y = targetOffset.y.coerceIn(-maxY.coerceAtLeast(0f), maxY.coerceAtLeast(0f))
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(pageIndex, containerWidthPx, containerHeightPx) {
                    detectTapGestures(
                        onTap = { onToggleHud() },
                        onDoubleTap = { tapOffset ->
                            scope.launch {
                                val startScale = scale
                                val endScale = if (startScale > 1.2f) 1f else 2.5f
                                val startOffset = offset
                                val endOffset = if (endScale == 1f) {
                                    Offset.Zero
                                } else {
                                    val center = Offset(containerWidthPx / 2f, containerHeightPx / 2f)
                                    val focalShift = (center - tapOffset) * (endScale - 1f)
                                    clampOffset(focalShift, endScale)
                                }

                                val animScale = Animatable(startScale)
                                val animOffset = Animatable(startOffset, Offset.VectorConverter)
                                launch {
                                    animScale.animateTo(
                                        endScale,
                                        tween(240, easing = FastOutSlowInEasing)
                                    ) {
                                        scale = value
                                    }
                                }
                                launch {
                                    animOffset.animateTo(
                                        endOffset,
                                        tween(240, easing = FastOutSlowInEasing)
                                    ) {
                                        offset = value
                                    }
                                }
                            }
                        }
                    )
                }
                .pointerInput(pageIndex, containerWidthPx, containerHeightPx) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        var wasPinching = false
                        do {
                            val event = awaitPointerEvent()
                            val pointerCount = event.changes.count { it.pressed }
                            if (pointerCount >= 2) {
                                wasPinching = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
                                val nextOffset = clampOffset(offset + panChange, nextScale)
                                scale = nextScale
                                offset = nextOffset
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else if (pointerCount == 1 && (scale > 1.02f || wasPinching)) {
                                // Only pan when zoomed in; never allow accidental page swipe while zoomed
                                val panChange = event.calculatePan()
                                if (panChange != Offset.Zero) {
                                    offset = clampOffset(offset + panChange, scale)
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })

                        if (scale < 1.03f) {
                            scale = 1f
                            offset = Offset.Zero
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
                Image(
                    bitmap = imageBitmap,
                    contentDescription = stringResource(R.string.page_indicator, pageIndex + 1, pageIndex + 1),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            } else {
                CircularProgressIndicator(
                    color = AmberGold.copy(alpha = 0.8f),
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
    }
}

@Composable
private fun ReaderTopBar(
    title: String,
    isMangaMode: Boolean,
    onToggleMangaMode: () -> Unit,
    onBack: () -> Unit
) {
    Surface(
        color = Color(0xD90B0D12),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("reader_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                    tint = WarmIvory
                )
            }

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = WarmIvory,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp)
            )

            FilterChip(
                selected = isMangaMode,
                onClick = onToggleMangaMode,
                label = {
                    Text(
                        text = stringResource(R.string.manga_mode),
                        style = MaterialTheme.typography.labelMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = ObsidianSurfaceElevated,
                    labelColor = SlateMuted,
                    iconColor = SlateMuted,
                    selectedContainerColor = AmberGold.copy(alpha = 0.2f),
                    selectedLabelColor = AmberGold,
                    selectedLeadingIconColor = AmberGold
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isMangaMode,
                    borderColor = Color.Transparent,
                    selectedBorderColor = AmberGold.copy(alpha = 0.6f)
                ),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .testTag("manga_mode_toggle")
            )
        }
    }
}

@Composable
private fun ReaderBottomBar(
    currentPage: Int,
    totalPages: Int,
    isMangaMode: Boolean,
    onSeekToPage: (Int) -> Unit
) {
    Surface(
        color = Color(0xD90B0D12),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.page_indicator, currentPage + 1, totalPages),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = WarmIvory,
                    modifier = Modifier.testTag("reader_page_counter")
                )
                if (isMangaMode) {
                    Text(
                        text = "← ${stringResource(R.string.manga_mode)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AmberGold
                    )
                }
            }

            if (totalPages > 1) {
                Spacer(modifier = Modifier.height(4.dp))
                val sliderDirection = if (isMangaMode) LayoutDirection.Rtl else LayoutDirection.Ltr
                CompositionLocalProvider(LocalLayoutDirection provides sliderDirection) {
                    Slider(
                        value = currentPage.toFloat(),
                        onValueChange = { value ->
                            onSeekToPage(value.roundToInt().coerceIn(0, totalPages - 1))
                        },
                        valueRange = 0f..(totalPages - 1).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = AmberGold,
                            activeTrackColor = AmberGold,
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reader_page_slider")
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderErrorView(
    reason: DocumentErrorReason,
    onBack: () -> Unit
) {
    val messageRes = when (reason) {
        DocumentErrorReason.CORRUPT -> R.string.error_corrupt
        DocumentErrorReason.PASSWORD_PROTECTED -> R.string.error_password_protected
        DocumentErrorReason.UNSUPPORTED_FORMAT -> R.string.error_unsupported
        DocumentErrorReason.RAR5_UNSUPPORTED -> R.string.error_rar5_junrar
        DocumentErrorReason.EMPTY_ARCHIVE -> R.string.error_empty_archive
        DocumentErrorReason.ACCESS_DENIED -> R.string.error_access
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBackground)
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 380.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = CoralError,
                modifier = Modifier.size(52.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(messageRes),
                style = MaterialTheme.typography.bodyLarge,
                color = WarmIvory,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Button(
                onClick = onBack,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AmberGold,
                    contentColor = Color(0xFF1A1205)
                ),
                modifier = Modifier.height(48.dp)
            ) {
                Text(text = stringResource(R.string.back))
            }
        }
    }
}
