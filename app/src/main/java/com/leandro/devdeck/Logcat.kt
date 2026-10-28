package com.leandro.devdeck

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

data class LogLine(val level: Char, val text: String)

object Logcat {
    const val PERMISSION = android.Manifest.permission.READ_LOGS
    const val MAX_LINES = 3000
    val levels = listOf('V', 'D', 'I', 'W', 'E')

    // threadtime: "10-27 21:23:40.104  2193  2205 D Tag: message"
    private val threadtime = Regex("""^\S+\s+\S+\s+\d+\s+\d+\s+([VDIWEF])\s""")

    fun canRead(context: Context) = context.checkSelfPermission(PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun parse(line: String) = LogLine(threadtime.find(line)?.groupValues?.get(1)?.first() ?: ' ', line)

    /** The last 500 lines, then follows. `--uid` keeps an app's logs across restarts, unlike `--pid`. */
    fun command(uid: Int?, level: Char) = buildList {
        addAll(listOf("logcat", "-v", "threadtime", "-T", "500"))
        uid?.let { add("--uid=$it") }
        add("*:$level")
    }

    /** Streams `logcat` into [onBatch] until the coroutine is cancelled, batching so the UI is not recomposed per line. */
    suspend fun stream(uid: Int?, level: Char, onBatch: suspend (List<LogLine>) -> Unit) = withContext(Dispatchers.IO) {
        val process = ProcessBuilder(command(uid, level)).redirectErrorStream(true).start()
        // readLine() blocks and ignores cancellation: killing the process closes the stream and ends the loop.
        currentCoroutineContext().job.invokeOnCompletion { process.destroy() }
        val reader = process.inputStream.bufferedReader()
        val batch = ArrayList<LogLine>()
        while (true) {
            val line = reader.readLine() ?: break
            batch += parse(line)
            if (!reader.ready() || batch.size >= 200) {
                onBatch(batch.toList())
                batch.clear()
            }
        }
    }

    fun color(level: Char) = when (level) {
        'E', 'F' -> Palette.Red
        'W' -> Palette.Amber
        'I' -> Palette.Text
        'D' -> Color(0xFFB4BCD6)
        else -> Palette.Muted
    }
}

/** [tabletop]: the log list goes above the hinge and the controls below it; [bottom] is the room under the controls. */
@Composable
fun LogcatPage(canRead: Boolean, modifier: Modifier = Modifier, tabletop: Panes.Tabletop? = null, bottom: Dp = 0.dp) {
    val context = LocalContext.current
    val lines = remember { mutableStateListOf<LogLine>() }
    var app by remember { mutableStateOf<App?>(null) } // null: every app
    var level by remember { mutableStateOf('D') }
    var query by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(true) }
    var picking by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val shown = if (query.isBlank()) lines else lines.filter { it.text.contains(query, ignoreCase = true) }

    // Restarted whenever a filter changes; the 500 recent lines replace what was shown.
    LaunchedEffect(canRead, app, level, running) {
        if (!canRead || !running) return@LaunchedEffect
        lines.clear()
        val uid = app?.let { runCatching { context.packageManager.getApplicationInfo(it.packageName, 0).uid }.getOrNull() }
        Logcat.stream(uid, level) { batch ->
            withContext(Dispatchers.Main) {
                lines.addAll(batch)
                if (lines.size > Logcat.MAX_LINES) lines.removeRange(0, lines.size - Logcat.MAX_LINES)
            }
        }
    }
    // Follows the tail while running; pausing is how to stop and read.
    LaunchedEffect(shown.size, running) {
        if (running && shown.isNotEmpty()) listState.scrollToItem(shown.lastIndex)
    }

    val controls: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = app != null,
                onClick = { picking = true },
                label = { Text(app?.label ?: "Todos os apps", maxLines = 1) },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = { running = !running }, shape = RoundedCornerShape(10.dp)) {
                Text(if (running) "Pausar" else "Retomar")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Logcat.levels.forEach { option ->
                FilterChip(
                    selected = level == option,
                    onClick = { level = option },
                    label = { Text(option.toString(), color = Logcat.color(option)) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                )
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Filtrar texto") },
            trailingIcon = { if (query.isNotEmpty()) ClearButton { query = "" } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
    val logList: @Composable (Modifier) -> Unit = { listModifier ->
        LazyColumn(
            state = listState,
            modifier = listModifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black.copy(alpha = 0.35f)),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp),
        ) {
            itemsIndexed(shown) { _, line ->
                Text(line.text, color = Logcat.color(line.level), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
            }
            if (shown.isEmpty()) {
                item {
                    Text(
                        when {
                            !canRead -> "Conceda READ_LOGS para ver os logs"
                            // The buffer is circular: an app idle for a while has no lines left in it.
                            lines.isEmpty() && running -> app?.let { "Aguardando logs de ${it.label}. Ele está aberto?" } ?: "Aguardando logs…"
                            else -> "Nenhuma linha"
                        },
                        color = Palette.Muted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { lines.clear() }, shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)) { Text("Limpar") }
            OutlinedButton(
                enabled = shown.isNotEmpty(),
                onClick = {
                    val text = shown.joinToString("\n") { it.text }
                    context.startActivity(
                        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Compartilhar logs"),
                    )
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
            ) { Text("Compartilhar") }
        }
    }

    if (tabletop != null) {
        Column(modifier) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(tabletop.heroHeight)
                    .statusBarsPadding()
                    .padding(vertical = 8.dp),
            ) { logList(Modifier.fillMaxSize()) }
            Spacer(Modifier.height(tabletop.gap))
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 12.dp, bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                controls()
                actions()
            }
        }
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            controls()
            logList(Modifier.weight(1f))
            actions()
        }
    }

    if (picking) {
        AppPicker(onPick = { app = it; picking = false }, onDismiss = { picking = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppPicker(onPick: (App?) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val apps by produceState(emptyList<App>()) { value = withContext(Dispatchers.IO) { launchableApps(context) } }
    var query by remember { mutableStateOf("") }
    val filtered = apps.filter { query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Palette.Card) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Buscar app ou pacote") },
            trailingIcon = { if (query.isNotEmpty()) ClearButton { query = "" } },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        )
        LazyColumn(Modifier.heightIn(max = 520.dp).padding(top = 8.dp, bottom = 24.dp)) {
            item {
                Text(
                    "Todos os apps",
                    color = Palette.Cyan,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(null) }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                )
            }
            items(filtered, key = { it.packageName }) { app ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(app) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(app.packageName, 36.dp)
                    Spacer(Modifier.width(14.dp))
                    AppText(app, Modifier.weight(1f))
                }
            }
        }
    }
}
