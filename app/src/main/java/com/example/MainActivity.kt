package com.example

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.local.AppDatabase
import com.example.data.local.ComicEntity
import com.example.data.local.PreferencesRepository
import com.example.data.repository.CoverRepository
import com.example.data.repository.LibraryRepository
import com.example.ui.components.BookTransitionData
import com.example.ui.components.BookTransitionOverlay
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderSessionState
import com.example.ui.reader.ReaderViewModel
import com.example.ui.theme.VinetaTheme

data class ExternalOpenRequest(
    val uri: Uri,
    val requestId: Long
)

class MainActivity : ComponentActivity() {

    private lateinit var repository: LibraryRepository
    private lateinit var preferencesRepository: PreferencesRepository

    private var externalOpenRequest by mutableStateOf<ExternalOpenRequest?>(null)
    private var libraryWasShown by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )

        val db = AppDatabase.getInstance(applicationContext)
        val coverRepository = CoverRepository(
            context = applicationContext,
            onCoverPersisted = { uriString, coverPath, pageCount ->
                db.comicDao().updateCoverResult(
                    uriString = uriString,
                    coverPath = coverPath,
                    failed = false,
                    totalPages = pageCount
                )
            }
        )
        repository = LibraryRepository(
            context = applicationContext,
            comicDao = db.comicDao(),
            locationDao = db.locationDao(),
            coverRepository = coverRepository,
            externalProgressDao = db.externalProgressDao()
        )
        preferencesRepository = PreferencesRepository(applicationContext)

        if (savedInstanceState == null) {
            val initialExternalUri = extractExternalUri(intent)
            if (initialExternalUri != null) {
                takePersistableReadPermissionIfOffered(intent, initialExternalUri)
                libraryWasShown = false
                externalOpenRequest = ExternalOpenRequest(
                    uri = initialExternalUri,
                    requestId = System.nanoTime()
                )
            } else {
                libraryWasShown = true
            }
        }

        setContent {
            VinetaTheme {
                VinetaApp(
                    repository = repository,
                    preferencesRepository = preferencesRepository,
                    libraryWasShown = libraryWasShown,
                    externalOpenRequest = externalOpenRequest,
                    onExternalRequestConsumed = { requestId ->
                        if (externalOpenRequest?.requestId == requestId) {
                            externalOpenRequest = null
                        }
                    },
                    onExitApp = { finish() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val newUri = extractExternalUri(intent)
        if (newUri != null) {
            takePersistableReadPermissionIfOffered(intent, newUri)
            externalOpenRequest = ExternalOpenRequest(
                uri = newUri,
                requestId = System.nanoTime()
            )
        } else if (intent.action == Intent.ACTION_MAIN) {
            libraryWasShown = true
        }
    }

    private fun extractExternalUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> {
                intent.data ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                    ?: intent.data
            }
            else -> null
        }
    }

    private fun takePersistableReadPermissionIfOffered(intent: Intent, uri: Uri) {
        if ((intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
        }
    }
}

@Composable
fun VinetaApp(
    repository: LibraryRepository,
    preferencesRepository: PreferencesRepository,
    libraryWasShown: Boolean = true,
    externalOpenRequest: ExternalOpenRequest? = null,
    onExternalRequestConsumed: (Long) -> Unit = {},
    onExitApp: () -> Unit = {}
) {
    val readerViewModel: ReaderViewModel = viewModel(
        factory = ReaderViewModel.Factory(repository, preferencesRepository)
    )

    val libraryState by if (libraryWasShown) {
        val libraryViewModel: LibraryViewModel = viewModel(
            factory = LibraryViewModel.Factory(repository, preferencesRepository)
        )
        libraryViewModel.uiState.collectAsStateWithLifecycle()
    } else {
        remember { mutableStateOf(com.example.ui.library.LibraryUiState()) }
    }

    val coverStates by repository.coverRepository.coverStates.collectAsStateWithLifecycle()
    val readerState by readerViewModel.sessionState.collectAsStateWithLifecycle()
    val isMangaMode by readerViewModel.isMangaMode.collectAsStateWithLifecycle()

    val coverBoundsRegistry = remember { mutableStateMapOf<String, Rect>() }
    var activeComic by remember { mutableStateOf<ComicEntity?>(null) }
    var isExternalReaderActive by remember { mutableStateOf(false) }
    var bookTransition by remember { mutableStateOf<BookTransitionData?>(null) }

    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val screenWidthPx = with(density) { maxWidth.roundToPx() }.coerceAtLeast(1080)

        LaunchedEffect(externalOpenRequest?.requestId) {
            val req = externalOpenRequest ?: return@LaunchedEffect
            bookTransition = null
            activeComic = null
            isExternalReaderActive = true
            readerViewModel.openExternalUri(req.uri, screenWidthPx)
            onExternalRequestConsumed(req.requestId)
        }

        if (libraryWasShown) {
            val libraryViewModel: LibraryViewModel = viewModel(
                factory = LibraryViewModel.Factory(repository, preferencesRepository)
            )
            val folderPickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { uri ->
                libraryViewModel.onFolderSelected(uri)
            }

            LibraryScreen(
                uiState = libraryState,
                coverStates = coverStates,
                coverCacheKeyProvider = { comic -> repository.coverRepository.cacheKeyFor(comic) },
                bitmapProvider = { comic -> repository.coverRepository.getCachedBitmap(comic) },
                onEnsureCoverLoaded = { comic, w, h -> libraryViewModel.ensureCoverLoaded(comic, w, h) },
                onUpdateCoverPriorities = { visible, neighbors, w, h ->
                    libraryViewModel.updateCoverPriorities(visible, neighbors, w, h)
                },
                onPickFolder = { folderPickerLauncher.launch(null) },
                onSelectLocation = { uri -> libraryViewModel.selectLocation(uri) },
                onToggleLocationCollapsed = { uri, collapsed ->
                    libraryViewModel.toggleLocationCollapsed(uri, collapsed)
                },
                onRetryLocation = { uri -> libraryViewModel.retryLocation(uri) },
                onScrollToLocationConsumed = { libraryViewModel.consumeScrollToLocation() },
                onRenameLocation = { uri, newName -> libraryViewModel.renameLocation(uri, newName) },
                onRemoveLocation = { uri -> libraryViewModel.removeLocation(uri) },
                onCarouselPageChanged = { uri, page -> libraryViewModel.onCarouselPageChanged(uri, page) },
                onRefresh = { libraryViewModel.refreshLibrary() },
                onToggleViewMode = { libraryViewModel.toggleViewMode() },
                onOpenComic = { comic, bounds ->
                    if (bookTransition == null && activeComic == null && !isExternalReaderActive) {
                        activeComic = comic
                        readerViewModel.openComic(comic, screenWidthPx)
                        bookTransition = BookTransitionData(
                            comic = comic,
                            sourceBounds = bounds ?: coverBoundsRegistry[comic.uriString],
                            isOpening = true
                        )
                    }
                },
                onDismissError = { libraryViewModel.dismissError() },
                coverBoundsRegistry = coverBoundsRegistry
            )
        }

        val currentComic = activeComic
        if ((currentComic != null || isExternalReaderActive) && readerState !is ReaderSessionState.Idle) {
            ReaderScreen(
                sessionState = readerState,
                isMangaMode = isMangaMode,
                onPageSelected = { page -> readerViewModel.onPageSelected(page) },
                onRequestHighRes = { page, zoom -> readerViewModel.requestZoomQuality(page, zoom) },
                onToggleMangaMode = { readerViewModel.toggleMangaMode() },
                onClose = {
                    if (isExternalReaderActive) {
                        readerViewModel.closeSession()
                        isExternalReaderActive = false
                        if (!libraryWasShown) {
                            onExitApp()
                        }
                    } else if (bookTransition == null && currentComic != null) {
                        val closingBounds = coverBoundsRegistry[currentComic.uriString]
                        readerViewModel.closeSession()
                        activeComic = null
                        bookTransition = BookTransitionData(
                            comic = currentComic,
                            sourceBounds = closingBounds,
                            isOpening = false
                        )
                    }
                }
            )
        }

        val currentTransition = bookTransition
        if (currentTransition != null) {
            BookTransitionOverlay(
                transition = currentTransition,
                coverStatus = coverStates[repository.coverRepository.cacheKeyFor(currentTransition.comic)],
                bitmapProvider = { comic -> repository.coverRepository.getCachedBitmap(comic) },
                onAnimationFinished = {
                    bookTransition = null
                }
            )
        }
    }
}
