package com.leandro.devdeck

import android.Manifest
import android.app.LocaleConfig
import android.app.LocaleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.graphics.drawable.Drawable
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class App(val label: String, val packageName: String)

/** Every app with a launcher icon but DevDeck, by name. Slow (~100 labels): call it off the main thread. */
fun launchableApps(context: Context): List<App> {
    val pm = context.packageManager
    return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
        .distinctBy { it.packageName }
        .filter { it.packageName != context.packageName }
        .sortedBy { it.label.lowercase() }
}

/** Per-app language of another app (Android 13+), without touching the system language. */
@RequiresApi(33)
object AppLocales {
    const val PERMISSION = Manifest.permission.CHANGE_CONFIGURATION

    private const val SYSTEM = ""

    // Fallback for apps that do not declare their languages.
    private val presets = listOf(
        "pt-BR" to "Português (Brasil)",
        "es-MX" to "Español (México)",
        "en-US" to "English (US)",
    )

    /**
     * The languages the app declares in `android:localeConfig` (the list the system's own app-language screen shows),
     * or the presets when it declares none. Second value: whether the list came from the app.
     */
    fun options(context: Context, packageName: String): Pair<List<Pair<String, String>>, Boolean> {
        val declared = runCatching {
            LocaleConfig(context.createPackageContext(packageName, 0))
                .takeIf { it.status == LocaleConfig.STATUS_SUCCESS }
                ?.supportedLocales
        }.getOrNull()
        val locales = declared?.let { list -> (0 until list.size()).map { list[it] } }.orEmpty()
        val options = locales.map { it.toLanguageTag() to it.getDisplayName(it).replaceFirstChar(Char::uppercaseChar) }
            .sortedBy { it.second }
            .ifEmpty { presets }
        return (listOf(SYSTEM to "Idioma do sistema") + options) to locales.isNotEmpty()
    }

    fun canChange(context: Context) = context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    /**
     * Reading another app's locale needs READ_APP_SPECIFIC_LOCALES (signature|installer, not grantable), so this is the
     * last value DevDeck set: a change made in the system settings is not seen here.
     */
    fun get(context: Context, packageName: String) = prefs(context).getString("locale:$packageName", "").orEmpty()

    /** The overload taking a package is a system API: reachable by reflection once CHANGE_CONFIGURATION is granted. */
    fun set(context: Context, packageName: String, tags: String) = runCatching {
        LocaleManager::class.java
            .getMethod("setApplicationLocales", String::class.java, LocaleList::class.java)
            .invoke(context.getSystemService(LocaleManager::class.java), packageName, LocaleList.forLanguageTags(tags))
        prefs(context).edit().putString("locale:$packageName", tags).putLong("used:$packageName", System.currentTimeMillis()).apply()
    }.isSuccess

    // Apps already given a language first, most recent on top.
    fun apps(context: Context): List<App> =
        launchableApps(context).sortedByDescending { prefs(context).getLong("used:${it.packageName}", 0) }

    private fun prefs(context: Context) = context.getSharedPreferences("language", Context.MODE_PRIVATE)
}

@RequiresApi(33)
class LanguageState(private val context: Context) {
    private var apps by mutableStateOf(emptyList<App>())
    var locales by mutableStateOf(emptyMap<String, String>())
        private set
    var query by mutableStateOf("")
    var selected by mutableStateOf<App?>(null)
    val filtered get() = apps.filter { query.isBlank() || it.label.contains(query, true) || it.packageName.contains(query, true) }

    // Listing apps and loading ~100 labels takes long enough to drop frames on the main thread.
    suspend fun load() {
        val loaded = withContext(Dispatchers.IO) { AppLocales.apps(context) }
        locales = loaded.associate { it.packageName to AppLocales.get(context, it.packageName) }
        apps = loaded
    }

    fun select(app: App, tag: String) {
        if (AppLocales.set(context, app.packageName, tag)) locales = locales + (app.packageName to tag)
    }
}

@RequiresApi(33)
@Composable
fun rememberLanguageState(): LanguageState {
    val context = LocalContext.current
    val state = remember { LanguageState(context) }
    LaunchedEffect(state) { state.load() }
    return state
}

@RequiresApi(33)
fun LazyListScope.languageItems(state: LanguageState) {
    item {
        OutlinedTextField(
            value = state.query,
            onValueChange = { state.query = it },
            placeholder = { Text("Buscar app ou pacote") },
            trailingIcon = { if (state.query.isNotEmpty()) ClearButton { state.query = "" } },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
        )
    }
    items(state.filtered, key = { it.packageName }) { app ->
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable { state.selected = app }
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app.packageName, 44.dp)
            Spacer(Modifier.width(14.dp))
            AppText(app, Modifier.weight(1f))
            state.locales[app.packageName]?.takeIf { it.isNotEmpty() }?.let { tag ->
                Spacer(Modifier.width(8.dp))
                Text(
                    tag,
                    color = Palette.Cyan,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Palette.Cyan.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
    if (state.filtered.isEmpty()) item { Text("Nenhum app encontrado", color = Palette.Muted) }
}

@RequiresApi(33)
@Composable
fun LanguageSheet(state: LanguageState, canChange: Boolean) {
    state.selected?.let { app ->
        LanguageSheet(
            app = app,
            current = state.locales[app.packageName].orEmpty(),
            canChange = canChange,
            onSelect = { state.select(app, it) },
            onDismiss = { state.selected = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@RequiresApi(33)
@Composable
private fun LanguageSheet(app: App, current: String, canChange: Boolean, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val (options, declared) = remember(app.packageName) { AppLocales.options(context, app.packageName) }
    // Fully expanded: half-open, a long language list hides the open button.
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = Palette.Card) {
        Column(
            Modifier
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app.packageName, 52.dp)
                Spacer(Modifier.width(16.dp))
                AppText(app, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Text("IDIOMA DO APP", color = Palette.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            if (!declared) {
                Text("App não declara idiomas: opções padrão", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            }
            // Scrolls on its own so the open button stays visible: some apps declare ~80 languages.
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(options, key = { it.first }) { (tag, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = canChange) { onSelect(tag) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = current == tag, onClick = null, enabled = canChange)
                        Spacer(Modifier.width(12.dp))
                        Text(label, color = Palette.Text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        if (tag.isNotEmpty()) {
                            Text(tag, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
            if (!canChange) {
                Text("Conceda CHANGE_CONFIGURATION para trocar o idioma", color = Palette.Amber, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // System "App info": clear data, force stop, permissions.
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null)),
                        )
                        onDismiss()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) { Text("Informações") }
                Button(
                    onClick = {
                        context.packageManager.getLaunchIntentForPackage(app.packageName)?.let(context::startActivity)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                ) { Text("Abrir app", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
fun AppText(app: App, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(app.label, color = Palette.Text, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
        Text(app.packageName, color = Palette.Muted, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 1)
    }
}

@Composable
fun AppIcon(packageName: String, size: Dp) {
    val context = LocalContext.current
    // Drawn off the main thread: the list renders ~100 icons at once when the tab opens.
    val icon by produceState<ImageBitmap?>(null, packageName) {
        value = withContext(Dispatchers.Default) {
            runCatching { context.packageManager.getApplicationIcon(packageName).toImageBitmap() }.getOrNull()
        }
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4))) {
        icon?.let { Image(it, contentDescription = null, modifier = Modifier.fillMaxSize()) }
    }
}

private fun Drawable.toImageBitmap(): ImageBitmap {
    val bitmap = Bitmap.createBitmap(intrinsicWidth.coerceAtLeast(1), intrinsicHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bitmap)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bitmap.asImageBitmap()
}
