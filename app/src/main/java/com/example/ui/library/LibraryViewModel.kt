package com.example.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.engine.DocumentErrorReason
import com.example.data.engine.DocumentOpenException
import com.example.data.local.ComicEntity
import com.example.data.local.LibraryViewMode
import com.example.data.local.PreferencesRepository
import com.example.data.repository.CoverStatus
import com.example.data.repository.LibraryRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LocationItem(
    val uriString: String,
    val displayName: String,
    val fileCount: Int,
    val lastCarouselIndex: Int,
    val isCollapsed: Boolean = false,
    val isAvailable: Boolean = true
)

data class LibraryUiState(
    val locations: List<LocationItem> = emptyList(),
    val selectedLocationUri: String? = null,
    val comics: List<ComicEntity> = emptyList(),
    val comicsByFolder: Map<String, List<ComicEntity>> = emptyMap(),
    val viewMode: LibraryViewMode = LibraryViewMode.CAROUSEL,
    val isScanning: Boolean = false,
    val unavailableLocation: LocationItem? = null,
    val scrollToLocationUri: String? = null,
    val errorMessage: String? = null
) {
    val selectedLocation: LocationItem?
        get() = locations.firstOrNull { it.uriString == selectedLocationUri }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModel(
    private val repository: LibraryRepository,
    private val preferences: PreferencesRepository
) : ViewModel() {

    private val isScanning = MutableStateFlow(false)
    private val unavailableUris = MutableStateFlow<Set<String>>(emptySet())
    private val scrollToLocationUri = MutableStateFlow<String?>(null)
    private val errorMessage = MutableStateFlow<String?>(null)
    private val migrationCompleted = MutableStateFlow(false)

    val coverStates: StateFlow<Map<String, CoverStatus>> = repository.coverRepository.coverStates

    private val comicsByFolderFlow = repository.observeAllComicsByFolder()

    private val locationsFlow = combine(
        repository.observeLocations(),
        repository.observeFolderFileCounts(),
        unavailableUris
    ) { entities, counts, unavailable ->
        entities.map { loc ->
            LocationItem(
                uriString = loc.uriString,
                displayName = loc.displayName,
                fileCount = counts[loc.uriString] ?: 0,
                lastCarouselIndex = loc.lastCarouselIndex,
                isCollapsed = loc.isCollapsed,
                isAvailable = loc.uriString !in unavailable
            )
        }
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        locationsFlow,
        preferences.selectedFolderUri,
        comicsByFolderFlow,
        preferences.viewMode,
        isScanning,
        scrollToLocationUri,
        errorMessage
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val locations = values[0] as List<LocationItem>
        val selectedUri = values[1] as String?
        @Suppress("UNCHECKED_CAST")
        val comicsByFolder = values[2] as Map<String, List<ComicEntity>>
        val mode = values[3] as LibraryViewMode
        val scanning = values[4] as Boolean
        val scrollTarget = values[5] as String?
        val err = values[6] as String?

        val effectiveSelected = when {
            selectedUri != null && locations.any { it.uriString == selectedUri } -> selectedUri
            locations.isNotEmpty() -> locations.first().uriString
            else -> null
        }

        val selectedComics = effectiveSelected?.let { comicsByFolder[it] }.orEmpty()
        val selectedItem = locations.firstOrNull { it.uriString == effectiveSelected }
        val unavailableItem = selectedItem?.takeIf { !it.isAvailable }

        LibraryUiState(
            locations = locations,
            selectedLocationUri = effectiveSelected,
            comics = selectedComics,
            comicsByFolder = comicsByFolder,
            viewMode = mode,
            isScanning = scanning,
            unavailableLocation = unavailableItem,
            scrollToLocationUri = scrollTarget,
            errorMessage = err
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibraryUiState()
    )

    init {
        viewModelScope.launch {
            val legacyUri = preferences.selectedFolderUri.first()
            repository.ensureInitialLocationsMigrated(legacyUri)
            val allLocations = repository.observeLocations().first()
            if (legacyUri == null && allLocations.isNotEmpty()) {
                preferences.setSelectedFolderUri(allLocations.first().uriString)
            }
            migrationCompleted.value = true

            val initialMode = preferences.viewMode.first()
            var skipInitialSelectedScan = false
            if (initialMode == LibraryViewMode.CAROUSEL && allLocations.isNotEmpty()) {
                skipInitialSelectedScan = true
                scanLocationsInternal(
                    uris = allLocations.map { it.uriString },
                    forceRetryCovers = false,
                    enqueueBackgroundCovers = false
                )
            }

            preferences.selectedFolderUri
                .distinctUntilChanged()
                .collect { folderUri ->
                    if (skipInitialSelectedScan) {
                        skipInitialSelectedScan = false
                        return@collect
                    }
                    if (folderUri != null) {
                        val isGrid = uiState.value.viewMode == LibraryViewMode.GRID
                        scanFolderInternal(
                            uri = Uri.parse(folderUri),
                            forceRetryCovers = false,
                            enqueueBackgroundCovers = isGrid
                        )
                    }
                }
        }
    }

    fun onFolderSelected(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            val wasSameSelected = uiState.value.selectedLocationUri == uri.toString()
            val result = repository.addOrSelectLocation(uri)
            unavailableUris.update { it - result.uriString }
            errorMessage.value = null
            val isCarousel = uiState.value.viewMode == LibraryViewMode.CAROUSEL
            if (isCarousel) {
                scrollToLocationUri.value = result.uriString
            }
            preferences.setSelectedFolderUri(result.uriString)
            if (wasSameSelected) {
                scanFolderInternal(
                    uri = uri,
                    forceRetryCovers = false,
                    enqueueBackgroundCovers = !isCarousel
                )
            }
        }
    }

    fun consumeScrollToLocation() {
        scrollToLocationUri.value = null
    }

    fun selectLocation(uriString: String) {
        if (uriString == uiState.value.selectedLocationUri) return
        viewModelScope.launch {
            errorMessage.value = null
            preferences.setSelectedFolderUri(uriString)
        }
    }

    fun toggleLocationCollapsed(uriString: String, collapsed: Boolean) {
        viewModelScope.launch {
            repository.updateLocationCollapsed(uriString, collapsed)
        }
    }

    fun renameLocation(uriString: String, newName: String) {
        viewModelScope.launch {
            repository.renameLocation(uriString, newName)
        }
    }

    fun removeLocation(uriString: String) {
        viewModelScope.launch {
            val wasSelected = uiState.value.selectedLocationUri == uriString
            val nextSelected = repository.removeLocationFromApp(uriString)
            unavailableUris.update { it - uriString }
            if (wasSelected) {
                preferences.setSelectedFolderUri(nextSelected)
            }
        }
    }

    fun onCarouselPageChanged(uriString: String, index: Int) {
        viewModelScope.launch {
            repository.updateCarouselIndex(uriString, index)
        }
    }

    fun ensureCoverLoaded(comic: ComicEntity, targetWidthPx: Int, targetHeightPx: Int) {
        repository.coverRepository.ensureCoverLoaded(comic, targetWidthPx, targetHeightPx)
    }

    fun updateCoverPriorities(
        visibleComics: List<ComicEntity>,
        neighborComics: List<ComicEntity>,
        targetWidthPx: Int,
        targetHeightPx: Int
    ) {
        repository.coverRepository.prioritize(
            visibleComics = visibleComics,
            neighborComics = neighborComics,
            targetWidthPx = targetWidthPx,
            targetHeightPx = targetHeightPx
        )
    }

    fun refreshLibrary() {
        val state = uiState.value
        if (state.viewMode == LibraryViewMode.CAROUSEL) {
            val uris = state.locations.map { it.uriString }
            if (uris.isEmpty()) return
            viewModelScope.launch {
                scanLocationsInternal(
                    uris = uris,
                    forceRetryCovers = true,
                    enqueueBackgroundCovers = false
                )
            }
        } else {
            val currentFolder = state.selectedLocationUri ?: return
            viewModelScope.launch {
                scanFolderInternal(
                    uri = Uri.parse(currentFolder),
                    forceRetryCovers = true,
                    enqueueBackgroundCovers = true
                )
            }
        }
    }

    fun retryLocation(uriString: String) {
        viewModelScope.launch {
            val isGrid = uiState.value.viewMode == LibraryViewMode.GRID
            scanFolderInternal(
                uri = Uri.parse(uriString),
                forceRetryCovers = true,
                enqueueBackgroundCovers = isGrid
            )
        }
    }

    fun toggleViewMode() {
        viewModelScope.launch {
            val next = if (uiState.value.viewMode == LibraryViewMode.CAROUSEL) {
                LibraryViewMode.GRID
            } else {
                LibraryViewMode.CAROUSEL
            }
            preferences.setViewMode(next)
            if (next == LibraryViewMode.CAROUSEL) {
                val uris = uiState.value.locations.map { it.uriString }
                if (uris.isNotEmpty()) {
                    scanLocationsInternal(
                        uris = uris,
                        forceRetryCovers = false,
                        enqueueBackgroundCovers = false
                    )
                }
            } else {
                val current = uiState.value.selectedLocationUri
                if (current != null) {
                    scanFolderInternal(
                        uri = Uri.parse(current),
                        forceRetryCovers = false,
                        enqueueBackgroundCovers = true
                    )
                }
            }
        }
    }

    fun dismissError() {
        errorMessage.value = null
    }

    private suspend fun scanLocationsInternal(
        uris: List<String>,
        forceRetryCovers: Boolean,
        enqueueBackgroundCovers: Boolean
    ) {
        isScanning.value = true
        errorMessage.value = null
        for (uriStr in uris) {
            val result = repository.scanFolder(
                treeUri = Uri.parse(uriStr),
                forceRetryCovers = forceRetryCovers,
                enqueueBackgroundCovers = enqueueBackgroundCovers
            )
            result.onSuccess {
                unavailableUris.update { it - uriStr }
            }.onFailure { throwable ->
                if (throwable is DocumentOpenException && throwable.reason == DocumentErrorReason.ACCESS_DENIED) {
                    unavailableUris.update { it + uriStr }
                }
            }
        }
        isScanning.value = false
    }

    private suspend fun scanFolderInternal(
        uri: Uri,
        forceRetryCovers: Boolean = false,
        enqueueBackgroundCovers: Boolean = true
    ) {
        val uriStr = uri.toString()
        isScanning.value = true
        errorMessage.value = null
        val result = repository.scanFolder(
            treeUri = uri,
            forceRetryCovers = forceRetryCovers,
            enqueueBackgroundCovers = enqueueBackgroundCovers
        )
        result.onSuccess {
            unavailableUris.update { it - uriStr }
        }.onFailure { throwable ->
            if (throwable is DocumentOpenException && throwable.reason == DocumentErrorReason.ACCESS_DENIED) {
                unavailableUris.update { it + uriStr }
            } else {
                errorMessage.value = throwable.localizedMessage ?: "No se pudo leer la carpeta seleccionada."
            }
        }
        isScanning.value = false
    }

    class Factory(
        private val repository: LibraryRepository,
        private val preferences: PreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(repository, preferences) as T
        }
    }
}
