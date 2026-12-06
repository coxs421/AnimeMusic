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

    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Token de AudD. Se guarda solo en el dispositivo; nunca va dentro del APK ni del repositorio. */
    var token by mutableStateOf(prefs.getString("audd_token", "") ?: "")
        private set

    private val recorder = Recorder(app)
    private val store = LibraryStore(app)
    private val listenSeconds = 20
    private val maxFileBytes = 10L * 1024 * 1024

    init {
        viewModelScope.launch {
            library = withContext(Dispatchers.IO) { store.load() }
        }
    }

    fun saveToken(value: String) {
        token = value.trim()
        prefs.edit().putString("audd_token", token).apply()
    }

    private val busy get() = state is UiState.Listening || state is UiState.Searching

    /** Identifica con el micrófono (20 s). */
    fun listen() {
        if (busy) return
        if (token.isBlank()) { state = UiState.Failure("Primero escribe tu token de AudD."); return }
        viewModelScope.launch {
            try {
                recorder.start()
                for (s in listenSeconds downTo 1) {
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

    /** Identifica a partir de un archivo de audio elegido por el usuario. */
    fun identifyFile(uri: Uri) {
        if (busy) return
        if (token.isBlank()) { state = UiState.Failure("Primero escribe tu token de AudD."); return }
        viewModelScope.launch {
            try {
                state = UiState.Searching("Leyendo archivo…")
                val file = withContext(Dispatchers.IO) { copyToCache(uri) }
                analyze(file)
            } catch (e: Exception) {
                state = UiState.Failure(e.message ?: "Error desconocido")
            }
        }
    }

    private fun copyToCache(uri: Uri): File {
        val out = File(getApplication<Application>().cacheDir, "picked_audio")
        val input = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: error("No se pudo abrir el archivo")
        input.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        if (out.length() > maxFileBytes) {
            out.delete()
            error("El archivo es demasiado grande (máximo ~10 MB). Prueba con un fragmento más corto.")
        }
        return out
    }

    private suspend fun analyze(file: File) {
        state = UiState.Searching("Identificando canción…")
        val song = withContext(Dispatchers.IO) { Api.identify(file, token) }
        if (song == null) {
            state = UiState.NotFound("No se reconoció la canción. Acerca el teléfono a la fuente o prueba con otro fragmento.")
            return
        }

        lookupThemes(song)
    }

    /** Consulta AnimeThemes. Si falla, conserva la canción ya identificada y permite reintentar solo este paso. */
    private suspend fun lookupThemes(song: Song) {
        state = UiState.Searching("Buscando en openings y endings…")
        try {
            val themes = withContext(Dispatchers.IO) { Api.findAnimeThemes(song) }
            if (themes.isNotEmpty()) addToLibrary(song, themes)
            state = UiState.Result(song, themes)
        } catch (e: Exception) {
            state = UiState.ThemesUnavailable(song, e.message ?: "No se pudo consultar AnimeThemes.")
        }
    }

    /** Reintenta solo la búsqueda del animé, sin volver a grabar ni consultar AudD. */
    fun retryThemes() {
        val s = state as? UiState.ThemesUnavailable ?: return
        viewModelScope.launch { lookupThemes(s.song) }
    }

    /** Guarda una entrada por cada animé/opening/ending encontrado. Evita duplicados. */
    private suspend fun addToLibrary(song: Song, themes: List<ThemeMatch>) {
        val now = System.currentTimeMillis()
        val fresh = themes.map {
            LibraryEntry(song.title, song.artist, it.anime, it.type, it.sequence, it.thumbnail, now)
        }
        val merged = (fresh + library).distinctBy { it.key }
        library = merged
        withContext(Dispatchers.IO) { store.save(merged) }
    }

    fun removeFromLibrary(entry: LibraryEntry) {
        val updated = library.filterNot { it.key == entry.key }
        library = updated
        viewModelScope.launch(Dispatchers.IO) { store.save(updated) }
    }

    fun reset() { state = UiState.Idle }
}
