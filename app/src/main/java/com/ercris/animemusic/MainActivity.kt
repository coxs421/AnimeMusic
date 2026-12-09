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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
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
import kotlinx.coroutines.delay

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
private const val AUDD_DASHBOARD_URL = "https://dashboard.audd.io/"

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

@Composable
private fun SplashScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.sscreen),
            contentDescription = "Presentación de Anime Music",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

// ───────────────────────── Navegación y permisos ─────────────────────────

@Composable
private fun App(vm: MainViewModel) {
    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(3_000)
        showSplash = false
    }

    if (showSplash) {
        SplashScreen()
        return
    }

    val ctx = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var showToken by remember { mutableStateOf(false) }
    var showWelcome by remember { mutableStateOf(false) }
    var showUnlock by remember { mutableStateOf(false) }
    var showDeleteAll by remember { mutableStateOf(false) }
    var showResetToken by remember { mutableStateOf(false) }
    var unlockError by remember { mutableStateOf<String?>(null) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                vm.attachStorage(uri)
            }.onFailure { unlockError = it.message ?: "No se pudo guardar el acceso a la carpeta." }
        }
    }

    LaunchedEffect(vm.storageReady, vm.hasStoredToken, vm.tokenUnlocked) {
        if (!vm.storageReady) {
            showWelcome = false
            showUnlock = false
        } else if (vm.hasStoredToken && !vm.tokenUnlocked) {
            showUnlock = true
            showWelcome = false
        } else if (!vm.hasStoredToken) {
            showUnlock = false
            showWelcome = true
        } else {
            showUnlock = false
            showWelcome = false
        }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.listen()
    }
    val onMic = {
        if (vm.token.isBlank()) showToken = true
        else {
            val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (ok) vm.listen() else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val result = vm.state as? UiState.Result
    BackHandler(enabled = result != null) { vm.reset() }
    BackHandler(enabled = selectedTab != 0 && result == null) { selectedTab = 0 }

    CompositionLocalProvider(LocalContentColor provides Color.White) {
        SkyBackground(showTorii = selectedTab == 0 && result == null) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        result != null -> ResultScreen(
                            r = result,
                            onBack = vm::reset,
                            onOpenLibrary = { vm.reset(); selectedTab = 1 }
                        )
                        selectedTab == 1 -> LibraryScreen(vm = vm, onBack = { selectedTab = 0 })
                        selectedTab == 2 -> SettingsScreen(
                            vm = vm,
                            onToken = { showToken = true },
                            onDeleteAll = { showDeleteAll = true }
                        )
                        else -> HomeScreen(vm = vm, onMic = onMic)
                    }
                }
                if (result == null) {
                    BottomNavigationBar(selectedTab = selectedTab, onSelect = { selectedTab = it })
                }
            }
        }

        if (!vm.storageReady) {
            StorageAccessDialog(
                error = vm.storageError,
                onChoose = { folderPicker.launch(null) }
            )
        }

        if (showUnlock && vm.storageReady) {
            UnlockTokenDialog(
                error = unlockError,
                onUnlock = { password ->
                    val ok = vm.unlockToken(password)
                    unlockError = if (ok) null else "Contraseña incorrecta o archivo dañado."
                    if (ok) showUnlock = false
                },
                onForgotPassword = { showResetToken = true }
            )
        }

        if (showWelcome && vm.storageReady && !vm.hasStoredToken) {
            WelcomeDialog(
                onHaveToken = { showWelcome = false; showToken = true },
                onRequestToken = {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AUDD_DASHBOARD_URL)))
                }
            )
        }
        if (showToken) {
            TokenDialog(
                current = vm.token,
                error = unlockError,
                onSave = { value, password ->
                    runCatching { vm.saveToken(value, password) }
                        .onSuccess { unlockError = null; showToken = false; showWelcome = false }
                        .onFailure { unlockError = it.message ?: "No se pudo guardar el token." }
                },
                onDismiss = { showToken = false }
            )
        }
        if (showResetToken) {
            ResetTokenDialog(
                onConfirm = {
                    vm.deleteStoredToken()
                    showResetToken = false
                    showUnlock = false
                    showWelcome = true
                },
                onDismiss = { showResetToken = false }
            )
        }
        if (showDeleteAll) {
            DeleteAllDialog(
                onConfirm = {
                    vm.deleteAllData()
                    showDeleteAll = false
                    showWelcome = true
                },
                onDismiss = { showDeleteAll = false }
            )
        }
    }
}

@Composable
private fun StorageAccessDialog(error: String?, onChoose: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = PanelLight,
        title = { Text("Almacenamiento de Anime Music", color = Cyan, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text(
                    "Selecciona una carpeta para guardar de forma persistente la biblioteca de música y el token de AudD. " +
                        "Los archivos permanecerán en el dispositivo aunque desinstales la aplicación. " +
                        "Al reinstalar, deberás seleccionar nuevamente esta misma carpeta.",
                    color = Muted, fontSize = 14.sp
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, color = Color(0xFFFF8298), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(onClick = onChoose, colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Bg)) {
                Text("Seleccionar carpeta", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun UnlockTokenDialog(
    error: String?,
    onUnlock: (String) -> Unit,
    onForgotPassword: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = {},
        containerColor = PanelLight,
        title = { Text("Desbloquear token de AudD", color = Cyan, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Text("Se encontró un token cifrado en la carpeta seleccionada. Ingresa tu contraseña de recuperación.", color = Muted)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = password, onValueChange = { password = it },
                    label = { Text("Contraseña de recuperación") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, color = Color(0xFFFF8298), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                Button(onClick = { onUnlock(password) }, enabled = password.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Bg)) {
                    Text("Desbloquear")
                }
                TextButton(onClick = onForgotPassword) {
                    Text("No recuerdo la contraseña", color = Color(0xFFFF8298))
                }
            }
        }
    )
}

@Composable
private fun ResetTokenDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelLight,
        title = { Text("Restablecer token", color = Color(0xFFFF8298), fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "Se eliminará únicamente el token cifrado. La biblioteca se conservará. Después podrás ingresar un nuevo token de AudD y crear otra contraseña de recuperación.",
                color = Muted
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Eliminar token", color = Color(0xFFFF8298)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = Cyan) } }
    )
}

@Composable
private fun DeleteAllDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelLight,
        title = { Text("Eliminar todos los datos", color = Color(0xFFFF8298), fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "Esta acción eliminará permanentemente la biblioteca de música y el token cifrado de AudD guardados en la carpeta compartida. No se puede deshacer.",
                color = Muted
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Eliminar todo", color = Color(0xFFFF8298)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = Cyan) } }
    )
}

@Composable
private fun BottomNavigationBar(selectedTab: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(52.dp)
            .background(Panel.copy(alpha = 0.96f))
            .border(BorderStroke(1.dp, Violet.copy(alpha = 0.45f))),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val entries = listOf("⌂" to "Inicio", "♫" to "Biblioteca", "⚙" to "Ajustes")
        entries.forEachIndexed { index, entry ->
            val selected = selectedTab == index
            Column(
                Modifier.weight(1f).fillMaxHeight().clickable { onSelect(index) }.padding(vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(entry.first, color = if (selected) Cyan else Muted, fontSize = 18.sp, lineHeight = 19.sp)
                Text(entry.second, color = if (selected) Cyan else Muted, fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

// ───────────────────────── Inicio ─────────────────────────

@Composable
private fun HomeScreen(vm: MainViewModel, onMic: () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.home_background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(0.62f)
        )
        Column(
            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Anime Music", style = TextStyle(
                    brush = Brush.linearGradient(listOf(Color.White, Cyan, Violet)),
                    fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic
                ))
                Text("¿Qué canción de anime es?", color = Color(0xFFD8DEFF), fontStyle = FontStyle.Italic, fontSize = 13.sp)
            }
            Spacer(Modifier.weight(0.58f))
            when (val state = vm.state) {
                is UiState.Idle, is UiState.Listening, is UiState.Searching -> HeroButton(state = state, onClick = onMic)
                is UiState.ThemesUnavailable -> ThemesUnavailableCard(state, onRetry = vm::retryThemes, onBack = vm::reset)
                is UiState.NotFound -> MessageCard("No se reconoció la canción", state.msg, vm::reset)
                is UiState.Failure -> MessageCard("No se pudo completar", state.msg, vm::reset)
                is UiState.Result -> Unit
            }
            Spacer(Modifier.weight(0.42f))
            if (vm.state is UiState.Idle) {
                FeaturePanel()
            }
            Spacer(Modifier.height(5.dp))
            EqualizerBars(Modifier.fillMaxWidth().height(20.dp))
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
private fun HeroButton(state: UiState, onClick: () -> Unit) {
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
        Modifier.fillMaxWidth().height(190.dp)
            .drawBehind {
                // Ondas laterales: estáticas en reposo, animadas al escuchar
                val cx = size.width / 2
                val cy = size.height / 2
                val radius = 76.dp.toPx()
                for (side in listOf(-1, 1)) {
                    for (i in 0 until 7) {
                        val base = listOf(0.35f, 0.6f, 0.9f, 0.7f, 0.5f, 0.4f, 0.25f)[i]
                        val k = if (busy) 0.5f + 0.5f * abs(sin(wave + i * 0.9f)) else 1f
                        val bh = 54.dp.toPx() * base * k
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
            Modifier.size(176.dp).scale(if (busy) pulse else 1f).background(
                Brush.radialGradient(listOf(Violet.copy(alpha = 0.40f), Cyan.copy(alpha = 0.10f), Color.Transparent)),
                CircleShape
            )
        )
        Box(
            Modifier.size(148.dp).scale(if (busy) pulse else 1f)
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
                    MicIcon(Modifier.size(58.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Comenzar a\nidentificar",
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 18.sp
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
        Column(Modifier.padding(horizontal = 10.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                "Descubre el nombre de la canción,\nsu artista y el anime donde aparece",
                textAlign = TextAlign.Center,
                fontStyle = FontStyle.Italic,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                color = Color(0xFFE3E8FF)
            )
            Spacer(Modifier.height(7.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Top) {
                FeatureItem("Canción") { Text("♪", color = Color(0xFFB98CFF), fontSize = 27.sp, fontWeight = FontWeight.Bold) }
                FeatureItem("Artista") { Icon(Icons.Filled.Person, null, tint = Color(0xFFFFC857), modifier = Modifier.size(27.dp)) }
                FeatureItem("Anime") { TvIcon(Modifier.size(34.dp)) }
                FeatureItem("Opening /\nEnding") { Icon(Icons.Filled.PlayArrow, null, tint = Pink, modifier = Modifier.size(34.dp)) }
            }
        }
    }
}

@Composable
private fun FeatureItem(label: String, icon: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(64.dp)) {
        Box(Modifier.height(30.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 11.sp, textAlign = TextAlign.Center, lineHeight = 13.sp)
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
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            NeonIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
            }
            Text(
                "Resultado de identificación",
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                textAlign = TextAlign.Center,
                fontStyle = FontStyle.Italic,
                fontWeight = FontWeight.Bold,
                fontSize = 19.sp,
                maxLines = 2,
                lineHeight = 21.sp
            )
            NeonIconButton(onClick = onOpenLibrary) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Biblioteca", tint = Color.White)
            }
        }

        Row(Modifier.fillMaxWidth().heightIn(min = 132.dp).height(IntrinsicSize.Min)) {
            Box(
                Modifier.weight(0.42f).fillMaxHeight()
                    .clip(RoundedCornerShape(18.dp))
                    .border(2.dp, NeonBrush, RoundedCornerShape(18.dp))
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
            Spacer(Modifier.width(11.dp))
            Column(
                Modifier.weight(0.58f).padding(vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                InfoField("CANCIÓN", r.song.title) {
                    Text("♪", color = Color(0xFFB98CFF), fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
                InfoField("ARTISTA", r.song.artist) {
                    Icon(Icons.Filled.Person, null, tint = Color(0xFF7FD0FF), modifier = Modifier.size(21.dp))
                }
                if (main != null) {
                    InfoField("ANIME", main.anime) { TvIcon(Modifier.size(21.dp)) }
                    Column(Modifier.padding(start = 30.dp)) {
                        Text("TIPO", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp)
                        TypePill(main.type, main.sequence)
                    }
                }
            }
        }

        if (main?.artistFallback == true) {
            Surface(
                Modifier.fillMaxWidth(),
                color = Color(0xFF3B2E1C).copy(alpha = 0.92f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Color(0xFFFFC66D).copy(alpha = 0.75f))
            ) {
                Row(
                    Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = null,
                        tint = Color(0xFFFFC66D),
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(9.dp))
                    Column {
                        Text(
                            "Coincidencia con información incompleta",
                            color = Color(0xFFFFD58A),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            "La base de datos de AnimeThemes no contiene el artista de esta canción. " +
                                "Se ha utilizado el artista identificado por AudD y esta es la mejor coincidencia encontrada.",
                            color = Color.White,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        StreamingLinks(songTitle = r.song.title, artist = r.song.artist, animeTitle = main?.anime)

        Surface(
            Modifier.fillMaxWidth(),
            color = Panel.copy(alpha = 0.92f),
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.3.dp, Cyan.copy(alpha = 0.6f))
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null, tint = Mint, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("¡Canción identificada!", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(
                        if (main != null) "Guardada en tu biblioteca"
                        else "No figura como opening o ending en AnimeThemes, por eso no se guardó",
                        color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (others.isNotEmpty()) {
            Surface(
                Modifier.fillMaxWidth(),
                color = Panel.copy(alpha = 0.78f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Violet.copy(alpha = 0.5f))
            ) {
                Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text("Otras apariciones", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Cyan)
                    others.forEach { t ->
                        Text(
                            "• ${t.anime} — ${t.type}${t.sequence?.let { " $it" } ?: ""}",
                            color = Color.White,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Spacer(Modifier.weight(1f, fill = true))
        PrimaryButton("Nueva identificación", icon = Icons.Filled.Refresh, onClick = onBack)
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

@Composable
private fun SettingsScreen(vm: MainViewModel, onToken: () -> Unit, onDeleteAll: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Ajustes", fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, fontStyle = FontStyle.Italic)
        Surface(
            Modifier.fillMaxWidth(),
            color = Panel.copy(alpha = 0.92f),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Cyan.copy(alpha = 0.55f))
        ) {
            Column(Modifier.padding(16.dp)) {
                Text("DURACIÓN DE CAPTURA", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp)
                Spacer(Modifier.height(10.dp))
                ListenTimeSelector(vm.listenOptions, vm.listenSeconds, vm::selectListenSeconds)
                Text("Tiempo durante el que se escuchará el audio para identificar la canción.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            }
        }
        Surface(
            Modifier.fillMaxWidth().clickable(onClick = onToken),
            color = Panel.copy(alpha = 0.92f),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, Violet.copy(alpha = 0.55f))
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("TOKEN DE AUDD", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text(if (vm.token.isBlank()) "No configurado" else "Configurado", color = Muted, fontSize = 13.sp)
                }
                Text("Editar", color = Cyan, fontWeight = FontWeight.Bold)
            }
        }
        OutlinedButton(
            onClick = onDeleteAll,
            modifier = Modifier.fillMaxWidth(),
            border = BorderStroke(1.dp, Color(0xFFFF8298)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF8298))
        ) {
            Icon(Icons.Filled.Delete, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Eliminar todos los datos")
        }
    }
}

// ───────────────────────── Biblioteca ─────────────────────────

@Composable
private fun LibraryScreen(vm: MainViewModel, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            NeonIconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver", tint = Color.White)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Mi biblioteca", fontStyle = FontStyle.Italic, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                Text("${vm.library.size} temas guardados", color = Muted, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(16.dp))

        if (vm.library.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(
                        painter = painterResource(R.drawable.mascot),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(120.dp).clip(RoundedCornerShape(32.dp)).border(2.dp, NeonBrush, RoundedCornerShape(32.dp))
                    )
                    Spacer(Modifier.height(14.dp))
                    Text("Tu biblioteca está vacía", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text(
                        "Las canciones que identifiques aparecerán aquí.",
                        color = Muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(vm.library, key = { it.key }) { e ->
                    Surface(
                        color = Panel.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, Violet.copy(alpha = 0.5f))
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            var expanded by remember(e.key) { mutableStateOf(false) }
                            SongRow(
                                thumbnail = e.thumbnail, title = e.songTitle,
                                line2 = e.artist, line3 = e.anime,
                                type = e.type, sequence = e.sequence,
                                onDelete = { vm.removeFromLibrary(e) }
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
                                StreamingLinks(songTitle = e.songTitle, artist = e.artist, animeTitle = e.anime)
                            }
                        }
                    }
                }
            }
        }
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
    line3: String? = null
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
    // La búsqueda inteligente genera alternativas internamente; se usa primero la consulta más precisa.
    val query = remember(songTitle, artist, animeTitle) {
        StreamingSearch.buildVariants(songTitle, artist, animeTitle).firstOrNull()?.query
            ?: listOf(songTitle, artist, animeTitle.orEmpty()).filter { it.isNotBlank() }.joinToString(" ")
    }

    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(PanelLight.copy(alpha = 0.75f))
            .border(1.dp, Cyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text("BUSCAR CANCIÓN EN", color = Cyan, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.sp)
        Text(query, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StreamingButton(name = "YouTube", modifier = Modifier.weight(1f)) {
                openStreamingSearch(context, "YouTube", query)
            }
            StreamingButton(name = "Spotify", modifier = Modifier.weight(1f)) {
                openStreamingSearch(context, "Spotify", query)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StreamingButton(name = "Apple Music", modifier = Modifier.weight(1f)) {
                openStreamingSearch(context, "Apple Music", query)
            }
            StreamingButton(name = "Tidal", modifier = Modifier.weight(1f)) {
                openStreamingSearch(context, "Tidal", query)
            }
        }
    }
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
private fun WelcomeDialog(
    onHaveToken: () -> Unit,
    onRequestToken: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = PanelLight,
        title = {
            Text(
                "¡Bienvenido a Anime Music!",
                color = Cyan,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                "Para identificar canciones necesitas contar con un token de AudD. " +
                    "Si todavía no tienes uno, puedes solicitarlo en la página oficial. " +
                    "El token se guarda únicamente en este teléfono.",
                color = Muted,
                fontSize = 14.sp
            )
        },
        confirmButton = {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onHaveToken,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, Cyan),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Cyan)
                ) {
                    Text("Ya lo Tengo", maxLines = 1)
                }
                Button(
                    onClick = onRequestToken,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Cyan,
                        contentColor = Bg
                    )
                ) {
                    Text("Solicitar", maxLines = 1, fontWeight = FontWeight.Bold)
                }
            }
        }
    )
}

@Composable
private fun TokenDialog(
    current: String,
    error: String?,
    onSave: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember { mutableStateOf(current) }
    var recoveryPassword by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelLight,
        title = { Text("Token de AudD") },
        text = {
            Column {
                Text(
                    "Ingresa tu token de AudD. Crea una contraseña de recuperación de al menos 8 caracteres: se utilizará para cifrarlo y deberás recordarla para restaurarlo después de reinstalar la app.",
                    color = Muted, fontSize = 13.sp
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = draft, onValueChange = { draft = it },
                    label = { Text("Token de AudD") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = recoveryPassword, onValueChange = { recoveryPassword = it },
                    label = { Text("Contraseña de recuperación") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(error, color = Color(0xFFFF8298), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(draft, recoveryPassword) },
                enabled = draft.isNotBlank() && recoveryPassword.length >= 8
            ) { Text("Guardar", color = Cyan) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar", color = Muted) } }
    )
}
