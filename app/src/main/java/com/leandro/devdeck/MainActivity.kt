package com.leandro.devdeck

import android.Manifest
import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.system.measureTimeMillis

class MainActivity : ComponentActivity() {
    // Refreshed on resume: the permission is granted from the Mac while the app is open.
    private val canWrite = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent { DeckTheme { DeckScreen(canWrite.value) } }
    }

    override fun onResume() {
        super.onResume()
        canWrite.value = Proxy.canWrite(this)
        // Restarts the watchdog when it could not start from the background (tile, boot).
        Proxy.sync(this)
    }
}

private val presets = listOf("Charles" to 8888, "Proxyman" to 9090, "mitmproxy" to 8080)

private data class Probe(val ok: Boolean, val ms: Long)

@Composable
private fun DeckScreen(canWrite: Boolean) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    // The tile and the notification change the setting too, so the screen follows the setting, not its own state.
    var current by remember { mutableStateOf(Proxy.current(context)) }
    DisposableEffect(Unit) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                current = Proxy.current(context)
            }
        }
        context.contentResolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.HTTP_PROXY), false, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }

    val localIp = remember { Proxy.localIp(context) }
    var host by remember {
        // No host saved yet: start from this device's subnet, the Mac is on the same one.
        val saved = Prefs.host(context).ifBlank { localIp?.substringBeforeLast('.')?.plus('.').orEmpty() }
        mutableStateOf(TextFieldValue(saved, TextRange(saved.length)))
    }
    var port by rememberSaveable { mutableStateOf(Prefs.port(context).toString()) }
    var autoOff by rememberSaveable { mutableStateOf(Prefs.autoOff(context)) }
    var probe by remember { mutableStateOf<Probe?>(null) }
    var probing by remember { mutableStateOf(false) }

    val hostText = host.text.trim()
    val portNumber = port.toIntOrNull()?.takeIf { it in 1..65535 }
    val valid = hostText.isNotEmpty() && !hostText.endsWith('.') && portNumber != null
    val address = "$hostText:$port"
    val on = current != null

    LaunchedEffect(hostText, portNumber) {
        probe = null
        if (valid) Prefs.save(context, hostText, portNumber)
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) Proxy.sync(context)
    }

    fun toggle() {
        if (on) {
            Proxy.disable(context)
            haptics.performHapticFeedback(HapticFeedbackType.ToggleOff)
        } else {
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            Proxy.enable(context)
            haptics.performHapticFeedback(HapticFeedbackType.ToggleOn)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Palette.Bg, Palette.BgEnd)))
            .drawBehind {
                drawCircle(
                    Brush.radialGradient(listOf(Palette.Violet.copy(alpha = 0.22f), Color.Transparent), Offset.Zero, size.width),
                    size.width, Offset.Zero,
                )
            },
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column {
                Text("DevDeck", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, color = Palette.Text)
                Text("Proxy HTTP global", style = MaterialTheme.typography.bodyMedium, color = Palette.Muted)
            }

            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                PowerOrb(on = on, enabled = canWrite && (on || valid), onClick = ::toggle)
                StatusPill(on)
                Spacer(Modifier.height(8.dp))
                Text(
                    current ?: if (valid) address else "Defina o endereço abaixo",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 16.sp,
                    color = if (on) Palette.Text else Palette.Muted,
                )
                AnimatedVisibility(on && valid && current != address) {
                    TextButton(onClick = { Proxy.enable(context) }) { Text("Aplicar $address") }
                }
            }

            if (!canWrite) PermissionCard(context.packageName)

            Section("Destino") {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("IP do Mac") },
                        placeholder = { Text("192.168.0.10") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter(Char::isDigit).take(5) },
                        label = { Text("Porta") },
                        singleLine = true,
                        isError = port.isNotEmpty() && portNumber == null,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.width(104.dp),
                    )
                }
                if (localIp != null) {
                    Text("Este aparelho: $localIp", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { (name, preset) ->
                        FilterChip(
                            selected = portNumber == preset,
                            onClick = { port = preset.toString() },
                            label = { Text(name) },
                            shape = RoundedCornerShape(10.dp),
                        )
                    }
                }
            }

            Section("Conexão") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val result = probe
                        val (dot, text) = when {
                            probing -> Palette.Amber to "Testando…"
                            result == null -> Palette.Muted to "Não testado"
                            result.ok -> Palette.Green to "Respondendo em ${result.ms} ms"
                            else -> Palette.Red to "Sem resposta"
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
                            Spacer(Modifier.width(10.dp))
                            Text(text, color = Palette.Text, style = MaterialTheme.typography.bodyLarge)
                        }
                        Text(
                            "Confira se o Charles está aberto no Mac",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.Muted,
                            modifier = Modifier.padding(start = 20.dp, top = 2.dp),
                        )
                    }
                    OutlinedButton(
                        enabled = valid && !probing,
                        onClick = {
                            probing = true
                            scope.launch {
                                var ok = false
                                val ms = withContext(Dispatchers.IO) {
                                    measureTimeMillis { ok = Proxy.reachable(hostText, portNumber!!) }
                                }
                                probe = Probe(ok, ms)
                                probing = false
                            }
                        },
                    ) { Text("Testar") }
                }
            }

            Section("Proteção") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Desligar automaticamente", color = Palette.Text, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Ao trocar de rede, desliga o proxy se ele não responder",
                            style = MaterialTheme.typography.bodySmall,
                            color = Palette.Muted,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(checked = autoOff, onCheckedChange = {
                        autoOff = it
                        Prefs.setAutoOff(context, it)
                        Proxy.sync(context)
                    })
                }
            }

            if (Build.VERSION.SDK_INT >= 33) {
                FilledTonalButton(
                    onClick = {
                        context.getSystemService(StatusBarManager::class.java).requestAddTileService(
                            ComponentName(context, ProxyTileService::class.java),
                            context.getString(R.string.tile_label),
                            Icon.createWithResource(context, R.drawable.ic_tile),
                            context.mainExecutor,
                        ) {}
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) { Text("Adicionar bloco às Configurações rápidas") }
            }
        }
    }
}

@Composable
private fun PowerOrb(on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = 0.5f), label = "scale")
    val progress by animateFloatAsState(if (on) 1f else 0f, tween(700), label = "progress")
    val transition = rememberInfiniteTransition(label = "orb")
    val spin by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "spin")
    val pulse by transition.animateFloat(0.75f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "pulse")

    Box(
        Modifier
            .size(260.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled || on) 1f else 0.5f
            }
            .clip(CircleShape)
            .clickable(interaction, indication = null, enabled = enabled, onClick = onClick),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2
            val ring = r * 0.6f
            val stroke = 10.dp.toPx()

            drawCircle(Brush.radialGradient(listOf(Palette.Cyan.copy(alpha = 0.4f * progress * pulse), Color.Transparent), center, r), r)
            drawCircle(Color.White.copy(alpha = 0.07f), ring, style = Stroke(stroke))
            rotate(spin) {
                drawCircle(
                    Brush.sweepGradient(listOf(Palette.Cyan, Palette.Violet, Palette.Cyan), center),
                    ring, alpha = progress, style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            drawCircle(Brush.linearGradient(listOf(Color(0xFF1D2547), Color(0xFF121933))), ring - stroke)

            // Power glyph: an arc open at the top plus a vertical bar through the gap.
            val glyph = lerp(Palette.Muted, Color.White, progress)
            val gr = r * 0.2f
            val gStroke = 7.dp.toPx()
            drawArc(
                glyph, startAngle = -60f, sweepAngle = 300f, useCenter = false,
                topLeft = center - Offset(gr, gr), size = Size(gr * 2, gr * 2),
                style = Stroke(gStroke, cap = StrokeCap.Round),
            )
            drawLine(glyph, center - Offset(0f, gr * 1.3f), center - Offset(0f, gr * 0.25f), gStroke, StrokeCap.Round)
        }
    }
}

@Composable
private fun StatusPill(on: Boolean) {
    val color by animateColorAsState(if (on) Palette.Green else Palette.Muted, label = "pill")
    Row(
        Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        Text(if (on) "ATIVO" else "DESLIGADO", color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
    }
}

@Composable
private fun PermissionCard(packageName: String) {
    val context = LocalContext.current
    val command = "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS"
    Section("Permissão necessária", accent = Palette.Amber) {
        Text(
            "Uma única vez, com o aparelho conectado ao Mac:",
            color = Palette.Text,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            command,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            color = Palette.Amber,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.35f))
                .padding(12.dp),
        )
        Button(
            onClick = {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("adb", command))
            },
            shape = RoundedCornerShape(14.dp),
        ) { Text("Copiar comando") }
    }
}

@Composable
private fun Section(title: String, accent: Color = Palette.Muted, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.Card.copy(alpha = 0.85f))
            .border(1.dp, if (accent == Palette.Muted) Palette.Stroke else accent.copy(alpha = 0.35f), shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(title.uppercase(), color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        content()
    }
}
