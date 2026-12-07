package com.ercris.animemusic

import android.Manifest
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlin.math.abs
import kotlin.math.sin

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
    surfaceContainerHigh = PanelLight,
    surfaceContainerHighest = PanelLight
)

private val NeonBrush = Brush.linearGradient(listOf(Cyan, Violet))

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = AnimeColors) { App(vm) } }
    }
}

// ───────────────────────── Navegación y permisos ─────────────────────────

@Composable
private fun App(vm: MainViewModel) {
    val ctx = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0 Inicio, 1 Biblioteca, 2 Ajustes
    var showToken by remember { mutableStateOf(false) }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.listen()
    }

    val onMic = {
        if (vm.token.isBlank()) {
            showToken = true
        } else {
            val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (ok) vm.listen() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val showingResult = selectedTab == 0 && vm.state is UiState.Result
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        SkyBackground(showTorii = selectedTab == 0 && !showingResult) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                when {
                    selectedTab == 1 -> {
                        BackHandler { selectedTab = 0 }
                        LibraryScreen(vm = vm, onBack = { selectedTab = 0 })
                    }
                    selectedTab == 2 -> {
                        BackHandler { selectedTab = 0 }
                        SettingsScreen(vm = vm, onOpenToken = { showToken = true })
                    }
                    vm.state is UiState.Result -> {
                        BackHandler { vm.reset() }
                        ResultScreen(
                            r = vm.state as UiState.Result,
                            onBack = vm::reset,
                            onOpenLibrary = { selectedTab = 1 }
                        )
                    }
                    else -> HomeScreen(
                        vm = vm,
                        onMic = onMic,
                        onOpenLibrary = { selectedTab = 1 },
                        onOpenToken = { showToken = true }
                    )
                }

                if (!showingResult) {
                    AppBottomNavigation(
                        selected = selectedTab,
                        onSelect = { tab ->
                            if (tab == 0 && selectedTab != 0 && vm.state is UiState.Result) vm.reset()
                            selectedTab = tab
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
        if (showToken) {
            TokenDialog(
                current = vm.token,
                onSave = { vm.saveToken(it); showToken = false },
                onDismiss = { showToken = false }
            )
        }
    }
}

@Composable
private fun AppBottomNavigation(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationBar(
        modifier = modifier.fillMaxWidth(),
        containerColor = Bg.copy(alpha = 0.97f),
        tonalElevation = 0.dp
    ) {
        NavigationBarItem(
            selected = selected == 0,
            onClick = { onSelect(0) },
            icon = { Icon(Icons.Filled.Home, contentDescription = "Inicio") },
            label = { Text("Inicio") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Cyan, selectedTextColor = Cyan,
                indicatorColor = PanelLight, unselectedIconColor = Muted, unselectedTextColor = Muted
            )
        )
        NavigationBarItem(
            selected = selected == 1,
            onClick = { onSelect(1) },
            icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Biblioteca") },
            label = { Text("Biblioteca") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Cyan, selectedTextColor = Cyan,
                indicatorColor = PanelLight, unselectedIconColor = Muted, unselectedTextColor = Muted
            )
        )
        NavigationBarItem(
            selected = selected == 2,
            onClick = { onSelect(2) },
            icon = { Icon(Icons.Filled.Settings, contentDescription = "Ajustes") },
            label = { Text("Ajustes") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Cyan, selectedTextColor = Cyan,
                indicatorColor = PanelLight, unselectedIconColor = Muted, unselectedTextColor = Muted
            )
        )
    }
}

// ───────────────────────── Inicio ─────────────────────────

@Composable
private fun HomeScreen(
    vm: MainViewModel,
    onMic: () -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenToken: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .padding(bottom = 84.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HomeHeader(libraryCount = vm.library.size, onOpenLibrary = onOpenLibrary, onOpenToken = onOpenToken)
        Spacer(Modifier.height(4.dp))

        when (val state = vm.state) {
            is UiState.Idle, is UiState.Listening, is UiState.Searching -> {
                // La mascota ocupa el área protagonista, como en la maqueta de inicio.
                Box(Modifier.fillMaxWidth().height(370.dp)) {
                    Image(
                        painter = painterResource(R.drawable.mascot),
                        contentDescription = "Mascota de Anime Music",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(270.dp).align(Alignment.TopCenter)
                            .clip(CircleShape)
                            .border(2.dp, NeonBrush, CircleShape)
                    )
                    HeroButton(
                        state = state,
                        onClick = onMic,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
                if (state is UiState.Idle) {
                    ListenTimeSelector(
                        options = vm.listenOptions,
                        selected = vm.listenSeconds,
                        onSelect = vm::selectListenSeconds
                    )
                    Spacer(Modifier.height(16.dp))
                    FeaturePanel()
                }
            }
            is UiState.ThemesUnavailable -> ThemesUnavailableCard(state, onRetry = vm::retryThemes, onBack = vm::reset)
            is UiState.NotFound -> MessageCard("No se reconoció la canción", state.msg, vm::reset)
            is UiState.Failure -> MessageCard("No se pudo completar", state.msg, vm::reset)
            is UiState.Result -> Unit
        }

        Spacer(Modifier.height(18.dp))
        EqualizerBars(Modifier.fillMaxWidth().height(64.dp))
    }
}

@Composable
private fun HomeHeader(libraryCount: Int, onOpenLibrary: () -> Unit, onOpenToken: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                "Anime",
                style = TextStyle(
                    brush = Brush.linearGradient(listOf(Color.White, Color(0xFFCFD8FF))),
                    fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic
                )
            )
            Text(
                "Music",
                style = TextStyle(
                    brush = Brush.linearGradient(listOf(Color(0xFFFFF176), Color(0xFFFF9800))),
                    fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic
                ),
                modifier = Modifier.offset(x = 14.dp, y = (-10).dp)
            )
            Text(
                "¿Qué canción de anime es?",
                color = Color(0xFFD8DEFF),
                fontStyle = FontStyle.Italic,
                fontSize = 14.sp,
                modifier = Modifier.offset(y = (-6).dp)
            )
        }
        Text("♫", color = Cyan, fontSize = 38.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(12.dp))
        Box {
            NeonIconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Filled.Menu, contentDescription = "Menú", tint = Color.White)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Biblioteca ($libraryCount)") },
                    onClick = { menuOpen = false; onOpenLibrary() }
                )
                DropdownMenuItem(
                    text = { Text("Token de AudD") },
                    onClick = { menuOpen = false; onOpenToken() }
                )
            }
        }
    }
}

@Composable
private fun NeonIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Panel.copy(alpha = 0.85f))
            .border(1.5.dp, NeonBrush, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/** Botón central grande con ondas de sonido a los lados. Cambia según el estado. */
@Composable
private fun HeroButton(state: UiState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "hero")
    val pulse by transition.animateFloat(
        initialValue = 1f, targetValue = 1.05f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val wave by transition.animateFloat(
        initialValue = 0f, targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1400, easing = androidx.compose.animation.core.LinearEasing)),
        label = "wave"
    )
    val busy = state !is UiState.Idle

    Box(
        modifier.fillMaxWidth().height(260.dp)
            .drawBehind {
                // Ondas laterales: estáticas en reposo, animadas al escuchar
                val cx = size.width / 2
                val cy = size.height / 2
                val radius = 100.dp.toPx()
                for (side in listOf(-1, 1)) {
                    for (i in 0 until 7) {
                        val base = listOf(0.35f, 0.6f, 0.9f, 0.7f, 0.5f, 0.4f, 0.25f)[i]
                        val k = if (busy) 0.5f + 0.5f * abs(sin(wave + i * 0.9f)) else 1f
                        val bh = 70.dp.toPx() * base * k
                        val x = cx + side * (radius + 14.dp.toPx() + i * 9.dp.toPx())
                        drawRoundRect(
                            color = Cyan.copy(alpha = 0.85f - i * 0.09f),
                            topLeft = Offset(x - 2.dp.toPx(), cy - bh / 2),
                            size = Size(4.dp.toPx(), bh),
                            cornerRadius = CornerRadius(2.dp.toPx())
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        // Halo
        Box(
            Modifier.size(236.dp).scale(if (busy) pulse else 1f).background(
                Brush.radialGradient(listOf(Violet.copy(alpha = 0.40f), Cyan.copy(alpha = 0.10f), Color.Transparent)),
                CircleShape
            )
        )
        Box(
            Modifier.size(200.dp).scale(if (busy) pulse else 1f)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFF1E5BFF), Color(0xFF14238F))))
                .border(3.dp, NeonBrush, CircleShape)
                .clickable(enabled = !busy, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            when (state) {
                is UiState.Listening -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${state.secondsLeft}", fontSize = 64.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Escuchando…", fontWeight = FontWeight.SemiBold)
                }
                is UiState.Searching -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 4.dp, modifier = Modifier.size(54.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(state.msg, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    MicIcon(Modifier.size(78.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Comenzar a\nidentificar",
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        lineHeight = 22.sp
                    )
                }
            }
        }
    }
}

/** Selector del tiempo de escucha (6 o 12 s). */
@Composable
private fun ListenTimeSelector(options: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("TIEMPO DE ESCUCHA", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { sec ->
                val isSelected = sec == selected
                Box(
                    Modifier.size(width = 70.dp, height = 44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) Brush.linearGradient(listOf(Cyan, Violet)) else Brush.linearGradient(listOf(Panel, Panel)))
                        .border(1.2.dp, if (isSelected) Color.Transparent else Violet.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        .clickable { onSelect(sec) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "$sec s",
                        color = if (isSelected) Bg else Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun FeaturePanel() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Panel.copy(alpha = 0.9f),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.2.dp, Cyan.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Descubre el nombre de la canción,\nsu artista y el anime donde aparece",
                textAlign = TextAlign.Center,
                fontStyle = FontStyle.Italic,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                color = Color(0xFFE3E8FF)
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
                FeatureItem("Canción") { Text("♪", color = Color(0xFFB98CFF), fontSize = 34.sp, fontWeight = FontWeight.Bold) }
                FeatureItem("Artista") { Icon(Icons.Filled.Person, null, tint = Color(0xFFFFC857), modifier = Modifier.size(34.dp)) }
                FeatureItem("Anime") { TvIcon(Modifier.size(34.dp)) }
                FeatureItem("Opening /\nEnding") { Icon(Icons.Filled.PlayArrow, null, tint = Pink, modifier = Modifier.size(34.dp)) }
            }
        }
    }
}

@Composable
private fun FeatureItem(label: String, icon: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(70.dp)) {
        Box(Modifier.height(38.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 14.sp)
    }
}

@Composable
private fun MessageCard(title: String, text: String, onAgain: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        color = Panel.copy(alpha = 0.92f),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.2.dp, Violet.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Warning, null, tint = Color(0xFFFFC66D), modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, color = Cyan, fontWeight = FontWeight.Bold, fontSize = 19.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(text, color = Color.White, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            PrimaryButton("Volver", icon = null, onClick = onAgain)
        }
    }
}

@Composable
private fun ThemesUnavailableCard(s: UiState.ThemesUnavailable, onRetry: () -> Unit, onBack: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        color = Panel.copy(alpha = 0.92f),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.2.dp, Violet.copy(alpha = 0.55f))
    ) {
        Column(Modifier.padding(18.dp)) {
            Text("CANCIÓN RECONOCIDA", color = Cyan, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            Text(s.song.title, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(s.song.artist, color = Muted, fontSize = 16.sp)
            s.song.album?.let { Text(it, color = Muted, fontSize = 14.sp) }
            Spacer(Modifier.height(14.dp))
            Text("No se pudo consultar AnimeThemes", color = Color(0xFFFFC66D), fontWeight = FontWeight.SemiBold)
            Text(s.msg, color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            Text(
                "La canción ya está identificada. Puedes reintentar sin volver a grabar.",
                fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)
            )
            Spacer(Modifier.height(14.dp))
            PrimaryButton("Reintentar búsqueda del anime", icon = Icons.Filled.Refresh, onClick = onRetry)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Violet.copy(alpha = 0.8f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)
            ) { Text("Volver") }
        }
    }
}

// ───────────────────────── Resultado ─────────────────────────

@Composable
private fun ResultScreen(r: UiState.Result, onBack: () -> Unit, onOpenLibrary: () -> Unit) {
    val main = r.themes.firstOrNull()
    val others = r.themes.drop(1)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            NeonIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
            }
            Text(
                "Resultado de identificación",
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                textAlign = TextAlign.Center,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
            NeonIconButton(onClick = onOpenLibrary) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Biblioteca", tint = Color.White)
            }
        }
        Spacer(Modifier.height(16.dp))

        Row(Modifier.fillMaxWidth()) {
            // Portada: carátula real del animé (o la mascota si no hay)
            Box(
                Modifier.weight(0.46f).aspectRatio(0.78f)
                    .clip(RoundedCornerShape(20.dp))
                    .border(2.dp, NeonBrush, RoundedCornerShape(20.dp))
                    .background(Panel)
            ) {
                if (main?.thumbnail != null) {
                    AsyncImage(
                        model = main.thumbnail,
                        contentDescription = main.anime,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.mascot),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(0.54f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                InfoField("CANCIÓN", r.song.title) { Text("♪", color = Color(0xFFB98CFF), fontSize = 24.sp, fontWeight = FontWeight.Bold) }
                InfoField("ARTISTA", r.song.artist) { Icon(Icons.Filled.Person, null, tint = Color(0xFF7FD0FF), modifier = Modifier.size(24.dp)) }
                if (main != null) {
                    InfoField("ANIME", main.anime) { TvIcon(Modifier.size(24.dp)) }
                    Column(Modifier.padding(start = 34.dp)) {
                        Text("TIPO", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
                        Spacer(Modifier.height(3.dp))
                        TypePill(main.type, main.sequence)
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        Spacer(Modifier.height(14.dp))
        StreamingLinks(songTitle = r.song.title, artist = r.song.artist, animeTitle = main?.anime)

        // Estado: solo se muestra lo que realmente se sabe (no hay porcentaje de coincidencia en las APIs)
        Surface(
            Modifier.fillMaxWidth(),
            color = Panel.copy(alpha = 0.92f),
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.5.dp, Cyan.copy(alpha = 0.6f))
        ) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null, tint = Mint, modifier = Modifier.size(46.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("¡Canción identificada!", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text(
                        if (main != null) "Guardada en tu biblioteca" else "No figura como opening o ending en AnimeThemes, por eso no se guardó",
                        color = Muted, fontSize = 13.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        EqualizerBars(Modifier.fillMaxWidth().height(46.dp))
        Spacer(Modifier.height(10.dp))

        if (others.isNotEmpty()) {
            Surface(
                Modifier.fillMaxWidth(),
                color = Panel.copy(alpha = 0.88f),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.2.dp, Violet.copy(alpha = 0.6f))
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text(
                        "Otras apariciones",
                        fontWeight = FontWeight.Bold, fontSize = 18.sp,
                        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)
                    )
                    others.forEach { t ->
                        SongRow(
                            thumbnail = t.thumbnail, title = t.anime, line2 = r.song.artist,
                            type = t.type, sequence = t.sequence, onDelete = null
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        PrimaryButton("Nueva identificación", icon = Icons.Filled.Refresh, onClick = onBack)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun InfoField(label: String, value: String, icon: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Box(Modifier.width(28.dp).padding(top = 2.dp), contentAlignment = Alignment.TopCenter) { icon() }
        Spacer(Modifier.width(6.dp))
        Column {
            Text(label, color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
            Text(value, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 21.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun TypePill(type: String, sequence: Int?) {
    val isOp = type == "OP"
    val color = if (isOp) Violet else Cyan
    Surface(
        color = color.copy(alpha = 0.28f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, color)
    ) {
        Text(
            kindLabel(type, sequence).uppercase(),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            fontWeight = FontWeight.Bold, fontSize = 14.sp
        )
    }
}

@Composable
private fun PrimaryButton(text: String, icon: ImageVector?, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().height(56.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF5B3BFF), Color(0xFF8B5CF6))))
            .border(1.5.dp, NeonBrush, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
    }
}

// ───────────────────────── Biblioteca ─────────────────────────

@Composable
private fun LibraryScreen(vm: MainViewModel, onBack: () -> Unit) {
    var favoritesOnly by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val visibleEntries = vm.library.filter { entry ->
        val matchesQuery = query.isBlank() ||
            listOf(entry.songTitle, entry.artist, entry.anime, kindLabel(entry.type, entry.sequence))
                .any { it.contains(query, ignoreCase = true) }
        matchesQuery && (!favoritesOnly || entry.isFavorite)
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp).padding(bottom = 84.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            NeonIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Mi Biblioteca", fontStyle = FontStyle.Italic, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                Text("${vm.library.size} canciones encontradas", color = Muted, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Buscar canción, artista o anime", color = Muted) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Cyan) },
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Cyan,
                unfocusedBorderColor = Violet.copy(alpha = 0.55f),
                cursorColor = Cyan,
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White
            )
        )
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Panel.copy(alpha = 0.8f))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("Canciones encontradas", "Favoritos").forEachIndexed { index, label ->
                val selected = favoritesOnly == (index == 1)
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                        .background(if (selected) Brush.horizontalGradient(listOf(Cyan.copy(alpha = 0.28f), Violet.copy(alpha = 0.28f))) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                        .clickable { favoritesOnly = index == 1 }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        color = if (selected) Cyan else Muted,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        if (visibleEntries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(R.drawable.mascot),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(112.dp).clip(RoundedCornerShape(28.dp))
                            .border(2.dp, NeonBrush, RoundedCornerShape(28.dp))
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        when {
                            query.isNotBlank() -> "No hay resultados"
                            favoritesOnly -> "Aún no tienes favoritos"
                            else -> "Tu biblioteca está vacía"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Text(
                        when {
                            query.isNotBlank() -> "Prueba con otro título, artista o anime."
                            favoritesOnly -> "Marca canciones con la estrella para guardarlas aquí."
                            else -> "Las canciones que identifiques aparecerán aquí."
                        },
                        color = Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(visibleEntries, key = { it.key }) { entry ->
                    Surface(
                        color = Panel.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, Violet.copy(alpha = 0.5f))
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            var expanded by remember(entry.key) { mutableStateOf(false) }
                            SongRow(
                                thumbnail = entry.thumbnail,
                                title = entry.songTitle,
                                line2 = entry.artist,
                                line3 = entry.anime,
                                type = entry.type,
                                sequence = entry.sequence,
                                onDelete = { vm.removeFromLibrary(entry) },
                                isFavorite = entry.isFavorite,
                                onFavorite = { vm.toggleFavorite(entry) }
                            )
                            TextButton(
                                onClick = { expanded = !expanded },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (expanded) "Ocultar plataformas" else "Ver plataformas de streaming",
                                    color = Cyan,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (expanded) {
                                StreamingLinks(songTitle = entry.songTitle, artist = entry.artist, animeTitle = entry.anime)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(vm: MainViewModel, onOpenToken: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp).padding(bottom = 92.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Ajustes", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Text("Configura el reconocimiento de Anime Music", color = Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(22.dp))
        Surface(
            Modifier.fillMaxWidth(),
            color = Panel.copy(alpha = 0.92f),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Cyan.copy(alpha = 0.55f))
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("CUENTA DE RECONOCIMIENTO", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Text("Token de AudD", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (vm.token.isBlank()) "No se ha configurado un token." else "Token guardado de forma cifrada en este dispositivo.",
                    color = Muted,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Configurar token", icon = Icons.Filled.Settings, onClick = onOpenToken)
            }
        }
        Spacer(Modifier.height(18.dp))
        Surface(
            Modifier.fillMaxWidth(),
            color = Panel.copy(alpha = 0.92f),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Violet.copy(alpha = 0.55f))
        ) {
            Column(Modifier.padding(18.dp)) {
                Text("RECONOCIMIENTO", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Spacer(Modifier.height(8.dp))
                Text("Tiempo de escucha", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Duración de captura de audio antes de consultar AudD.", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(14.dp))
                ListenTimeSelector(
                    options = vm.listenOptions,
                    selected = vm.listenSeconds,
                    onSelect = vm::selectListenSeconds
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("Anime Music · Versión 0.41", color = Muted, fontSize = 12.sp)
    }
}

/** Fila con miniatura, textos, chip Opening/Ending y (opcional) botón de borrar. */
@Composable
private fun SongRow(
    thumbnail: String?,
    title: String,
    line2: String,
    type: String,
    sequence: Int?,
    onDelete: (() -> Unit)?,
    line3: String? = null,
    isFavorite: Boolean = false,
    onFavorite: (() -> Unit)? = null
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Thumb(thumbnail)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line2, color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            line3?.let { Text(it, color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.height(5.dp))
            TypePill(type, sequence)
        }
        if (onFavorite != null) {
            IconButton(onClick = onFavorite) {
                if (isFavorite) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = "Quitar de favoritos",
                        tint = Color(0xFFFFD76A)
                    )
                } else {
                    Icon(Icons.Filled.Star, contentDescription = "Añadir a favoritos", tint = Muted)
                }
            }
        }
        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Eliminar", tint = Color(0xFFFF8298))
            }
        }
    }
}

@Composable
private fun StreamingLinks(songTitle: String, artist: String, animeTitle: String? = null) {
    val context = LocalContext.current
    val variants = remember(songTitle, artist, animeTitle) {
        StreamingSearch.buildVariants(songTitle, artist, animeTitle)
    }
    var selectedVariantIndex by remember(songTitle, artist, animeTitle) { mutableIntStateOf(0) }
    var variantsExpanded by remember { mutableStateOf(false) }
    val selectedVariant = variants.getOrNull(selectedVariantIndex) ?: variants.first()

    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PanelLight.copy(alpha = 0.75f))
            .border(1.dp, Cyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(10.dp)
    ) {
        Text(
            "BUSCAR CANCIÓN EN",
            color = Cyan,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.sp
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Variante de búsqueda",
                color = Muted,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f)
            )
            Box {
                TextButton(onClick = { variantsExpanded = true }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                    Text("Cambiar ▾", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                DropdownMenu(
                    expanded = variantsExpanded,
                    onDismissRequest = { variantsExpanded = false }
                ) {
                    variants.forEachIndexed { index, variant ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(variant.label, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        variant.query,
                                        color = Muted,
                                        fontSize = 11.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            onClick = {
                                selectedVariantIndex = index
                                variantsExpanded = false
                            }
                        )
                    }
                }
            }
        }
        Text(
            selectedVariant.query,
            color = Color.White,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StreamingButton(name = "YouTube", modifier = Modifier.weight(1f)) {
                openStreamingSearch(context, "YouTube", selectedVariant.query)
            }
            StreamingButton(name = "Spotify", modifier = Modifier.weight(1f)) {
                openStreamingSearch(context, "Spotify", selectedVariant.query)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StreamingButton(name = "Apple Music", modifier = Modifier.weight(1f)) {
                openStreamingSearch(context, "Apple Music", selectedVariant.query)
            }
            StreamingButton(name = "Tidal", modifier = Modifier.weight(1f)) {
                openStreamingSearch(context, "Tidal", selectedVariant.query)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "Si no encuentras la canción, cambia la variante y vuelve a buscar. La disponibilidad depende del catálogo.",
            color = Muted,
            fontSize = 11.sp
        )
    }

    /*
     * MÉTODO ANTERIOR COMPLETO (conservado comentado para comparación):
     *
     * @Composable
     * private fun StreamingLinks(songTitle: String, artist: String) {
     *     val context = LocalContext.current
     *     val query = Uri.encode("$songTitle $artist")
     *     Column(Modifier.fillMaxWidth().padding(10.dp)) {
     *         Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
     *             StreamingButton(name = "YouTube", modifier = Modifier.weight(1f)) {
     *                 context.startActivity(Intent(Intent.ACTION_VIEW,
     *                     Uri.parse("https://www.youtube.com/results?search_query=$query")))
     *             }
     *             StreamingButton(name = "Spotify", modifier = Modifier.weight(1f)) {
     *                 val spotifyUri = Uri.parse("spotify:search:$query")
     *                 try {
     *                     context.startActivity(Intent(Intent.ACTION_VIEW, spotifyUri))
     *                 } catch (_: android.content.ActivityNotFoundException) {
     *                     context.startActivity(Intent(Intent.ACTION_VIEW,
     *                         Uri.parse("https://open.spotify.com/search/$query")))
     *                 }
     *             }
     *         }
     *         Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
     *             StreamingButton(name = "Apple Music", modifier = Modifier.weight(1f)) {
     *                 context.startActivity(Intent(Intent.ACTION_VIEW,
     *                     Uri.parse("https://music.apple.com/search?term=$query")))
     *             }
     *             StreamingButton(name = "Tidal", modifier = Modifier.weight(1f)) {
     *                 context.startActivity(Intent(Intent.ACTION_VIEW,
     *                     Uri.parse("https://listen.tidal.com/search?q=$query")))
     *             }
     *         }
     *     }
     * }
     *
     * Este método enviaba una única consulta literal y no generaba variantes.
     */
}

private fun openStreamingSearch(context: android.content.Context, platform: String, rawQuery: String) {
    val query = Uri.encode(rawQuery)
    val url = when (platform) {
        "YouTube" -> "https://www.youtube.com/results?search_query=$query"
        "Apple Music" -> "https://music.apple.com/search?term=$query"
        "Tidal" -> "https://listen.tidal.com/search?q=$query"
        else -> null
    }

    if (platform == "Spotify") {
        val spotifyUri = Uri.parse("spotify:search:$query")
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, spotifyUri))
        } catch (_: android.content.ActivityNotFoundException) {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://open.spotify.com/search/$query"))
            )
        }
    } else if (url != null) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}

@Composable
private fun StreamingButton(name: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(42.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Violet.copy(alpha = 0.8f)),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
    ) {
        Text(name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun Thumb(url: String?) {
    val shape = RoundedCornerShape(12.dp)
    val mod = Modifier.size(width = 72.dp, height = 96.dp).clip(shape).border(1.5.dp, NeonBrush, shape)
    if (url == null) {
        Image(
            painter = painterResource(R.drawable.mascot),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = mod
        )
    } else {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = mod)
    }
}

// ───────────────────────── Token ─────────────────────────

@Composable
private fun TokenDialog(current: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var draft by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelLight,
        title = { Text("Token de AudD") },
        text = {
            Column {
                Text(
                    "Para reconocer canciones necesitas un token gratuito de AudD (dashboard.audd.io). " +
                        "Se guarda únicamente en este teléfono.",
                    color = Muted, fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Token") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions.Default,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }, enabled = draft.isNotBlank()) { Text("Guardar", color = Cyan) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = Muted) } }
    )
}
