package com.example.ui.library

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import android.graphics.Bitmap
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.zIndex
import com.example.R
import com.example.data.local.ComicEntity
import com.example.data.local.LibraryViewMode
import com.example.data.repository.CoverStatus
import com.example.ui.components.CoverArtwork
import com.example.ui.theme.AmberGold
import com.example.ui.theme.CoralError
import com.example.ui.theme.ObsidianBackground
import com.example.ui.theme.ObsidianSurfaceElevated
import com.example.ui.theme.ObsidianSurfaceHighlight
import com.example.ui.theme.SlateBorder
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.WarmIvory
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    coverStates: Map<String, CoverStatus>,
    coverCacheKeyProvider: (ComicEntity) -> String,
    bitmapProvider: (ComicEntity) -> Bitmap?,
    onEnsureCoverLoaded: (ComicEntity, Int, Int) -> Unit,
    onUpdateCoverPriorities: (List<ComicEntity>, List<ComicEntity>, Int, Int) -> Unit,
    onPickFolder: () -> Unit,
    onSelectLocation: (String) -> Unit,
    onToggleLocationCollapsed: (String, Boolean) -> Unit,
    onRetryLocation: (String) -> Unit,
    onScrollToLocationConsumed: () -> Unit,
    onRenameLocation: (String, String) -> Unit,
    onRemoveLocation: (String) -> Unit,
    onCarouselPageChanged: (String, Int) -> Unit,
    onRefresh: () -> Unit,
    onToggleViewMode: () -> Unit,
    onOpenComic: (ComicEntity, Rect?) -> Unit,
    onDismissError: () -> Unit,
    coverBoundsRegistry: MutableMap<String, Rect> = remember { mutableStateMapOf() }
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var renamingLocation by remember { mutableStateOf<LocationItem?>(null) }
    var removingLocation by remember { mutableStateOf<LocationItem?>(null) }

    LaunchedEffect(uiState.errorMessage) {
        val msg = uiState.errorMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onDismissError()
        }
    }

    Scaffold(
        containerColor = ObsidianBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xFF101420),
                        0.45f to ObsidianBackground,
                        1f to Color(0xFF07080B)
                    )
                )
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                val topBarCount = if (uiState.viewMode == LibraryViewMode.CAROUSEL) {
                    uiState.locations.sumOf { it.fileCount }
                } else {
                    uiState.comics.size
                }
                LibraryTopBar(
                    comicCount = topBarCount,
                    hasLocations = uiState.locations.isNotEmpty(),
                    viewMode = uiState.viewMode,
                    isScanning = uiState.isScanning,
                    onToggleViewMode = onToggleViewMode,
                    onRefresh = onRefresh,
                    onPickFolder = onPickFolder
                )

                if (uiState.locations.isNotEmpty() && uiState.viewMode == LibraryViewMode.GRID) {
                    LocationChipsRow(
                        locations = uiState.locations,
                        selectedLocationUri = uiState.selectedLocationUri,
                        onSelectLocation = onSelectLocation,
                        onAddLocation = onPickFolder,
                        onRequestRename = { renamingLocation = it },
                        onRequestRemove = { removingLocation = it }
                    )
                }

                AnimatedVisibility(visible = uiState.isScanning) {
                    LinearProgressIndicator(
                        color = AmberGold,
                        trackColor = ObsidianSurfaceElevated,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                    )
                }

                val unavailableLoc = uiState.unavailableLocation
                if (uiState.viewMode == LibraryViewMode.GRID &&
                    unavailableLoc != null &&
                    uiState.comics.isNotEmpty()
                ) {
                    UnavailableFolderBanner(
                        locationName = unavailableLoc.displayName,
                        onRetry = onRefresh,
                        onReselect = onPickFolder
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    when {
                        uiState.locations.isEmpty() -> {
                            EmptyNoFolderState(onPickFolder = onPickFolder)
                        }

                        uiState.viewMode == LibraryViewMode.CAROUSEL -> {
                            StackedCarouselsView(
                                locations = uiState.locations,
                                comicsByFolder = uiState.comicsByFolder,
                                isScanning = uiState.isScanning,
                                scrollToLocationUri = uiState.scrollToLocationUri,
                                onScrollToLocationConsumed = onScrollToLocationConsumed,
                                coverStates = coverStates,
                                coverCacheKeyProvider = coverCacheKeyProvider,
                                bitmapProvider = bitmapProvider,
                                onEnsureCoverLoaded = onEnsureCoverLoaded,
                                onUpdateCoverPriorities = onUpdateCoverPriorities,
                                onToggleLocationCollapsed = onToggleLocationCollapsed,
                                onRequestRename = { renamingLocation = it },
                                onRequestRemove = { removingLocation = it },
                                onRetryLocation = onRetryLocation,
                                onPickFolder = onPickFolder,
                                onCarouselPageChanged = onCarouselPageChanged,
                                onOpenComic = onOpenComic,
                                onRegisterBounds = { uri, rect -> coverBoundsRegistry[uri] = rect }
                            )
                        }

                        unavailableLoc != null && uiState.comics.isEmpty() && !uiState.isScanning -> {
                            UnavailableFolderFullState(
                                locationName = unavailableLoc.displayName,
                                onRetry = onRefresh,
                                onReselect = onPickFolder
                            )
                        }

                        uiState.comics.isEmpty() && !uiState.isScanning -> {
                            EmptyFolderNoComicsState(
                                onPickFolder = onPickFolder,
                                onRefresh = onRefresh
                            )
                        }

                        uiState.comics.isEmpty() && uiState.isScanning -> {
                            ScanningPlaceholderState()
                        }

                        else -> {
                            ComicGridView(
                                comics = uiState.comics,
                                coverStates = coverStates,
                                coverCacheKeyProvider = coverCacheKeyProvider,
                                bitmapProvider = bitmapProvider,
                                onEnsureCoverLoaded = onEnsureCoverLoaded,
                                onUpdateCoverPriorities = onUpdateCoverPriorities,
                                onOpenComic = onOpenComic,
                                onRegisterBounds = { uri, rect -> coverBoundsRegistry[uri] = rect }
                            )
                        }
                    }
                }
            }
        }
    }

    renamingLocation?.let { loc ->
        RenameLocationDialog(
            initialName = loc.displayName,
            onDismiss = { renamingLocation = null },
            onConfirm = { newName ->
                onRenameLocation(loc.uriString, newName)
                renamingLocation = null
            }
        )
    }

    removingLocation?.let { loc ->
        RemoveLocationDialog(
            locationName = loc.displayName,
            onDismiss = { removingLocation = null },
            onConfirm = {
                onRemoveLocation(loc.uriString)
                removingLocation = null
            }
        )
    }
}

@Composable
private fun LibraryTopBar(
    comicCount: Int,
    hasLocations: Boolean,
    viewMode: LibraryViewMode,
    isScanning: Boolean,
    onToggleViewMode: () -> Unit,
    onRefresh: () -> Unit,
    onPickFolder: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
                color = WarmIvory
            )
            if (hasLocations) {
                val subtitle = if (isScanning) {
                    stringResource(R.string.scanning_folder)
                } else {
                    stringResource(R.string.files_found, comicCount)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (hasLocations) {
                IconButton(
                    onClick = onToggleViewMode,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("toggle_view_button")
                ) {
                    Icon(
                        imageVector = if (viewMode == LibraryViewMode.CAROUSEL) {
                            Icons.Rounded.GridView
                        } else {
                            Icons.Rounded.ViewCarousel
                        },
                        contentDescription = if (viewMode == LibraryViewMode.CAROUSEL) {
                            stringResource(R.string.view_grid)
                        } else {
                            stringResource(R.string.view_carousel)
                        },
                        tint = WarmIvory
                    )
                }

                IconButton(
                    onClick = onRefresh,
                    enabled = !isScanning,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("refresh_library_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.refresh_library),
                        tint = if (isScanning) SlateMuted else WarmIvory
                    )
                }
            }

            FilledTonalIconButton(
                onClick = onPickFolder,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = ObsidianSurfaceElevated,
                    contentColor = AmberGold
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("pick_folder_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = if (hasLocations) {
                        stringResource(R.string.add_folder)
                    } else {
                        stringResource(R.string.choose_folder)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LocationChipsRow(
    locations: List<LocationItem>,
    selectedLocationUri: String?,
    onSelectLocation: (String) -> Unit,
    onAddLocation: () -> Unit,
    onRequestRename: (LocationItem) -> Unit,
    onRequestRemove: (LocationItem) -> Unit
) {
    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current
    var menuLocationUri by remember { mutableStateOf<String?>(null) }

    val selectedIndex = locations.indexOfFirst { it.uriString == selectedLocationUri }
    LaunchedEffect(selectedIndex, locations.size) {
        if (selectedIndex >= 0) {
            listState.animateScrollToItem(selectedIndex)
        }
    }

    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("location_chips_row")
    ) {
        items(locations, key = { it.uriString }) { location ->
            val isSelected = location.uriString == selectedLocationUri
            Box {
                Surface(
                    color = if (isSelected) AmberGold.copy(alpha = 0.16f) else ObsidianSurfaceElevated,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(
                        width = if (isSelected) 1.2.dp else 1.dp,
                        color = when {
                            !location.isAvailable && isSelected -> CoralError.copy(alpha = 0.85f)
                            isSelected -> AmberGold.copy(alpha = 0.85f)
                            else -> SlateBorder.copy(alpha = 0.7f)
                        }
                    ),
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .combinedClickable(
                            onClick = { onSelectLocation(location.uriString) },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuLocationUri = location.uriString
                            }
                        )
                        .testTag("location_chip_${location.displayName}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        if (!location.isAvailable) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = CoralError,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = location.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) AmberGold else WarmIvory,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            color = if (isSelected) {
                                AmberGold.copy(alpha = 0.22f)
                            } else {
                                ObsidianSurfaceHighlight
                            },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = location.fileCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) AmberGold else SlateMuted,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                DropdownMenu(
                    expanded = menuLocationUri == location.uriString,
                    onDismissRequest = { menuLocationUri = null },
                    containerColor = ObsidianSurfaceElevated
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.rename_location),
                                color = WarmIvory
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                tint = AmberGold
                            )
                        },
                        onClick = {
                            menuLocationUri = null
                            onRequestRename(location)
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.remove_location),
                                color = CoralError
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                tint = CoralError
                            )
                        },
                        onClick = {
                            menuLocationUri = null
                            onRequestRemove(location)
                        }
                    )
                }
            }
        }

        item(key = "add_location_chip") {
            Surface(
                color = ObsidianSurfaceElevated,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, SlateBorder.copy(alpha = 0.7f)),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onAddLocation)
                    .testTag("add_location_chip")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.add_folder),
                        tint = AmberGold,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RenameLocationDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var text by remember(initialName) { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        titleContentColor = WarmIvory,
        title = {
            Text(
                text = stringResource(R.string.rename_location_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.location_name_hint)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = AmberGold,
                    unfocusedBorderColor = SlateBorder,
                    focusedLabelColor = AmberGold,
                    unfocusedLabelColor = SlateMuted,
                    focusedTextColor = WarmIvory,
                    unfocusedTextColor = WarmIvory,
                    cursorColor = AmberGold
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_location_input")
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.trim().isNotEmpty()
            ) {
                Text(
                    text = stringResource(R.string.save),
                    color = if (text.trim().isNotEmpty()) AmberGold else SlateMuted
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.cancel),
                    color = SlateMuted
                )
            }
        }
    )
}

@Composable
private fun RemoveLocationDialog(
    locationName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurfaceElevated,
        titleContentColor = WarmIvory,
        textContentColor = SlateMuted,
        title = {
            Text(
                text = stringResource(R.string.remove_location_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Text(
                text = stringResource(R.string.remove_location_message, locationName),
                style = MaterialTheme.typography.bodyLarge
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.remove_location),
                    color = CoralError
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.cancel),
                    color = WarmIvory
                )
            }
        }
    )
}

@Composable
private fun UnavailableFolderBanner(
    locationName: String,
    onRetry: () -> Unit,
    onReselect: () -> Unit
) {
    Surface(
        color = ObsidianSurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CoralError.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .testTag("unavailable_folder_banner")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = CoralError,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.folder_unavailable, locationName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = WarmIvory,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onRetry) {
                    Text(text = stringResource(R.string.retry), color = SlateMuted)
                }
                TextButton(onClick = onReselect) {
                    Text(text = stringResource(R.string.reselect_folder), color = AmberGold)
                }
            }
        }
    }
}

@Composable
private fun UnavailableFolderFullState(
    locationName: String,
    onRetry: () -> Unit,
    onReselect: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp)
            .testTag("unavailable_folder_state"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 400.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(ObsidianSurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOff,
                    contentDescription = null,
                    tint = CoralError,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.folder_unavailable, locationName),
                style = MaterialTheme.typography.bodyLarge,
                color = WarmIvory,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onReselect,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberGold,
                        contentColor = Color(0xFF1A1205)
                    ),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(text = stringResource(R.string.reselect_folder))
                }
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.retry),
                        color = WarmIvory
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyNoFolderState(onPickFolder: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.comic_naranja),
                contentDescription = stringResource(R.string.empty_title),
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(220.dp)
            )
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = stringResource(R.string.empty_title),
                style = MaterialTheme.typography.headlineMedium,
                color = WarmIvory,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.empty_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = SlateMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(28.dp))
            Button(
                onClick = onPickFolder,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AmberGold,
                    contentColor = Color(0xFF1A1205)
                ),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("empty_choose_folder_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.CreateNewFolder,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.choose_folder),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun EmptyFolderNoComicsState(
    onPickFolder: () -> Unit,
    onRefresh: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 400.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(ObsidianSurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.FolderOpen,
                    contentDescription = null,
                    tint = AmberGold,
                    modifier = Modifier.size(34.dp)
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.no_files_title),
                style = MaterialTheme.typography.titleLarge,
                color = WarmIvory,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.no_files_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = SlateMuted,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onPickFolder,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AmberGold,
                        contentColor = Color(0xFF1A1205)
                    ),
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(text = stringResource(R.string.add_folder))
                }
                TextButton(
                    onClick = onRefresh,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.refresh_library),
                        color = WarmIvory
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanningPlaceholderState() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.scanning_folder),
            style = MaterialTheme.typography.bodyLarge,
            color = SlateMuted
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StackedCarouselsView(
    locations: List<LocationItem>,
    comicsByFolder: Map<String, List<ComicEntity>>,
    isScanning: Boolean,
    scrollToLocationUri: String?,
    onScrollToLocationConsumed: () -> Unit,
    coverStates: Map<String, CoverStatus>,
    coverCacheKeyProvider: (ComicEntity) -> String,
    bitmapProvider: (ComicEntity) -> Bitmap?,
    onEnsureCoverLoaded: (ComicEntity, Int, Int) -> Unit,
    onUpdateCoverPriorities: (List<ComicEntity>, List<ComicEntity>, Int, Int) -> Unit,
    onToggleLocationCollapsed: (String, Boolean) -> Unit,
    onRequestRename: (LocationItem) -> Unit,
    onRequestRemove: (LocationItem) -> Unit,
    onRetryLocation: (String) -> Unit,
    onPickFolder: () -> Unit,
    onCarouselPageChanged: (String, Int) -> Unit,
    onOpenComic: (ComicEntity, Rect?) -> Unit,
    onRegisterBounds: (String, Rect) -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(scrollToLocationUri, locations) {
        if (scrollToLocationUri != null) {
            val targetIdx = locations.indexOfFirst { it.uriString == scrollToLocationUri }
            if (targetIdx >= 0) {
                listState.animateScrollToItem(targetIdx)
                onScrollToLocationConsumed()
            }
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .testTag("stacked_carousels_view")
    ) {
        val viewportWidth = maxWidth
        val viewportHeight = maxHeight

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(locations, key = { it.uriString }) { location ->
                val folderComics = comicsByFolder[location.uriString].orEmpty()
                FolderCarouselSection(
                    location = location,
                    comics = folderComics,
                    isScanning = isScanning,
                    viewportWidth = viewportWidth,
                    viewportHeight = viewportHeight,
                    coverStates = coverStates,
                    coverCacheKeyProvider = coverCacheKeyProvider,
                    bitmapProvider = bitmapProvider,
                    onEnsureCoverLoaded = onEnsureCoverLoaded,
                    onUpdateCoverPriorities = onUpdateCoverPriorities,
                    onToggleCollapsed = {
                        onToggleLocationCollapsed(location.uriString, !location.isCollapsed)
                    },
                    onRequestRename = { onRequestRename(location) },
                    onRequestRemove = { onRequestRemove(location) },
                    onRetryLocation = { onRetryLocation(location.uriString) },
                    onReselectFolder = onPickFolder,
                    onCarouselPageChanged = { page ->
                        onCarouselPageChanged(location.uriString, page)
                    },
                    onOpenComic = onOpenComic,
                    onRegisterBounds = onRegisterBounds
                )
            }

            item(key = "add_folder_footer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = ObsidianSurfaceElevated,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, SlateBorder.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable(onClick = onPickFolder)
                            .testTag("carousel_add_folder_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.add_folder),
                                tint = AmberGold,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.add_folder),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = WarmIvory
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderCarouselSection(
    location: LocationItem,
    comics: List<ComicEntity>,
    isScanning: Boolean,
    viewportWidth: Dp,
    viewportHeight: Dp,
    coverStates: Map<String, CoverStatus>,
    coverCacheKeyProvider: (ComicEntity) -> String,
    bitmapProvider: (ComicEntity) -> Bitmap?,
    onEnsureCoverLoaded: (ComicEntity, Int, Int) -> Unit,
    onUpdateCoverPriorities: (List<ComicEntity>, List<ComicEntity>, Int, Int) -> Unit,
    onToggleCollapsed: () -> Unit,
    onRequestRename: () -> Unit,
    onRequestRemove: () -> Unit,
    onRetryLocation: () -> Unit,
    onReselectFolder: () -> Unit,
    onCarouselPageChanged: (Int) -> Unit,
    onOpenComic: (ComicEntity, Rect?) -> Unit,
    onRegisterBounds: (String, Rect) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var showMenu by remember { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (location.isCollapsed) -90f else 0f,
        label = "folder_chevron"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("folder_section_${location.displayName}")
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .combinedClickable(
                        onClick = onToggleCollapsed,
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            showMenu = true
                        }
                    )
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .testTag("folder_header_${location.displayName}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (location.isCollapsed) {
                        stringResource(R.string.expand_folder)
                    } else {
                        stringResource(R.string.collapse_folder)
                    },
                    tint = AmberGold,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation)
                )

                if (!location.isAvailable) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = CoralError,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Text(
                    text = location.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = WarmIvory,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                Surface(
                    color = ObsidianSurfaceHighlight,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = location.fileCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = SlateMuted,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                containerColor = ObsidianSurfaceElevated
            ) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.rename_location),
                            color = WarmIvory
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = null,
                            tint = AmberGold
                        )
                    },
                    onClick = {
                        showMenu = false
                        onRequestRename()
                    }
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.remove_location),
                            color = CoralError
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = CoralError
                        )
                    },
                    onClick = {
                        showMenu = false
                        onRequestRemove()
                    }
                )
            }
        }

        AnimatedVisibility(visible = !location.isCollapsed) {
            Column(modifier = Modifier.fillMaxWidth()) {
                when {
                    !location.isAvailable && comics.isEmpty() -> {
                        UnavailableFolderBanner(
                            locationName = location.displayName,
                            onRetry = onRetryLocation,
                            onReselect = onReselectFolder
                        )
                    }

                    comics.isEmpty() && isScanning -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.scanning_folder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateMuted
                            )
                        }
                    }

                    comics.isEmpty() -> {
                        Surface(
                            color = ObsidianSurfaceElevated.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, SlateBorder.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.empty_carousel_folder),
                                style = MaterialTheme.typography.bodyMedium,
                                color = SlateMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp)
                            )
                        }
                    }

                    else -> {
                        if (!location.isAvailable) {
                            UnavailableFolderBanner(
                                locationName = location.displayName,
                                onRetry = onRetryLocation,
                                onReselect = onReselectFolder
                            )
                        }
                        key(location.uriString) {
                            ComicFlowCarousel(
                                comics = comics,
                                viewportWidth = viewportWidth,
                                viewportHeight = viewportHeight,
                                coverStates = coverStates,
                                coverCacheKeyProvider = coverCacheKeyProvider,
                                bitmapProvider = bitmapProvider,
                                onEnsureCoverLoaded = onEnsureCoverLoaded,
                                onUpdateCoverPriorities = onUpdateCoverPriorities,
                                initialPage = location.lastCarouselIndex,
                                onPageChanged = onCarouselPageChanged,
                                onOpenComic = onOpenComic,
                                onRegisterBounds = onRegisterBounds
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComicFlowCarousel(
    comics: List<ComicEntity>,
    viewportWidth: Dp,
    viewportHeight: Dp,
    coverStates: Map<String, CoverStatus>,
    coverCacheKeyProvider: (ComicEntity) -> String,
    bitmapProvider: (ComicEntity) -> Bitmap?,
    onEnsureCoverLoaded: (ComicEntity, Int, Int) -> Unit,
    onUpdateCoverPriorities: (List<ComicEntity>, List<ComicEntity>, Int, Int) -> Unit,
    initialPage: Int,
    onPageChanged: (Int) -> Unit,
    onOpenComic: (ComicEntity, Rect?) -> Unit,
    onRegisterBounds: (String, Rect) -> Unit
) {
    val safeInitialPage = initialPage.coerceIn(0, (comics.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = safeInitialPage,
        pageCount = { comics.size }
    )
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val coverBoundsMap = remember { mutableStateMapOf<String, Rect>() }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                onPageChanged(settled)
            }
    }

    // Scaled so ~2 folders fit on screen with ~14% larger covers after removing bottom progress text
    val sectionBudget = (viewportHeight * 0.48f).coerceIn(268.dp, 396.dp)
    val maxCoverHeight = (sectionBudget - 84.dp).coerceIn(168.dp, 260.dp)
    val idealWidth = (viewportWidth * 0.40f).coerceIn(126.dp, 190.dp)
    val cardWidth = minOf(idealWidth, maxCoverHeight / 1.42f)
    val cardHeight = cardWidth * 1.42f
    val horizontalPadding = ((viewportWidth - cardWidth) / 2f).coerceAtLeast(0.dp)
    val cardWidthPx = with(density) { cardWidth.toPx() }
    val cardHeightPx = with(density) { cardHeight.toPx() }

    LaunchedEffect(pagerState, comics, cardWidthPx, cardHeightPx) {
        if (comics.isEmpty()) return@LaunchedEffect
        snapshotFlow { pagerState.currentPage }
            .distinctUntilChanged()
            .collect { center ->
                val visibleIndices = ((center - 1).coerceAtLeast(0)..(center + 1).coerceAtMost(comics.lastIndex)).toList()
                val neighborIndices = ((center - 4).coerceAtLeast(0)..(center + 4).coerceAtMost(comics.lastIndex))
                    .filter { it !in visibleIndices }
                onUpdateCoverPriorities(
                    visibleIndices.map { comics[it] },
                    neighborIndices.map { comics[it] },
                    cardWidthPx.roundToInt(),
                    cardHeightPx.roundToInt()
                )
            }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("comic_carousel"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalPager(
            state = pagerState,
            pageSize = PageSize.Fixed(cardWidth),
            contentPadding = PaddingValues(horizontal = horizontalPadding),
            beyondViewportPageCount = 3,
            modifier = Modifier
                .fillMaxWidth()
                .height(cardHeight + 4.dp)
        ) { page ->
            val comic = comics[page]
            val coverStatus = coverStates[coverCacheKeyProvider(comic)]
            val pageOffset = (pagerState.currentPage - page) + pagerState.currentPageOffsetFraction
            val absOffset = abs(pageOffset)
            val isCentered = absOffset < 0.25f

            // YACReader Comic Flow 3D perspective parameters
            val scale = lerp(1f, 0.77f, absOffset.coerceIn(0f, 1f))
            val rotY = (pageOffset * 38f).coerceIn(-46f, 46f)
            val shiftX = pageOffset * (-cardWidthPx * 0.14f)
            val itemAlpha = lerp(1f, 0.54f, absOffset.coerceIn(0f, 1.5f))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .zIndex(10f - absOffset)
                    .graphicsLayer {
                        cameraDistance = 14f * density.density
                        scaleX = scale
                        scaleY = scale
                        rotationY = rotY
                        translationX = shiftX
                        alpha = itemAlpha
                    }
            ) {
                CoverArtwork(
                    comic = comic,
                    coverStatus = coverStatus,
                    bitmapProvider = bitmapProvider,
                    onEnsureLoaded = { w, h -> onEnsureCoverLoaded(comic, w, h) },
                    cornerRadius = 13.dp,
                    modifier = Modifier
                        .size(width = cardWidth, height = cardHeight)
                        .shadow(
                            elevation = if (isCentered) 18.dp else 6.dp,
                            shape = RoundedCornerShape(13.dp),
                            ambientColor = Color.Black,
                            spotColor = Color.Black
                        )
                        .onGloballyPositioned { coords ->
                            val rect = coords.boundsInRoot()
                            coverBoundsMap[comic.uriString] = rect
                            onRegisterBounds(comic.uriString, rect)
                        }
                        .clickable {
                            if (pagerState.currentPage == page) {
                                onOpenComic(comic, coverBoundsMap[comic.uriString])
                            } else {
                                scope.launch {
                                    pagerState.animateScrollToPage(page)
                                }
                            }
                        }
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        val focusedIndex = pagerState.currentPage.coerceIn(0, comics.lastIndex)
        val focusedComic = comics[focusedIndex]

        AnimatedContent(
            targetState = focusedComic,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "carousel_metadata"
        ) { current ->
            Text(
                text = current.title,
                style = MaterialTheme.typography.titleMedium,
                color = WarmIvory,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .padding(horizontal = 24.dp)
                    .clickable {
                        onOpenComic(current, coverBoundsMap[current.uriString])
                    }
            )
        }
    }
}

@Composable
private fun ComicGridView(
    comics: List<ComicEntity>,
    coverStates: Map<String, CoverStatus>,
    coverCacheKeyProvider: (ComicEntity) -> String,
    bitmapProvider: (ComicEntity) -> Bitmap?,
    onEnsureCoverLoaded: (ComicEntity, Int, Int) -> Unit,
    onUpdateCoverPriorities: (List<ComicEntity>, List<ComicEntity>, Int, Int) -> Unit,
    onOpenComic: (ComicEntity, Rect?) -> Unit,
    onRegisterBounds: (String, Rect) -> Unit
) {
    val coverBoundsMap = remember { mutableStateMapOf<String, Rect>() }
    val gridState = rememberLazyGridState()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val approxCols = ((maxWidth - 40.dp) / 164.dp).toInt().coerceAtLeast(2)
        val approxCardWidthPx = with(density) {
            ((maxWidth - 40.dp - (16.dp * (approxCols - 1))) / approxCols).toPx()
        }.roundToInt().coerceAtLeast(240)
        val approxCardHeightPx = (approxCardWidthPx * 1.42f).roundToInt()

        LaunchedEffect(gridState, comics, approxCardWidthPx, approxCardHeightPx) {
            if (comics.isEmpty()) return@LaunchedEffect
            snapshotFlow { gridState.layoutInfo.visibleItemsInfo.map { it.index } }
                .distinctUntilChanged()
                .collect { visibleIndices ->
                    if (visibleIndices.isNotEmpty()) {
                        val minIdx = visibleIndices.min()
                        val maxIdx = visibleIndices.max()
                        val visibleComics = visibleIndices.mapNotNull { comics.getOrNull(it) }
                        val neighborIndices = ((minIdx - 6).coerceAtLeast(0)..(maxIdx + 6).coerceAtMost(comics.lastIndex))
                            .filter { it !in visibleIndices }
                        val neighborComics = neighborIndices.map { comics[it] }
                        onUpdateCoverPriorities(
                            visibleComics,
                            neighborComics,
                            approxCardWidthPx,
                            approxCardHeightPx
                        )
                    }
                }
        }

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 148.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
            modifier = Modifier
                .fillMaxSize()
                .testTag("comic_grid")
        ) {
            items(comics, key = { it.uriString }) { comic ->
                val coverStatus = coverStates[coverCacheKeyProvider(comic)]
                val interactionSource = remember { MutableInteractionSource() }
                val isPressed by interactionSource.collectIsPressedAsState()

                val scale by animateFloatAsState(
                    targetValue = if (isPressed) 0.95f else 1f,
                    animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
                    label = "grid_press_scale"
                )
                val elevation by animateDpAsState(
                    targetValue = if (isPressed) 18.dp else 6.dp,
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 500f),
                    label = "grid_press_elevation"
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            onOpenComic(comic, coverBoundsMap[comic.uriString])
                        }
                        .testTag("comic_grid_item")
                ) {
                    CoverArtwork(
                        comic = comic,
                        coverStatus = coverStatus,
                        bitmapProvider = bitmapProvider,
                        onEnsureLoaded = { w, h -> onEnsureCoverLoaded(comic, w, h) },
                        cornerRadius = 12.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f / 1.42f)
                            .shadow(
                                elevation = elevation,
                                shape = RoundedCornerShape(12.dp),
                                ambientColor = Color.Black,
                                spotColor = Color.Black
                            )
                            .onGloballyPositioned { coords ->
                                val rect = coords.boundsInRoot()
                                coverBoundsMap[comic.uriString] = rect
                                onRegisterBounds(comic.uriString, rect)
                            }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = comic.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = WarmIvory,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (comic.relativeFolder.isNotEmpty() || comic.totalPages > 0) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = buildMetadataSubtitle(comic),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (comic.lastPage > 0) AmberGold else SlateMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

private fun buildMetadataSubtitle(comic: ComicEntity): String {
    val parts = mutableListOf<String>()
    if (comic.relativeFolder.isNotEmpty()) {
        parts.add(comic.relativeFolder)
    }
    if (comic.totalPages > 0) {
        if (comic.lastPage > 0) {
            val percent = (comic.progressFraction * 100f).roundToInt()
            parts.add("Pág. ${comic.lastPage + 1}/${comic.totalPages} ($percent%)")
        } else {
            parts.add("${comic.totalPages} págs.")
        }
    } else {
        parts.add(comic.format)
    }
    return parts.joinToString(" • ")
}
