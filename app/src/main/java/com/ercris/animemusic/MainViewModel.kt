package com.ercris.animemusic

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface UiState {
    data object Idle : UiState
    data class Listening(val secondsLeft: Int) : UiState
    data class Searching(val msg: String) : UiState
    data class Result(val song: Song, val themes: List<ThemeMatch>) : UiState
    data class ThemesUnavailable(val song: Song, val msg: String) : UiState
    data class NotFound(val msg: String) : UiState
    data class Failure(val msg: String) : UiState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    var state by mutableStateOf<UiState>(UiState.Idle)
        private set
    var library by mutableStateOf<List<LibraryEntry>>(emptyList())
        private set
    var storageReady by mutableStateOf(false)
        private set
    var hasStoredToken by mutableStateOf(false)
        private set
    var tokenUnlocked by mutableStateOf(false)
        private set
    var storageError by mutableStateOf<String?>(null)
        private set

    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private var dataStore: PersistentDataStore? = null

    /** La credencial solo vive en memoria tras desbloquearse; el archivo compartido está cifrado. */
    var token by mutableStateOf("")
        private set

    val listenOptions = listOf(6, 12)
    var listenSeconds by mutableStateOf(
        prefs.getInt("listen_seconds", 12).let { if (it in listenOptions) it else 12 }
    )
        private set

    private val recognitionProvider: MusicRecognitionProvider = AudDRecognitionProvider { token }
    private val recorder = Recorder(app)

    init {
        prefs.getString("storage_tree_uri", null)?.let { saved ->
            runCatching { attachStorage(Uri.parse(saved)) }
        }
    }

    fun attachStorage(uri: Uri) {
        try {
            val store = PersistentDataStore(getApplication(), uri)
            dataStore = store
            token = ""
            tokenUnlocked = false
            prefs.edit().putString("storage_tree_uri", uri.toString()).apply()
            viewModelScope.launch {
                try {
                    val loaded = withContext(Dispatchers.IO) { store.loadLibrary() }
                    // Migración de seguridad: conservar la biblioteca privada antigua si existe.
                    val legacy = LibraryStore(getApplication()).load()
                    val finalList = if (loaded.isEmpty() && legacy.isNotEmpty()) {
                        withContext(Dispatchers.IO) { store.saveLibrary(legacy) }
                        legacy
                    } else loaded
                    library = finalList
                    hasStoredToken = withContext(Dispatchers.IO) { store.hasToken() }
                    if (hasStoredToken) {
                        val restoredToken = withContext(Dispatchers.IO) { store.unlockTokenAutomatically() }
                        if (!restoredToken.isNullOrBlank()) {
                            token = restoredToken
                            tokenUnlocked = true
                        }
                    }
                    storageReady = true
                    storageError = null
                } catch (e: Exception) {
                    storageError = e.message ?: "No se pudo acceder a la carpeta."
                    storageReady = false
                }
            }
        } catch (e: Exception) {
            storageError = e.message ?: "No se pudo abrir la carpeta seleccionada."
            storageReady = false
        }
    }

    fun unlockToken(password: String): Boolean {
        return try {
            val value = dataStore?.unlockToken(password) ?: return false
            token = value
            tokenUnlocked = true
            true
        } catch (_: Exception) {
            false
        }
    }

    fun saveToken(value: String, recoveryPassword: String) {
        val clean = value.trim()
        require(clean.isNotBlank()) { "Ingresa un token de AudD." }
        val store = dataStore ?: error("Primero debes seleccionar una carpeta.")
        store.saveToken(clean, recoveryPassword)
        token = clean
        tokenUnlocked = true
        hasStoredToken = true
    }

    fun deleteStoredToken() {
        dataStore?.deleteToken()
        token = ""
        hasStoredToken = false
        tokenUnlocked = false
    }

    fun deleteAllData() {
        dataStore?.clearAll()
        library = emptyList()
        deleteStoredToken()
    }

    fun selectListenSeconds(seconds: Int) {
        if (seconds !in listenOptions) return
        listenSeconds = seconds
        prefs.edit().putInt("listen_seconds", seconds).apply()
    }

    private val busy get() = state is UiState.Listening || state is UiState.Searching

    fun listen() {
        if (busy) return
        if (!recognitionProvider.isConfigured()) {
            state = UiState.Failure("Configura las credenciales del proveedor de reconocimiento.")
            return
        }
        viewModelScope.launch {
            try {
                recorder.start()
                val total = listenSeconds
                for (s in total downTo 1) {
                    state = UiState.Listening(s)
                    delay(1000)
                }
                val file = recorder.stop()
                if (file == null) {
                    state = UiState.Failure("No se pudo grabar audio")
                    return@launch
                }
                analyze(file)
            } catch (e: Exception) {
                recorder.stop()
                state = UiState.Failure(e.message ?: "Error desconocido")
            }
        }
    }

    private suspend fun analyze(file: File) {
        state = UiState.Searching("Identificando canción…")
        val song = withContext(Dispatchers.IO) { recognitionProvider.identify(file) }
        if (song == null) {
            state = UiState.NotFound("Tuvimos problemas para identificar tu canción, es probable que aún no la conozcamos, intenta otra vez.")
            return
        }
        lookupThemes(song)
    }

    private suspend fun lookupThemes(song: Song) {
        state = UiState.Searching("Buscando en openings y endings…")
        try {
            val themes = withContext(Dispatchers.IO) { AnimeThemesApi.findAnimeThemes(song) }
            val canonicalSong = themes.firstOrNull()?.songTitle
                ?.takeIf { it.isNotBlank() }
                ?.let { song.copy(title = it) } ?: song
            if (themes.isNotEmpty()) addToLibrary(canonicalSong, themes)
            state = UiState.Result(canonicalSong, themes)
        } catch (e: Exception) {
            state = UiState.ThemesUnavailable(song, e.message ?: "No se pudo consultar AnimeThemes.")
        }
    }

    fun retryThemes() {
        val s = state as? UiState.ThemesUnavailable ?: return
        viewModelScope.launch { lookupThemes(s.song) }
    }

    private suspend fun addToLibrary(song: Song, themes: List<ThemeMatch>) {
        val now = System.currentTimeMillis()
        val fresh = themes.map {
            LibraryEntry(song.title, song.artist, it.anime, it.type, it.sequence, it.thumbnail, now)
        }
        val merged = (fresh + library).distinctBy { it.key }
        library = merged
        withContext(Dispatchers.IO) { dataStore?.saveLibrary(merged) }
    }

    fun removeFromLibrary(entry: LibraryEntry) {
        val updated = library.filterNot { it.key == entry.key }
        library = updated
        viewModelScope.launch(Dispatchers.IO) { dataStore?.saveLibrary(updated) }
    }

    fun reset() { state = UiState.Idle }
}
