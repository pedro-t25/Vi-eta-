package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ComicEntity
import com.example.data.repository.CoverStatus
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CoralError
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceHighlight
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.WarmIvory

@Composable
fun CoverArtwork(
    comic: ComicEntity,
    coverStatus: CoverStatus?,
    bitmapProvider: (ComicEntity) -> Bitmap?,
    onEnsureLoaded: ((Int, Int) -> Unit)? = null,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    showFormatBadge: Boolean = true,
    showProgressOverlay: Boolean = true
) {
    val shape = RoundedCornerShape(cornerRadius)
    val bitmap = remember(comic.uriString, comic.fileSize, comic.lastModified, coverStatus) {
        bitmapProvider(comic)
    }

    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(ObsidianSurfaceElevated)
            .border(1.dp, SlateBorder.copy(alpha = 0.65f), shape)
    ) {
        val targetW = constraints.maxWidth
        val targetH = constraints.maxHeight

        LaunchedEffect(
            comic.uriString,
            comic.fileSize,
            comic.lastModified,
            coverStatus,
            bitmap == null,
            targetW,
            targetH
        ) {
            if (bitmap == null && coverStatus !is CoverStatus.Failed && targetW > 0 && targetH > 0) {
                onEnsureLoaded?.invoke(targetW, targetH)
            }
        }

        if (bitmap != null) {
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = comic.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (coverStatus is CoverStatus.Failed) {
            CoverFailedPlaceholder(title = comic.title)
        } else {
            CoverLoadingPlaceholder(
                title = comic.title,
                format = comic.format
            )
        }

        // Subtle spine highlight on left edge for book depth
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to Color.White.copy(alpha = 0.14f),
                        0.03f to Color.Black.copy(alpha = 0.25f),
                        0.07f to Color.Transparent,
                        1.0f to Color.Transparent
                    )
                )
        )

        if (showFormatBadge) {
            Surface(
                color = ObsidianBackground.copy(alpha = 0.78f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
            ) {
                Text(
                    text = comic.format,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (comic.format == "PDF") WarmIvory else AmberGold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }

        if (showProgressOverlay && comic.totalPages > 0 && comic.lastPage > 0) {
            val isDone = comic.lastPage >= comic.totalPages - 1
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.85f)
                        )
                    )
                    .padding(top = 18.dp, bottom = 8.dp, start = 8.dp, end = 8.dp)
            ) {
                Text(
                    text = if (isDone) {
                        stringResource(R.string.completed_badge)
                    } else {
                        "${comic.lastPage + 1}/${comic.totalPages}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDone) AmberGold else WarmIvory,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.22f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(comic.progressFraction.coerceIn(0.04f, 1f))
                            .height(3.dp)
                            .background(AmberGold)
                    )
                }
            }
        }
    }
}

@Composable
fun CoverLoadingPlaceholder(
    title: String,
    format: String
) {
    val transition = rememberInfiniteTransition(label = "cover_pulse")
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(850),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        ObsidianSurfaceHighlight.copy(alpha = pulseAlpha),
                        ObsidianSurface
                    )
                )
            )
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                CircularProgressIndicator(
                    color = AmberGold.copy(alpha = 0.85f),
                    trackColor = SlateBorder.copy(alpha = 0.35f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(44.dp)
                )
                Icon(
                    imageVector = if (format == "PDF") Icons.Rounded.PictureAsPdf else Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = AmberGold.copy(alpha = 0.75f),
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = SlateMuted,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun CoverFailedPlaceholder(
    title: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        ObsidianSurfaceElevated,
                        ObsidianSurface
                    )
                )
            )
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.BrokenImage,
                contentDescription = stringResource(R.string.cover_failed),
                tint = CoralError.copy(alpha = 0.8f),
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.cover_failed),
                style = MaterialTheme.typography.labelSmall,
                color = CoralError.copy(alpha = 0.85f),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = SlateMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
fun CoverReflection(
    comic: ComicEntity,
    coverStatus: CoverStatus?,
    bitmapProvider: (ComicEntity) -> Bitmap?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp
) {
    val bitmap = remember(comic.uriString, comic.fileSize, comic.lastModified, coverStatus) {
        bitmapProvider(comic)
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(topStart = cornerRadius, topEnd = cornerRadius))
    ) {
        if (bitmap != null) {
            val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
            Image(
                bitmap = imageBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.BottomCenter,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleY = -1f
                        alpha = 0.38f
                    }
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ObsidianSurfaceElevated.copy(alpha = 0.25f))
            )
        }

        // Soft fade-out reflection mask blending cleanly into ObsidianBackground
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to ObsidianBackground.copy(alpha = 0.32f),
                        0.45f to ObsidianBackground.copy(alpha = 0.84f),
                        1.0f to ObsidianBackground
                    )
                )
        )
    }
}
