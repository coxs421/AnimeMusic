package com.ercris.animemusic

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage

private val Bg = Color(0xFF070B1D)
private val Panel = Color(0xFF111832)
private val PanelLight = Color(0xFF1A2145)
private val Cyan = Color(0xFF35DFFF)
private val Violet = Color(0xFF8B5CF6)
private val Muted = Color(0xFFAAB4D2)

private val AnimeColors = darkColorScheme(
    primary = Cyan,
    onPrimary = Bg,
    secondary = Violet,
    onSecondary = Color.White,
    background = Bg,
    onBackground = Color.White,
    surface = Panel,
    onSurface = Color.White,
    surfaceVariant = PanelLight,
    onSurfaceVariant = Color(0xFFD0D4F0),
    surfaceContainer = Panel,
    surfaceContainerHighest = PanelLight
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
    var showLibrary by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = Bg,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { inner ->
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color(0xFF090E27), Bg, Color(0xFF0D1029))))
                .padding(inner)
        ) {
            if (showLibrary) {
                LibraryScreen(vm = vm, onBack = { showLibrary = false })
            } else {
                ListenScreen(vm = vm, onOpenLibrary = { showLibrary = true })
            }
        }
    }
}

@Composable
private fun ScreenHeader(onOpenLibrary: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("♫", color = Cyan, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text(
                "ANIME MUSIC",
                color = Cyan,
                fontSize = 25.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.sp
            )
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = PanelLight,
            border = androidx.compose.foundation.BorderStroke(1.dp, Violet.copy(alpha = .55f))
        ) {
            Row(
                Modifier.clickable(onClick = onOpenLibrary).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("☷", color = Cyan, fontSize = 22.sp)
                Spacer(Modifier.width(6.dp))
                Text("Lista", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ListenScreen(vm: MainViewModel, onOpenLibrary: () -> Unit) {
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
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ScreenHeader(onOpenLibrary)
        Spacer(Modifier.height(26.dp))
        Text(
            "¿QUÉ CANCIÓN DE ANIME ES?",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
        Text(
            "Reconoce openings y endings en segundos",
            color = Muted,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 7.dp)
        )
        Spacer(Modifier.height(26.dp))

        when (val s = vm.state) {
            is UiState.Idle -> {
                val ready = vm.token.isNotBlank()
                ListenHero(
                    enabled = ready,
                    onClick = onMic,
                    onChooseFile = { fileLauncher.launch(arrayOf("audio/*")) }
                )
                Spacer(Modifier.height(22.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FeaturePill("♫", "Micrófono · 20 s")
                    Spacer(Modifier.width(10.dp))
                    FeaturePill("♫", "Archivo de audio")
                }
                Spacer(Modifier.height(25.dp))
                TokenSection(vm)
            }
            is UiState.Listening -> {
                StatusPanel(title = "Escuchando…", subtitle = "Mantén el teléfono cerca de la música", value = "${s.secondsLeft}s")
                Spacer(Modifier.height(14.dp))
                Text("Analizando el sonido", color = Cyan, fontWeight = FontWeight.SemiBold)
            }
            is UiState.Searching -> {
                StatusPanel(title = s.msg, subtitle = "Esto puede tardar unos segundos", value = "♫")
                CircularProgressIndicator(color = Cyan, modifier = Modifier.padding(top = 16.dp))
            }
            is UiState.Result -> ResultView(s, onAgain = vm::reset)
            is UiState.ThemesUnavailable -> ThemesUnavailableView(s, onRetry = vm::retryThemes, onBack = vm::reset)
            is UiState.NotFound -> Message(s.msg, vm::reset)
            is UiState.Failure -> Message("Error: ${s.msg}", vm::reset)
        }
        Spacer(Modifier.height(22.dp))
        Text("ANIME MUSIC  •  DESCUBRE LA MÚSICA DETRÁS DEL ANIME", color = Muted.copy(alpha = .65f), fontSize = 9.sp, textAlign = TextAlign.Center, letterSpacing = 1.sp)
    }
}

@Composable
private fun ListenHero(enabled: Boolean, onClick: () -> Unit, onChooseFile: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Image(
            painter = painterResource(id = R.drawable.mascot_anime_music),
            contentDescription = "Mascota original de Anime Music con audífonos neón",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(238.dp)
                .clip(RoundedCornerShape(28.dp))
                .border(1.dp, Violet.copy(alpha = .65f), RoundedCornerShape(28.dp))
        )
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier.size(206.dp)
                .background(
                    Brush.radialGradient(listOf(Violet.copy(alpha = .34f), Cyan.copy(alpha = .12f), Color.Transparent)),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.size(174.dp)
                    .background(Brush.linearGradient(listOf(Color(0xFF172B57), Color(0xFF251B55))), CircleShape)
                    .border(2.dp, Brush.linearGradient(listOf(Cyan, Violet)), CircleShape)
                    .clickable(enabled = enabled, onClick = onClick),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🎙", color = Cyan, fontSize = 56.sp)
                    Text("IDENTIFICAR", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        Text("Escucha 20 segundos", color = Muted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(18.dp))
        OutlinedButton(
            onClick = onChooseFile,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(18.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Violet.copy(alpha = .8f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)
        ) {
            Text("▣   Seleccionar archivo de audio", fontWeight = FontWeight.SemiBold)
        }
        if (!enabled) {
            Text(
                "Configura tu token de AudD para comenzar",
                color = Muted,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp)
            )
        }
    }
}

@Composable
private fun FeaturePill(icon: String, label: String) {
    Surface(
        color = Panel.copy(alpha = .85f),
        shape = RoundedCornerShape(50),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = .08f))
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(icon, color = Cyan, fontSize = 16.sp)
            Spacer(Modifier.width(6.dp))
            Text(label, color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun StatusPanel(title: String, subtitle: String, value: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Panel,
        shape = RoundedCornerShape(24.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Cyan.copy(alpha = .35f))
    ) {
        Column(Modifier.padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, color = Cyan, fontSize = 42.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun TokenSection(vm: MainViewModel) {
    var editing by remember { mutableStateOf(vm.token.isBlank()) }
    var draft by remember { mutableStateOf(vm.token) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Panel.copy(alpha = .78f),
        shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = .07f))
    ) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (!editing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("●", color = Color(0xFF57E6A5), fontSize = 10.sp)
                    Spacer(Modifier.width(8.dp))
                    Text("Servicio de reconocimiento configurado", color = Muted, fontSize = 12.sp)
                }
                TextButton(onClick = { editing = true }) { Text("Cambiar token de AudD", color = Cyan) }
                return@Column
            }
            Text("CONFIGURACIÓN", color = Cyan, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, fontSize = 12.sp)
            Text(
                "Ingresa tu token gratuito de AudD. Se almacena únicamente en este teléfono.",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 7.dp, bottom = 10.dp)
            )
            OutlinedTextField(
                value = draft, onValueChange = { draft = it },
                label = { Text("Token de AudD") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions.Default,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { vm.saveToken(draft); editing = vm.token.isBlank() },
                enabled = draft.isNotBlank(),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Guardar configuración") }
        }
    }
}

@Composable
private fun Message(text: String, onAgain: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = Panel, shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No se pudo completar", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 19.sp)
            Spacer(Modifier.height(10.dp))
            Text(text, color = Color.White, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Button(onClick = onAgain, modifier = Modifier.fillMaxWidth()) { Text("Volver") }
        }
    }
}

@Composable
private fun ThemesUnavailableView(s: UiState.ThemesUnavailable, onRetry: () -> Unit, onBack: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        color = Panel,
        shape = RoundedCornerShape(22.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Violet.copy(alpha = .35f))
    ) {
        Column(Modifier.padding(18.dp)) {
            Text("CANCIÓN RECONOCIDA", color = Cyan, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, fontSize = 12.sp)
            Spacer(Modifier.height(10.dp))
            Text(s.song.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(s.song.artist, style = MaterialTheme.typography.titleMedium, color = Muted)
            s.song.album?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Muted) }
            Spacer(Modifier.height(16.dp))
            Text("No se pudo consultar AnimeThemes", color = Color(0xFFFFC66D), fontWeight = FontWeight.SemiBold)
            Text(s.msg, color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(8.dp))
            Text("La canción ya está identificada. Puedes reintentar sin volver a grabar.", color = Color.White, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onRetry, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Text("Reintentar búsqueda del anime")
            }
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Text("Volver")
            }
        }
    }
}

@Composable
private fun ResultView(r: UiState.Result, onAgain: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Surface(
            color = Panel,
            shape = RoundedCornerShape(22.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Cyan.copy(alpha = .3f))
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("CANCIÓN RECONOCIDA", color = Cyan, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Text(r.song.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(r.song.artist, style = MaterialTheme.typography.titleMedium, color = Muted)
                r.song.album?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Muted) }
            }
        }
        Spacer(Modifier.height(18.dp))
        if (r.themes.isEmpty()) {
            Text("Esta canción no figura como opening o ending en AnimeThemes. No se guardó en la biblioteca.", color = Muted)
        } else {
            Text("APARECE EN", color = Cyan, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            r.themes.forEach { t ->
                ItemCard(
                    thumbnail = t.thumbnail,
                    title = t.anime,
                    subtitle = "${kindLabel(t.type, t.sequence)} · ${t.slug}",
                    detail = null,
                    onDelete = null
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Button(onClick = onAgain, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
            Text("Identificar otra canción")
        }
    }
}

@Composable
private fun LibraryScreen(vm: MainViewModel, onBack: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = vm.library.filter { entry ->
        val q = query.trim().lowercase()
        q.isBlank() ||
            entry.songTitle.lowercase().contains(q) ||
            entry.artist.lowercase().contains(q) ||
            entry.anime.lowercase().contains(q)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, contentPadding = PaddingValues(4.dp)) {
                Text("‹", color = Cyan, fontSize = 32.sp)
            }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text("MI BIBLIOTECA", color = Cyan, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
                Text("${vm.library.size} canciones guardadas", color = Muted, fontSize = 12.sp)
            }
            Text("⌕", color = Cyan, fontSize = 30.sp)
        }
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Buscar canción, artista o anime") },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Cyan,
                unfocusedBorderColor = Violet.copy(alpha = .55f),
                cursorColor = Cyan
            )
        )
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("♫", color = Cyan, fontSize = 22.sp)
            Spacer(Modifier.width(8.dp))
            Text("CANCIONES ENCONTRADAS", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = .8.sp)
        }
        Spacer(Modifier.height(10.dp))
        if (vm.library.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("♫", color = Violet, fontSize = 58.sp)
                    Spacer(Modifier.height(10.dp))
                    Text("Tu biblioteca está vacía", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Las canciones que identifiques aparecerán aquí.", color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                }
            }
        } else if (filtered.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No se encontraron canciones para «$query».", color = Muted, textAlign = TextAlign.Center)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(filtered, key = { it.key }) { e ->
                    ItemCard(
                        thumbnail = e.thumbnail,
                        title = e.songTitle,
                        subtitle = e.artist,
                        detail = "${e.anime} · ${kindLabel(e.type, e.sequence)}",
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
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        colors = CardDefaults.cardColors(containerColor = PanelLight),
        shape = RoundedCornerShape(18.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = .06f))
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumbnail(thumbnail, contentDescription = subtitle)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Cyan) }
            }
            if (onDelete != null) {
                TextButton(onClick = onDelete) { Text("✕", color = Color(0xFFFF8298)) }
            }
        }
    }
}

@Composable
private fun Thumbnail(url: String?, contentDescription: String) {
    val mod = Modifier.size(width = 62.dp, height = 86.dp).clip(RoundedCornerShape(10.dp))
    if (url == null) {
        Surface(mod, color = Panel) {
            Box(contentAlignment = Alignment.Center) { Text("♫", color = Cyan, fontSize = 28.sp) }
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
