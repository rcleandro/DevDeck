package com.leandro.devdeck

import android.Manifest
import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.SharedPreferences
import android.content.Intent
import android.net.Uri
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.res.painterResource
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
    private val canChangeLanguage = mutableStateOf(false)
    private val canReadLogs = mutableStateOf(false)
    // A links JSON opened or shared with DevDeck, waiting for the links tab to ask what to do with it.
    private val incomingJson = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // Only on first creation: after a rotation the same file would be offered again.
        if (savedInstanceState == null) handleIncoming(intent)
        setContent { DeckTheme { DeckScreen(rememberDeckLayout(this@MainActivity), canWrite.value, canChangeLanguage.value, canReadLogs.value, incomingJson.value) { incomingJson.value = null } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncoming(intent)
    }

    private fun handleIncoming(intent: Intent?) {
        val text = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data?.let { Links.read(this, it) }
            Intent.ACTION_SEND -> {
                @Suppress("DEPRECATION")
                val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                stream?.let { Links.read(this, it) } ?: intent.getStringExtra(Intent.EXTRA_TEXT)
            }
            else -> return
        }
        // Empty instead of null so an unreadable file still reaches the tab and gets an error message.
        incomingJson.value = text.orEmpty()
    }

    override fun onResume() {
        super.onResume()
        canWrite.value = Proxy.canWrite(this)
        canChangeLanguage.value = Build.VERSION.SDK_INT >= 33 && AppLocales.canChange(this)
        canReadLogs.value = Logcat.canRead(this)
        // Restarts the watchdog when it could not start from the background (tile, boot).
        Proxy.sync(this)
    }
}

private val presets = listOf("Charles" to 8888, "Proxyman" to 9090, "mitmproxy" to 8080)

private val timers = listOf(0 to "Nunca", 15 to "15m", 30 to "30m", 60 to "1h", 120 to "2h")

private data class Probe(val ok: Boolean, val ms: Long)

private enum class Tab(val label: String, val subtitle: String, val icon: Int) {
    Proxy("Proxy", "Proxy HTTP global", R.drawable.ic_nav_proxy),
    System("Sistema", "Configurações do sistema", R.drawable.ic_nav_system),
    Language("Idioma", "Idioma por app", R.drawable.ic_nav_language),
    Links("Links", "Deep links", R.drawable.ic_nav_links),
    Logcat("Logcat", "Logs do aparelho", R.drawable.ic_nav_logcat),
}

// Per-app language needs Android 13.
private val tabs = Tab.entries.filter { it != Tab.Language || Build.VERSION.SDK_INT >= 33 }

@Composable
private fun DeckScreen(
    layout: DeckLayout,
    canWrite: Boolean,
    canChangeLanguage: Boolean,
    canReadLogs: Boolean,
    incomingJson: String?,
    onIncomingHandled: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(Tab.Proxy) }
    LaunchedEffect(incomingJson) { if (incomingJson != null) tab = Tab.Links }
    val density = LocalDensity.current
    var contentLeft by remember { mutableStateOf(0.dp) }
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
        Row(Modifier.fillMaxSize()) {
            if (layout.rail) {
                PillNavRail(
                    selected = tab,
                    onSelect = { tab = it },
                    compact = layout.shortHeight,
                    modifier = Modifier
                        .fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)),
                )
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    // A side navigation bar or display cutout in landscape.
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                    .onGloballyPositioned { contentLeft = with(density) { it.positionInWindow().x.toDp() } },
            ) {
                AnimatedContent(tab, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) }, label = "tab") { page ->
                    Page(page, layout, contentLeft, canWrite, canChangeLanguage, canReadLogs, incomingJson, onIncomingHandled)
                }
                if (!layout.rail) {
                    // Content fades out under the floating bar instead of showing around it.
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(140.dp)
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Palette.BgEnd, Palette.BgEnd))),
                    )
                    PillNavBar(
                        selected = tab,
                        onSelect = { tab = it },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Page(
    page: Tab,
    layout: DeckLayout,
    contentLeft: Dp,
    canWrite: Boolean,
    canChangeLanguage: Boolean,
    canReadLogs: Boolean,
    incomingJson: String?,
    onIncomingHandled: () -> Unit,
) {
    val packageName = LocalContext.current.packageName
    val missing = listOfNotNull(
        Manifest.permission.WRITE_SECURE_SETTINGS.takeUnless { canWrite },
        Manifest.permission.CHANGE_CONFIGURATION.takeIf { page == Tab.Language && !canChangeLanguage },
        Manifest.permission.READ_LOGS.takeIf { page == Tab.Logcat && !canReadLogs },
    )
    val header: @Composable () -> Unit = {
        PageHeader(page)
        if (missing.isNotEmpty()) PermissionCard(packageName, missing)
    }
    // Room for the floating bottom bar, or just the gesture area beside a rail.
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + if (layout.rail) 16.dp else 112.dp
    val panes = layout.panes(contentLeft)

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // One column never grows past a readable width; the system tab's two columns may.
        val maxContent = if (page == Tab.System && layout.twoPane) 1100.dp else 720.dp
        val side = maxOf(20.dp, (maxWidth - maxContent) / 2)
        when {
            page == Tab.Proxy && panes != Panes.Stacked -> ProxyPage(canWrite, panes, header, bottom)
            page == Tab.Logcat -> {
                if (panes is Panes.Tabletop) {
                    LogcatPage(canReadLogs, Modifier.fillMaxSize().padding(horizontal = side), panes, bottom)
                } else {
                    // Not a scrolling page: the log list fills the space left and scrolls on its own.
                    Column(
                        Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .imePadding()
                            .padding(start = side, end = side, top = 16.dp, bottom = bottom - 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        header()
                        LogcatPage(canReadLogs, Modifier.weight(1f))
                    }
                }
            }
            else -> {
                val language = if (page == Tab.Language && Build.VERSION.SDK_INT >= 33) rememberLanguageState() else null
                // Lazy: the language tab lists every installed app.
                LazyColumn(
                    Modifier
                        .fillMaxSize()
                        // Outside the list: content must not slide under the status bar; it may under the gesture bar.
                        .statusBarsPadding()
                        .imePadding(),
                    contentPadding = PaddingValues(start = side, end = side, top = 16.dp, bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(if (language != null) 6.dp else 16.dp),
                ) {
                    item { PageHeader(page) }
                    if (missing.isNotEmpty()) item { PermissionCard(packageName, missing) }
                    when (page) {
                        Tab.Proxy -> item { ProxyPage(canWrite) }
                        Tab.System -> item {
                            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                // Columns split on the hinge when there is one: the gap sits right over it.
                                val split = panes as? Panes.SideBySide
                                SystemSection(
                                    canWrite,
                                    twoColumns = layout.twoPane,
                                    firstWidth = split?.heroWidth?.let { it - side - maxOf(16.dp, split.gap) / 2 },
                                    gap = maxOf(16.dp, split?.gap ?: 0.dp),
                                )
                                AddTileButton(PrivateDnsTileService::class.java, R.string.tile_dns_label, R.drawable.ic_dns)
                            }
                        }
                        Tab.Language -> language?.let { languageItems(it) }
                        Tab.Links -> item { LinksPage(incomingJson, onIncomingHandled) }
                        Tab.Logcat -> Unit
                    }
                }
                if (language != null) LanguageSheet(language, canChangeLanguage)
            }
        }
    }
}

@Composable
private fun PageHeader(page: Tab) {
    Column {
        Text("DevDeck", fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp, color = Palette.Text)
        Text(page.subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.Muted)
    }
}

/** Unselected items are bare icons; the selected one grows into a pill with its label. */
@Composable
private fun PillNavBar(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(Palette.Card)
            .border(1.dp, Palette.Stroke, CircleShape)
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val active = tab == selected
            val background by animateColorAsState(if (active) Palette.Indigo else Color.Transparent, label = "pill")
            val tint by animateColorAsState(if (active) Color.White else Palette.Muted, label = "tint")
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(background)
                    .clickable {
                        if (!active) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(tab)
                    }
                    .animateContentSize(spring(dampingRatio = 0.75f, stiffness = 500f))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.Icon(painterResource(tab.icon), contentDescription = tab.label, tint = tint, modifier = Modifier.size(24.dp))
                if (active) {
                    Spacer(Modifier.width(10.dp))
                    Text(tab.label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

/**
 * The bar's pills stacked on the side, for wide or short windows. [compact]: too little height for five labelled
 * items, so only the selected one shows its label (an M3 rail option).
 */
@Composable
private fun PillNavRail(selected: Tab, onSelect: (Tab) -> Unit, compact: Boolean, modifier: Modifier = Modifier) {
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(40.dp)
    Column(
        modifier
            .padding(start = 12.dp, top = if (compact) 8.dp else 12.dp, bottom = if (compact) 8.dp else 12.dp)
            .width(84.dp)
            .clip(shape)
            .background(Palette.Card)
            .border(1.dp, Palette.Stroke, shape)
            .verticalScroll(rememberScrollState())
            .padding(vertical = if (compact) 8.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        tabs.forEach { tab ->
            val active = tab == selected
            val background by animateColorAsState(if (active) Palette.Indigo else Color.Transparent, label = "pill")
            val tint by animateColorAsState(if (active) Color.White else Palette.Muted, label = "tint")
            Column(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        if (!active) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        onSelect(tab)
                    }
                    .padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .clip(CircleShape)
                        .background(background)
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                ) {
                    androidx.compose.material3.Icon(painterResource(tab.icon), contentDescription = tab.label, tint = tint, modifier = Modifier.size(24.dp))
                }
                if (active || !compact) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tab.label,
                        color = if (active) Palette.Text else Palette.Muted,
                        fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun AddTileButton(service: Class<*>, label: Int, icon: Int) {
    if (Build.VERSION.SDK_INT < 33) return
    val context = LocalContext.current
    // Follows the tile's own added/removed callbacks, which may arrive while this screen is open.
    var added by remember { mutableStateOf(Tiles.isAdded(context, service)) }
    DisposableEffect(service) {
        val prefs = Tiles.prefs(context)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == service.name) added = Tiles.isAdded(context, service)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    if (added) return
    FilledTonalButton(
        onClick = {
            context.getSystemService(StatusBarManager::class.java).requestAddTileService(
                ComponentName(context, service),
                context.getString(label),
                Icon.createWithResource(context, icon),
                context.mainExecutor,
            ) { result ->
                if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                    result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                ) Tiles.setAdded(context, service, true)
            }
        },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) { Text("Adicionar bloco \"${context.getString(label)}\"") }
}

@Composable
private fun ProxyPage(canWrite: Boolean, panes: Panes = Panes.Stacked, header: @Composable () -> Unit = {}, bottom: Dp = 0.dp) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    // The tile and the notification change the setting too, so the screen follows the setting, not its own state.
    val current = rememberGlobalSetting(Settings.Global.HTTP_PROXY) { Proxy.current(context) }

    val localIp = remember { Proxy.localIp(context) }
    var host by remember {
        // No host saved yet: start from this device's subnet, the Mac is on the same one.
        val saved = Prefs.host(context).ifBlank { localIp?.substringBeforeLast('.')?.plus('.').orEmpty() }
        mutableStateOf(TextFieldValue(saved, TextRange(saved.length)))
    }
    var port by rememberSaveable { mutableStateOf(Prefs.port(context).toString()) }
    var autoOff by rememberSaveable { mutableStateOf(Prefs.autoOff(context)) }
    var timer by rememberSaveable { mutableStateOf(Prefs.timerMinutes(context)) }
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

    val hero: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            PowerOrb(on = on, enabled = canWrite && (on || valid), onClick = ::toggle)
            StatusPill(on)
            Spacer(Modifier.height(8.dp))
            Text(
                current ?: if (valid) address else "Defina o endereço do proxy",
                fontFamily = FontFamily.Monospace,
                fontSize = 16.sp,
                color = if (on) Palette.Text else Palette.Muted,
            )
            // Keyed on the setting: turning the proxy on (here, tile or notification) starts a new countdown.
            val offAt = remember(current, timer) { Prefs.offAt(context) }
            if (on && offAt > 0) {
                Text(Proxy.offAtText(context).orEmpty().replaceFirstChar(Char::uppercaseChar), color = Palette.Amber, style = MaterialTheme.typography.bodySmall)
            }
            AnimatedVisibility(on && valid && current != address) {
                TextButton(onClick = { Proxy.enable(context) }) { Text("Aplicar $address") }
            }
        }
    }

    val settings: @Composable () -> Unit = {
        Section("Destino") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text("IP do proxy") },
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
                        "Confira se o proxy está aberto no computador",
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
            SettingRow("Desligar automaticamente", "Desliga o proxy quando ele para de responder") {
                Switch(checked = autoOff, onCheckedChange = {
                    autoOff = it
                    Prefs.setAutoOff(context, it)
                    Proxy.sync(context)
                })
            }
            Column {
                Text("Desligar após", color = Palette.Text, style = MaterialTheme.typography.bodyLarge)
                Text("Conta a partir de quando o proxy liga", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                timers.forEachIndexed { index, (minutes, label) ->
                    SegmentedButton(
                        selected = timer == minutes,
                        onClick = {
                            timer = minutes
                            Prefs.setTimerMinutes(context, minutes)
                            // Changing it mid-session restarts the countdown from now.
                            if (on) {
                                Prefs.restartTimer(context)
                                Proxy.sync(context)
                            }
                        },
                        shape = SegmentedButtonDefaults.itemShape(index, timers.size),
                        icon = {},
                    ) { Text(label, maxLines = 1, fontSize = 13.sp) }
                }
            }
        }

        AddTileButton(ProxyTileService::class.java, R.string.tile_label, R.drawable.ic_tile)
    }

    when (panes) {
        Panes.Stacked -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            hero()
            settings()
        }
        is Panes.SideBySide -> Row(Modifier.fillMaxSize()) {
            Box(
                (if (panes.heroWidth != null) Modifier.width(panes.heroWidth) else Modifier.weight(1f))
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .padding(bottom = bottom),
                contentAlignment = Alignment.Center,
            ) { hero() }
            Spacer(Modifier.width(panes.gap))
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .statusBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                header()
                settings()
            }
        }
        is Panes.Tabletop -> Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(panes.heroHeight)
                    .statusBarsPadding(),
                contentAlignment = Alignment.Center,
            ) { hero() }
            Spacer(Modifier.height(panes.gap))
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                // Same readable width as the one-column pages; a tabletop half can be very wide.
                Column(
                    Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxHeight()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    header()
                    settings()
                }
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
private fun PermissionCard(packageName: String, permissions: List<String>) {
    val context = LocalContext.current
    val command = permissions.joinToString("\n") { "adb shell pm grant $packageName $it" }
    Section("Permissão necessária", accent = Palette.Amber) {
        Text(
            "Uma única vez, com o aparelho conectado ao computador:",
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
fun Section(title: String, accent: Color = Palette.Muted, content: @Composable ColumnScope.() -> Unit) {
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

@Composable
private fun SystemSection(canWrite: Boolean, twoColumns: Boolean = false, firstWidth: Dp? = null, gap: Dp = 16.dp) {
    val context = LocalContext.current

    @Composable
    fun ToggleRow(toggle: Toggle, blockedReason: String? = null) {
        val on = rememberSetting(toggle.uri) { toggle.isOn(context) }
        SettingRow(toggle.title, blockedReason ?: toggle.description, if (blockedReason != null) Palette.Amber else Palette.Muted) {
            Switch(checked = on, enabled = canWrite && blockedReason == null, onCheckedChange = { toggle.set(context, it) })
        }
    }

    // adb, wireless included, is switched off together with developer options.
    val developerOptions = rememberGlobalSetting(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) {
        Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
    }

    val first: @Composable () -> Unit = {
        Section("Rede") {
            // Unset means the system default, "Automático".
            val mode = rememberGlobalSetting(Toggles.privateDns.key) {
                Settings.Global.getString(context.contentResolver, Toggles.privateDns.key) ?: "opportunistic"
            }
            val provider = remember { Toggles.privateDnsProvider(context) }
            val modes = listOfNotNull("Desativado" to "off", "Automático" to "opportunistic", provider?.let { "Provedor" to "hostname" })
            Column {
                Text(Toggles.privateDns.title, color = Palette.Text, style = MaterialTheme.typography.bodyLarge)
                Text(
                    Toggles.privateDns.description + (provider?.let { ". Provedor: $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Muted,
                )
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { index, (label, value) ->
                    SegmentedButton(
                        selected = mode == value,
                        onClick = { Toggles.setPrivateDnsMode(context, value) },
                        enabled = canWrite,
                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                    ) { Text(label) }
                }
            }
        }
        Section("Data e hora") { ToggleRow(Toggles.autoTime) }
        Section("Depuração") {
            val blocked = "Requer opções do desenvolvedor".takeUnless { developerOptions }
            ToggleRow(Toggles.adbUsb, blocked)
            ToggleRow(Toggles.adbWifi, blocked)
            ToggleRow(Toggles.stayAwake)
        }
        Section("Tela") {
            // Each key observed on its own: the mode comes from both.
            val resolver = context.contentResolver
            val auto = rememberSetting(Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION)) {
                Settings.System.getInt(resolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 1
            }
            val userRotation = rememberSetting(Settings.System.getUriFor(Settings.System.USER_ROTATION)) {
                Settings.System.getInt(resolver, Settings.System.USER_ROTATION, 0)
            }
            val rotation = if (auto) Toggles.ROTATION_AUTO else userRotation
            Text("Rotação", color = Palette.Text, style = MaterialTheme.typography.bodyLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                Toggles.rotations.forEachIndexed { index, (value, label) ->
                    SegmentedButton(
                        selected = rotation == value,
                        onClick = { Toggles.setRotation(context, value) },
                        enabled = canWrite,
                        shape = SegmentedButtonDefaults.itemShape(index, Toggles.rotations.size),
                    ) { Text(label, maxLines = 1) }
                }
            }
        }
    }
    val second: @Composable () -> Unit = {
        Section("Acessibilidade") {
            ToggleRow(Toggles.highTextContrast)
            ToggleRow(Toggles.colorInversion)
            val scale = rememberSetting(Settings.System.getUriFor(Settings.System.FONT_SCALE)) { Toggles.fontScale(context) }
            Column {
                Text("Tamanho da fonte", color = Palette.Text, style = MaterialTheme.typography.bodyLarge)
                Text("Texto em todo o aparelho", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
            }
            ScaleButtons(Toggles.fontScales, scale, canWrite) { Toggles.setFontScale(context, it) }
        }
        Section("Animações") {
            val scale = rememberGlobalSetting(Settings.Global.ANIMATOR_DURATION_SCALE) { Toggles.animationScale(context) }
            Text("Janelas, transições e animadores", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
            ScaleButtons(Toggles.animationScales, scale, canWrite) { Toggles.setAnimationScale(context, it) }
        }
        Section("Atalhos") {
            listOf(
                "Opções do desenvolvedor" to Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
                "Wi-Fi" to Settings.ACTION_WIFI_SETTINGS,
                "Data e hora" to Settings.ACTION_DATE_SETTINGS,
                "Idioma do sistema" to Settings.ACTION_LOCALE_SETTINGS,
                "Acessibilidade" to Settings.ACTION_ACCESSIBILITY_SETTINGS,
                "Exibição (tema escuro)" to Settings.ACTION_DISPLAY_SETTINGS,
            ).forEach { (label, action) ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { context.startActivity(Intent(action)) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, color = Palette.Text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text("›", color = Palette.Muted, fontSize = 22.sp)
                }
            }
        }
    }
    if (twoColumns) {
        Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Top) {
            Column(
                if (firstWidth != null) Modifier.width(firstWidth) else Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) { first() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { second() }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            first()
            second()
        }
    }
}

@Composable
private fun ScaleButtons(options: List<Float>, selected: Float, enabled: Boolean, onSelect: (Float) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = selected == option,
                onClick = { onSelect(option) },
                enabled = enabled,
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(option.toString().removeSuffix(".0").replace('.', ',') + "x") }
        }
    }
}

@Composable
fun SettingRow(
    title: String,
    description: String,
    descriptionColor: Color = Palette.Muted,
    trailing: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Palette.Text, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = descriptionColor)
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
private fun <T> rememberGlobalSetting(key: String, read: () -> T): T = rememberSetting(Settings.Global.getUriFor(key), read)

/** Reads a setting and follows its changes, wherever they come from (tile, notification, adb). */
@Composable
private fun <T> rememberSetting(uri: android.net.Uri, read: () -> T): T {
    val context = LocalContext.current
    var value by remember(uri) { mutableStateOf(read()) }
    DisposableEffect(uri) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                value = read()
            }
        }
        context.contentResolver.registerContentObserver(uri, false, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return value
}
