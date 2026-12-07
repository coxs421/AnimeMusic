package com.ercris.animemusic

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
    var token by mutableStateOf(runCatching { SecureStorage.readToken(prefs) }.getOrDefault(""))
        private set

    /** Duraciones de escucha permitidas, en segundos. */
    val listenOptions = listOf(6, 12)

    /** Tiempo de escucha elegido por el usuario; se recuerda entre sesiones. */
    var listenSeconds by mutableStateOf(
        prefs.getInt("listen_seconds", 12).let { if (it in listenOptions) it else 12 }
    )
        private set

    private val recorder = Recorder(app)
    private val store = LibraryStore(app)

    init {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { store.load() } }
                .onSuccess { library = it }
                .onFailure {
                    state = UiState.Failure("No se pudo descifrar la biblioteca. Se conservaron los datos cifrados para evitar sobrescribirlos.")
                }
        }
    }

    fun saveToken(value: String) {
        val clean = value.trim()
        runCatching { SecureStorage.writeToken(prefs, clean) }
            .onSuccess { token = clean }
            .onFailure { state = UiState.Failure("No se pudo guardar el token de forma segura.") }
    }

    fun selectListenSeconds(seconds: Int) {
        if (seconds !in listenOptions) return
        listenSeconds = seconds
        prefs.edit().putInt("listen_seconds", seconds).apply()
    }

    private val busy get() = state is UiState.Listening || state is UiState.Searching

    /** Identifica con el micrófono durante [listenSeconds] segundos. */
    fun listen() {
        if (busy) return
        if (token.isBlank()) { state = UiState.Failure("Primero escribe tu token de AudD."); return }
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
                recorder.abort()
                state = UiState.Failure(e.message ?: "Error desconocido")
            }
        }
    }

    private suspend fun analyze(file: File) {
        state = UiState.Searching("Identificando canción…")
        val song = try {
            withContext(Dispatchers.IO) { Api.identify(file, token) }
        } finally {
            // El audio solo existe para la consulta a AudD; no se conserva después.
            withContext(NonCancellable + Dispatchers.IO) { if (file.exists()) file.delete() }
        }
        if (song == null) {
            state = UiState.NotFound("Tuvimos problemas para identificar tu canción, es probable que aún no la conozcamos, intenta otra vez.")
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
        val fresh = themes.map { theme ->
            val entry = LibraryEntry(song.title, song.artist, theme.anime, theme.type, theme.sequence, theme.thumbnail, now)
            val previous = library.firstOrNull { it.key == entry.key }
            if (previous != null) entry.copy(isFavorite = previous.isFavorite) else entry
        }
        val merged = (fresh + library).distinctBy { it.key }
        library = merged
        withContext(Dispatchers.IO) { store.save(merged) }
    }

    fun toggleFavorite(entry: LibraryEntry) {
        val updated = library.map { current ->
            if (current.key == entry.key) current.copy(isFavorite = !current.isFavorite) else current
        }
        library = updated
        viewModelScope.launch(Dispatchers.IO) { store.save(updated) }
    }

    fun removeFromLibrary(entry: LibraryEntry) {
        val updated = library.filterNot { it.key == entry.key }
        library = updated
        viewModelScope.launch(Dispatchers.IO) { store.save(updated) }
    }

    fun reset() { state = UiState.Idle }
}
