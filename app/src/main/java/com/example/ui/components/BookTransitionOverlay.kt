package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import android.graphics.Bitmap
import com.example.data.local.ComicEntity
import com.example.data.repository.CoverStatus
import kotlin.math.roundToInt

data class BookTransitionData(
    val comic: ComicEntity,
    val sourceBounds: Rect?,
    val isOpening: Boolean
)

/**
 * YACReader-inspired 3D book cover opening and closing transition.
 * When opening, the cover scales to full-screen while swinging open around its left spine.
 * When closing, it performs the exact reverse animation back onto the library item's bounds.
 */
@Composable
fun BookTransitionOverlay(
    transition: BookTransitionData,
    coverStatus: CoverStatus?,
    bitmapProvider: (ComicEntity) -> Bitmap?,
    onAnimationFinished: () -> Unit
) {
    val density = LocalDensity.current
    val progress = remember(transition) {
        Animatable(if (transition.isOpening) 0f else 1f)
    }

    LaunchedEffect(transition) {
        val target = if (transition.isOpening) 1f else 0f
        progress.animateTo(
            targetValue = target,
            animationSpec = tween(
                durationMillis = if (transition.isOpening) 460 else 410,
                easing = FastOutSlowInEasing
            )
        )
        onAnimationFinished()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val fullWidthPx = with(density) { maxWidth.toPx() }
        val fullHeightPx = with(density) { maxHeight.toPx() }

        val fallbackWidth = fullWidthPx * 0.45f
        val fallbackHeight = fallbackWidth * 1.42f
        val fallbackBounds = Rect(
            left = (fullWidthPx - fallbackWidth) / 2f,
            top = (fullHeightPx - fallbackHeight) / 2f,
            right = (fullWidthPx + fallbackWidth) / 2f,
            bottom = (fullHeightPx + fallbackHeight) / 2f
        )

        val startBounds = transition.sourceBounds?.takeIf { it.width > 10f && it.height > 10f }
            ?: fallbackBounds

        val t = progress.value
        val curLeft = lerp(startBounds.left, 0f, t)
        val curTop = lerp(startBounds.top, 0f, t)
        val curWidth = lerp(startBounds.width, fullWidthPx, t)
        val curHeight = lerp(startBounds.height, fullHeightPx, t)

        // Backdrop dims smoothly to full black reader interior
        val backdropAlpha = (t * 1.35f).coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = backdropAlpha))
        )

        // Swinging cover rotating open around its left spine (0f, 0.5f)
        val rotationYDeg = lerp(0f, -102f, t)
        val coverAlpha = if (t < 0.68f) {
            1f
        } else {
            (1f - ((t - 0.68f) / 0.32f)).coerceIn(0f, 1f)
        }
        val cornerDp = lerp(14f, 0f, t).dp

        val widthDp = with(density) { curWidth.toDp() }
        val heightDp = with(density) { curHeight.toDp() }

        CoverArtwork(
            comic = transition.comic,
            coverStatus = coverStatus,
            bitmapProvider = bitmapProvider,
            cornerRadius = cornerDp,
            showFormatBadge = false,
            showProgressOverlay = false,
            modifier = Modifier
                .offset { IntOffset(curLeft.roundToInt(), curTop.roundToInt()) }
                .size(width = widthDp, height = heightDp)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    cameraDistance = 16f * density.density
                    rotationY = rotationYDeg
                    alpha = coverAlpha
                }
        )
    }
}
