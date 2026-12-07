package com.example.ui.reader

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.engine.ComicPageSession
import com.example.data.engine.DocumentErrorReason
import com.example.data.engine.DocumentOpenException
import com.example.data.local.ComicEntity
import com.example.data.local.PreferencesRepository
import com.example.data.repository.LibraryRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface ReaderSessionState {
    data object Idle : ReaderSessionState
    data class Loading(val comic: ComicEntity) : ReaderSessionState
    data class Ready(
        val comic: ComicEntity,
        val totalPages: Int,
        val initialPage: Int,
        val currentPage: Int,
        val loadedPages: Map<Int, Bitmap> = emptyMap(),
        val highResPages: Set<Int> = emptySet()
    ) : ReaderSessionState
    data class Error(val comic: ComicEntity, val reason: DocumentErrorReason) : ReaderSessionState
}

class ReaderViewModel(
    private val repository: LibraryRepository,
    private val preferences: PreferencesRepository
) : ViewModel() {

    private val _sessionState = MutableStateFlow<ReaderSessionState>(ReaderSessionState.Idle)
    val sessionState: StateFlow<ReaderSessionState> = _sessionState.asStateFlow()

    val isMangaMode: StateFlow<Boolean> = preferences.mangaMode.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = false
    )

    private var activeSession: ComicPageSession? = null
    private var activeExternalId: String? = null
    private var openJob: Job? = null
    private var pageLoadJob: Job? = null
    private var zoomUpgradeJob: Job? = null
    private var viewportWidthPx: Int = 1080

    fun openComic(comic: ComicEntity, screenWidthPx: Int) {
        viewportWidthPx = screenWidthPx.coerceAtLeast(720)
        openJob?.cancel()
        pageLoadJob?.cancel()
        zoomUpgradeJob?.cancel()
        activeSession?.close()
        activeSession = null
        activeExternalId = null

        _sessionState.value = ReaderSessionState.Loading(comic)
        openJob = viewModelScope.launch {
            try {
                val session = repository.openSession(comic)
                activeSession = session
                val total = session.pageCount
                val startPage = comic.lastPage.coerceIn(0, (total - 1).coerceAtLeast(0))

                _sessionState.value = ReaderSessionState.Ready(
                    comic = comic,
                    totalPages = total,
                    initialPage = startPage,
                    currentPage = startPage
                )
                loadPageWindow(startPage, total)
            } catch (e: DocumentOpenException) {
                _sessionState.value = ReaderSessionState.Error(comic, e.reason)
            } catch (_: Exception) {
                _sessionState.value = ReaderSessionState.Error(comic, DocumentErrorReason.CORRUPT)
            }
        }
    }

    fun openExternalUri(uri: android.net.Uri, screenWidthPx: Int) {
        viewportWidthPx = screenWidthPx.coerceAtLeast(720)
        openJob?.cancel()
        pageLoadJob?.cancel()
        zoomUpgradeJob?.cancel()
        activeSession?.close()
        activeSession = null
        activeExternalId = null

        val fallbackTitle = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "Documento"
        val placeholderComic = ComicEntity(
            uriString = uri.toString(),
            title = fallbackTitle,
            fileName = fallbackTitle,
            relativeFolder = "",
            format = "",
            fileSize = 0L,
            lastModified = 0L,
            folderUri = ""
        )

        _sessionState.value = ReaderSessionState.Loading(placeholderComic)
        openJob = viewModelScope.launch {
            try {
                val result = repository.openExternalDocument(uri)
                activeSession = result.session
                activeExternalId = result.stableId
                val startPage = result.comic.lastPage

                _sessionState.value = ReaderSessionState.Ready(
                    comic = result.comic,
                    totalPages = result.comic.totalPages,
                    initialPage = startPage,
                    currentPage = startPage
                )
                loadPageWindow(startPage, result.comic.totalPages)
            } catch (e: DocumentOpenException) {
                _sessionState.value = ReaderSessionState.Error(placeholderComic, e.reason)
            } catch (_: Exception) {
                _sessionState.value = ReaderSessionState.Error(placeholderComic, DocumentErrorReason.CORRUPT)
            }
        }
    }

    fun onPageSelected(pageIndex: Int) {
        val current = _sessionState.value as? ReaderSessionState.Ready ?: return
        val clamped = pageIndex.coerceIn(0, (current.totalPages - 1).coerceAtLeast(0))
        if (clamped == current.currentPage && current.loadedPages.containsKey(clamped)) return

        _sessionState.update { state ->
            if (state is ReaderSessionState.Ready) state.copy(currentPage = clamped) else state
        }

        val extId = activeExternalId
        viewModelScope.launch {
            if (extId != null) {
                repository.updateExternalReadingProgress(
                    stableId = extId,
                    lastPage = clamped,
                    totalPages = current.totalPages
                )
            } else {
                repository.updateReadingProgress(
                    uriString = current.comic.uriString,
                    lastPage = clamped,
                    totalPages = current.totalPages
                )
            }
        }
        loadPageWindow(clamped, current.totalPages)
    }

    fun requestZoomQuality(pageIndex: Int, zoomScale: Float) {
        if (zoomScale <= 1.35f) return
        val current = _sessionState.value as? ReaderSessionState.Ready ?: return
        if (pageIndex in current.highResPages) return

        zoomUpgradeJob?.cancel()
        zoomUpgradeJob = viewModelScope.launch {
            val session = activeSession ?: return@launch
            val hiRes = session.renderPage(
                index = pageIndex,
                targetWidthPx = viewportWidthPx,
                zoomScale = zoomScale.coerceIn(1.5f, 2.75f)
            ) ?: return@launch

            _sessionState.update { state ->
                if (state is ReaderSessionState.Ready &&
                    pageIndex in (state.currentPage - 1)..(state.currentPage + 1)
                ) {
                    state.copy(
                        loadedPages = state.loadedPages + (pageIndex to hiRes),
                        highResPages = state.highResPages + pageIndex
                    )
                } else {
                    state
                }
            }
        }
    }

    fun toggleMangaMode() {
        viewModelScope.launch {
            preferences.setMangaMode(!isMangaMode.value)
        }
    }

    private fun loadPageWindow(centerPage: Int, totalPages: Int) {
        pageLoadJob?.cancel()
        pageLoadJob = viewModelScope.launch {
            val session = activeSession ?: return@launch
            val window = listOf(centerPage, centerPage + 1, centerPage - 1)
                .filter { it in 0 until totalPages }
            val windowSet = window.toSet()

            // Evict distant pages outside [centerPage - 1 .. centerPage + 1]
            _sessionState.update { state ->
                if (state is ReaderSessionState.Ready) {
                    val trimmed = state.loadedPages.filterKeys { it in windowSet }
                    val trimmedHiRes = state.highResPages.filter { it in windowSet }.toSet()
                    state.copy(loadedPages = trimmed, highResPages = trimmedHiRes)
                } else {
                    state
                }
            }

            for (idx in window) {
                val readyState = _sessionState.value as? ReaderSessionState.Ready ?: break
                if (readyState.loadedPages.containsKey(idx)) continue

                val bitmap = session.renderPage(
                    index = idx,
                    targetWidthPx = viewportWidthPx,
                    zoomScale = 1f
                ) ?: continue

                _sessionState.update { state ->
                    if (state is ReaderSessionState.Ready && idx in (state.currentPage - 1)..(state.currentPage + 1)) {
                        state.copy(loadedPages = state.loadedPages + (idx to bitmap))
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun closeSession() {
        openJob?.cancel()
        pageLoadJob?.cancel()
        zoomUpgradeJob?.cancel()
        activeSession?.close()
        activeSession = null
        activeExternalId = null
        _sessionState.value = ReaderSessionState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        activeSession?.close()
        activeSession = null
        activeExternalId = null
    }

    class Factory(
        private val repository: LibraryRepository,
        private val preferences: PreferencesRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReaderViewModel(repository, preferences) as T
        }
    }
}
