package com.ercris.animemusic

import android.app.Application
import android.content.Context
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

sealed interface AnimeAvailabilityState {
    data object Loading : AnimeAvailabilityState
    data class Available(val providers: List<String>, val sourceUrl: String?) : AnimeAvailabilityState
    data object NotAvailable : AnimeAvailabilityState
    data object NeedsApiKey : AnimeAvailabilityState
    data class Failed(val message: String) : AnimeAvailabilityState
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

    /** Clave de TMDB guardada solo en el dispositivo. */
    var tmdbApiKey by mutableStateOf(prefs.getString("tmdb_api_key", "") ?: "")
        private set

    /** Región utilizada para consultar el catálogo de streaming. */
    var watchRegion by mutableStateOf(
        prefs.getString("watch_region", "CL") ?: "CL"
    )
        private set

    val watchRegions = AnimeStreamingAvailability.regions
    val watchRegionLabel: String
        get() = watchRegions.firstOrNull { it.code == watchRegion }?.label ?: "Chile"

    private var availabilityCache by mutableStateOf<Map<String, AnimeAvailabilityState>>(emptyMap())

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
            library = withContext(Dispatchers.IO) { store.load() }
        }
    }

    fun saveToken(value: String) {
        token = value.trim()
        prefs.edit().putString("audd_token", token).apply()
    }

    fun saveTmdbApiKey(value: String) {
        tmdbApiKey = value.trim()
        prefs.edit().putString("tmdb_api_key", tmdbApiKey).apply()
        availabilityCache = emptyMap()
    }

    fun selectWatchRegion(region: String) {
        if (watchRegions.none { it.code == region }) return
        watchRegion = region
        prefs.edit().putString("watch_region", region).apply()
        availabilityCache = emptyMap()
    }

    private fun availabilityKey(animeTitle: String): String =
        watchRegion + "|" + AnimeStreamingAvailability.normalizeTitle(animeTitle)

    fun animeAvailabilityState(animeTitle: String): AnimeAvailabilityState? {
        if (tmdbApiKey.isBlank()) return AnimeAvailabilityState.NeedsApiKey
        return availabilityCache[availabilityKey(animeTitle)]
    }

    fun loadAnimeAvailability(animeTitle: String) {
        if (animeTitle.isBlank()) return
        val key = availabilityKey(animeTitle)
        if (availabilityCache.containsKey(key)) return
        if (tmdbApiKey.isBlank()) {
            availabilityCache = availabilityCache + (key to AnimeAvailabilityState.NeedsApiKey)
            return
        }

        val apiKey = tmdbApiKey
        val region = watchRegion
        availabilityCache = availabilityCache + (key to AnimeAvailabilityState.Loading)
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    AnimeStreamingAvailability.findProviders(animeTitle, apiKey, region)
                }
                val state = if (result.providers.isEmpty()) {
                    AnimeAvailabilityState.NotAvailable
                } else {
                    AnimeAvailabilityState.Available(result.providers, result.sourceUrl)
                }
                availabilityCache = availabilityCache + (key to state)
            } catch (e: Exception) {
                availabilityCache = availabilityCache + (
                    key to AnimeAvailabilityState.Failed(e.message ?: "No se pudo consultar la disponibilidad.")
                )
            }
        }
    }

    fun retryAnimeAvailability(animeTitle: String) {
        val key = availabilityKey(animeTitle)
        availabilityCache = availabilityCache - key
        loadAnimeAvailability(animeTitle)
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
                recorder.stop()
                state = UiState.Failure(e.message ?: "Error desconocido")
            }
        }
    }

    private suspend fun analyze(file: File) {
        state = UiState.Searching("Identificando canción…")
        val song = withContext(Dispatchers.IO) { Api.identify(file, token) }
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
            val canonicalSong = themes.firstOrNull()?.songTitle
                ?.takeIf { it.isNotBlank() }
                ?.let { song.copy(title = it) }
                ?: song
            if (themes.isNotEmpty()) addToLibrary(canonicalSong, themes)
            state = UiState.Result(canonicalSong, themes)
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
