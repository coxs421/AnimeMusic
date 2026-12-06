package com.ercris.animemusic

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage

private val Bg = Color(0xFF090C1F)
private val Cyan = Color(0xFF30DCFF)

private val AnimeColors = darkColorScheme(
    primary = Cyan,
    onPrimary = Bg,
    background = Bg,
    onBackground = Color.White,
    surface = Bg,
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1A2050),
    onSurfaceVariant = Color(0xFFD0D4F0),
    surfaceContainer = Color(0xFF0F1330),
    surfaceContainerHighest = Color(0xFF161B3D)
)

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = AnimeColors) { App(vm) } }
    }
}

@Composable
private fun App(vm: MainViewModel) {
    var tab by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Text("🎙") }, label = { Text("Escuchar") }
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Text("📚") }, label = { Text("Biblioteca (${vm.library.size})") }
                )
            }
        }
    ) { inner ->
        Surface(Modifier.fillMaxSize().padding(inner), color = Bg) {
            if (tab == 0) ListenScreen(vm) else LibraryScreen(vm)
        }
    }
}

@Composable
private fun ListenScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.listen()
    }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::identifyFile)
    }
    val onMic = {
        val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (ok) vm.listen() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            "♪  ANIME MUSIC", color = Cyan,
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold
        )
        Text("¿Qué canción de anime es?", Modifier.padding(top = 8.dp, bottom = 24.dp))

        when (val s = vm.state) {
            is UiState.Idle -> {
                val ready = vm.token.isNotBlank()
                Button(onClick = onMic, enabled = ready, modifier = Modifier.fillMaxWidth()) {
                    Text("🎙  Identificar con micrófono (20 s)")
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = { fileLauncher.launch(arrayOf("audio/*")) },
                    enabled = ready, modifier = Modifier.fillMaxWidth()
                ) { Text("Seleccionar archivo de audio") }
                Spacer(Modifier.height(24.dp))
                TokenSection(vm)
            }
            is UiState.Listening -> {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text("Escuchando… ${s.secondsLeft}s")
            }
            is UiState.Searching -> {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(s.msg)
            }
            is UiState.Result -> ResultView(s, onAgain = vm::reset)
            is UiState.ThemesUnavailable -> ThemesUnavailableView(s, onRetry = vm::retryThemes, onBack = vm::reset)
            is UiState.NotFound -> Message(s.msg, vm::reset)
            is UiState.Failure -> Message("Error: ${s.msg}", vm::reset)
        }
    }
}

@Composable
private fun TokenSection(vm: MainViewModel) {
    var editing by remember { mutableStateOf(vm.token.isBlank()) }
    var draft by remember { mutableStateOf(vm.token) }

    if (!editing) {
        TextButton(onClick = { editing = true }) { Text("Cambiar token de AudD") }
        return
    }
    Text(
        "Para reconocer canciones necesitas un token gratuito de AudD (dashboard.audd.io). " +
            "Se guarda solo en este teléfono.",
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = draft, onValueChange = { draft = it },
        label = { Text("Token de AudD") },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions.Default,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(8.dp))
    Button(
        onClick = { vm.saveToken(draft); editing = vm.token.isBlank() },
        enabled = draft.isNotBlank()
    ) { Text("Guardar token") }
}

@Composable
private fun Message(text: String, onAgain: () -> Unit) {
    Text(text, textAlign = TextAlign.Center)
    Spacer(Modifier.height(16.dp))
    Button(onClick = onAgain) { Text("Volver") }
}

@Composable
private fun ThemesUnavailableView(s: UiState.ThemesUnavailable, onRetry: () -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text("Canción reconocida", style = MaterialTheme.typography.titleMedium, color = Cyan)
        Spacer(Modifier.height(8.dp))
        Text(s.song.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(s.song.artist, style = MaterialTheme.typography.titleMedium)
        s.song.album?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(16.dp))
        Text("No se pudo buscar el animé: ${s.msg}")
        Spacer(Modifier.height(4.dp))
        Text("La canción ya está identificada; reintenta la búsqueda sin volver a grabar.", style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) { Text("Reintentar búsqueda del animé") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Volver") }
    }
}

@Composable
private fun ResultView(r: UiState.Result, onAgain: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(r.song.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(r.song.artist, style = MaterialTheme.typography.titleMedium)
        r.song.album?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Spacer(Modifier.height(16.dp))

        if (r.themes.isEmpty()) {
            Text("Esta canción no figura como opening o ending de ningún animé en AnimeThemes, así que no se guardó en la biblioteca.")
        } else {
            Text("Aparece en (guardado en tu biblioteca):", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            r.themes.forEach { t ->
                ItemCard(
                    thumbnail = t.thumbnail,
                    title = t.anime,
                    subtitle = "${kindLabel(t.type, t.sequence)} (${t.slug})",
                    detail = null,
                    onDelete = null
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAgain) { Text("Identificar otra") }
    }
}

@Composable
private fun LibraryScreen(vm: MainViewModel) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 24.dp)) {
        Text(
            "Biblioteca", color = Cyan,
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(12.dp))

        if (vm.library.isEmpty()) {
            Text("Aún no hay canciones. Identifica una canción de anime y aparecerá aquí.")
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(vm.library, key = { it.key }) { e ->
                    ItemCard(
                        thumbnail = e.thumbnail,
                        title = e.songTitle,
                        subtitle = e.anime,
                        detail = kindLabel(e.type, e.sequence),
                        onDelete = { vm.removeFromLibrary(e) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ItemCard(
    thumbnail: String?,
    title: String,
    subtitle: String,
    detail: String?,
    onDelete: (() -> Unit)?
) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(thumbnail, contentDescription = subtitle)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Cyan) }
            }
            if (onDelete != null) {
                TextButton(onClick = onDelete) { Text("✕") }
            }
        }
    }
}

@Composable
private fun Thumbnail(url: String?, contentDescription: String) {
    val mod = Modifier.size(width = 56.dp, height = 80.dp).clip(RoundedCornerShape(8.dp))
    if (url == null) {
        Surface(mod, color = MaterialTheme.colorScheme.surface) {
            Box(contentAlignment = Alignment.Center) { Text("🎵") }
        }
    } else {
        AsyncImage(
            model = url,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = mod
        )
    }
}
