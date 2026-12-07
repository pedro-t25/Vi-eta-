package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "vineta_prefs")

enum class LibraryViewMode {
    CAROUSEL,
    GRID
}

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val FOLDER_URI = stringPreferencesKey("selected_folder_uri")
        val VIEW_MODE = stringPreferencesKey("library_view_mode")
        val MANGA_MODE = booleanPreferencesKey("reader_manga_mode")
    }

    val selectedFolderUri: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[Keys.FOLDER_URI]
    }

    val viewMode: Flow<LibraryViewMode> = context.dataStore.data.map { prefs ->
        when (prefs[Keys.VIEW_MODE]) {
            LibraryViewMode.GRID.name -> LibraryViewMode.GRID
            else -> LibraryViewMode.CAROUSEL
        }
    }

    val mangaMode: Flow<Boolean> = context.dataStore.data.map { prefs ->
        prefs[Keys.MANGA_MODE] ?: false
    }

    suspend fun setSelectedFolderUri(uriString: String?) {
        context.dataStore.edit { prefs ->
            if (uriString == null) {
                prefs.remove(Keys.FOLDER_URI)
            } else {
                prefs[Keys.FOLDER_URI] = uriString
            }
        }
    }

    suspend fun setViewMode(mode: LibraryViewMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.VIEW_MODE] = mode.name
        }
    }

    suspend fun setMangaMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.MANGA_MODE] = enabled
        }
    }
}
