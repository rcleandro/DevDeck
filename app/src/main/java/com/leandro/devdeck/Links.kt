package com.leandro.devdeck

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

data class Link(val name: String, val uri: String, val packageName: String = "")

object Links {
    private val placeholder = Regex("""\{(\w+)\}""")

    private fun prefs(context: Context) = context.getSharedPreferences("links", Context.MODE_PRIVATE)

    fun load(context: Context): List<Link> = prefs(context).getString("links", null)?.let(::fromJson).orEmpty()

    fun save(context: Context, links: List<Link>) = prefs(context).edit().putString("links", toJson(links)).apply()

    fun toJson(links: List<Link>): String = JSONArray(
        links.map { JSONObject().put("name", it.name).put("uri", it.uri).put("package", it.packageName) },
    ).toString(2)

    fun fromJson(json: String): List<Link> = JSONArray(json).let { array ->
        (0 until array.length()).map { i ->
            array.getJSONObject(i).let { Link(it.getString("name"), it.getString("uri"), it.optString("package")) }
        }
    }

    /** Text of a file the user picked or opened with DevDeck. */
    fun read(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() }
    }.getOrNull()

    fun placeholders(uri: String) = placeholder.findAll(uri).map { it.groupValues[1] }.distinct().toList()

    fun fill(uri: String, values: Map<String, String>) =
        placeholder.replace(uri) { Uri.encode(values[it.groupValues[1]].orEmpty()) }

    // Last value typed for each placeholder, so retesting the same album or artist is one tap.
    fun lastValue(context: Context, name: String) = prefs(context).getString("param:$name", "").orEmpty()

    fun setLastValue(context: Context, name: String, value: String) =
        prefs(context).edit().putString("param:$name", value).apply()

    /** An explicit package keeps the system from asking which installed variant (or browser) should open it. */
    fun open(context: Context, uri: String, packageName: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri.trim())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (packageName.isNotBlank()) intent.setPackage(packageName.trim())
        runCatching { context.startActivity(intent) }.onFailure {
            Toast.makeText(context, "Nenhum app abre este link", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
fun LinksPage(incoming: String?, onIncomingHandled: () -> Unit) {
    val context = LocalContext.current
    var links by remember { mutableStateOf(Links.load(context)) }
    var importing by remember { mutableStateOf<List<Link>?>(null) }
    var adHoc by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Int?>(null) } // index, or -1 for a new link
    var filling by remember { mutableStateOf<Link?>(null) }

    fun update(new: List<Link>) {
        links = new
        Links.save(context, new)
    }

    // Every import (clipboard, picked file, file opened with DevDeck) asks before touching the list.
    fun offer(json: String?) {
        runCatching { Links.fromJson(json.orEmpty()) }
            .onSuccess { if (it.isEmpty()) Toast.makeText(context, "O JSON não tem links", Toast.LENGTH_SHORT).show() else importing = it }
            .onFailure { Toast.makeText(context, "Não é um JSON de links do DevDeck", Toast.LENGTH_SHORT).show() }
    }

    LaunchedEffect(incoming) {
        if (incoming != null) {
            offer(incoming)
            onIncomingHandled()
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { offer(Links.read(context, it)) }
    }

    fun open(link: Link) = if (Links.placeholders(link.uri).isEmpty()) Links.open(context, link.uri, link.packageName) else filling = link

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Section("Abrir URI") {
            OutlinedTextField(
                value = adHoc,
                onValueChange = { adHoc = it },
                placeholder = { Text("esquema://caminho ou https://…") },
                trailingIcon = { if (adHoc.isNotEmpty()) ClearButton { adHoc = "" } },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    enabled = adHoc.isNotBlank(),
                    onClick = { update(links + Link(adHoc.trim(), adHoc.trim())) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) { Text("Salvar") }
                Button(
                    enabled = adHoc.isNotBlank(),
                    onClick = { Links.open(context, adHoc, "") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) { Text("Abrir", fontWeight = FontWeight.SemiBold) }
            }
        }

        Section("Salvos") {
            links.forEachIndexed { index, link ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { open(link) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(link.name, color = Palette.Text, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                        Text(link.uri, color = Palette.Cyan, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 1)
                    }
                    IconButton(onClick = { editing = index }) {
                        Icon(painterResource(R.drawable.ic_edit), contentDescription = "Editar", tint = Palette.Muted, modifier = Modifier.size(20.dp))
                    }
                }
            }
            if (links.isEmpty()) {
                Text(
                    "Nenhum link salvo. Use \"+ Novo link\" ou \"Colar JSON\"",
                    color = Palette.Muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TextButton(onClick = { editing = -1 }) { Text("+ Novo link") }
        }

        Section("Backup") {
            Text("A lista em JSON, para levar a outro aparelho", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = {
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("DevDeck links", Links.toJson(links)))
                        Toast.makeText(context, "${linkCount(links.size)} copiado${if (links.size == 1) "" else "s"}", Toast.LENGTH_SHORT).show()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) { Text("Copiar JSON") }
                OutlinedButton(
                    onClick = {
                        offer(
                            context.getSystemService(ClipboardManager::class.java).primaryClip
                                ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString(),
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) { Text("Colar JSON") }
            }
            // Some apps save .json as plain text.
            OutlinedButton(
                onClick = { picker.launch(arrayOf("application/json", "text/plain")) },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Carregar arquivo .json") }
        }
    }

    importing?.let { incomingLinks ->
        val added = incomingLinks.filter { new -> links.none { it.uri == new.uri } }
        AlertDialog(
            onDismissRequest = { importing = null },
            containerColor = Palette.Card,
            title = { Text("Importar ${linkCount(incomingLinks.size)}?") },
            text = {
                Text(
                    // With an empty list both actions do the same, so only "Adicionar" is offered.
                    if (links.isEmpty()) {
                        if (incomingLinks.size == 1) "O link será adicionado à lista." else "Os ${incomingLinks.size} links serão adicionados à lista."
                    } else {
                        "Adicionar inclui ${added.size} novos e mantém os atuais (URIs repetidas ficam de fora). " +
                            "Substituir troca a lista atual (${linkCount(links.size)}) pelos importados."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    update(links + added)
                    importing = null
                    Toast.makeText(context, "${linkCount(added.size)} adicionado${if (added.size == 1) "" else "s"}", Toast.LENGTH_SHORT).show()
                }) { Text("Adicionar") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { importing = null }) { Text("Cancelar") }
                    if (links.isNotEmpty()) {
                        TextButton(onClick = {
                            update(incomingLinks)
                            importing = null
                            Toast.makeText(context, "${linkCount(incomingLinks.size)} importado${if (incomingLinks.size == 1) "" else "s"}", Toast.LENGTH_SHORT).show()
                        }) { Text("Substituir", color = Palette.Red) }
                    }
                }
            },
        )
    }

    editing?.let { index ->
        LinkEditor(
            initial = links.getOrNull(index),
            onSave = { link ->
                update(if (index >= 0) links.toMutableList().also { it[index] = link } else links + link)
                editing = null
            },
            onDelete = if (index >= 0) ({ update(links.filterIndexed { i, _ -> i != index }); editing = null }) else null,
            onDismiss = { editing = null },
        )
    }
    filling?.let { link ->
        PlaceholderSheet(link, onDismiss = { filling = null })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinkEditor(initial: Link?, onSave: (Link) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var uri by remember { mutableStateOf(initial?.uri.orEmpty()) }
    var packageName by remember { mutableStateOf(initial?.packageName.orEmpty()) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Palette.Card) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (initial == null) "NOVO LINK" else "EDITAR LINK", color = Palette.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            OutlinedTextField(name, { name = it }, label = { Text("Nome") }, singleLine = true, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                uri, { uri = it },
                label = { Text("URI") },
                supportingText = { Text("Use {nome} para um valor pedido ao abrir, ex.: app://item/{id}") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                packageName, { packageName = it },
                label = { Text("Pacote (opcional)") },
                supportingText = { Text("Vazio: o sistema escolhe o app") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (onDelete != null) {
                    OutlinedButton(onClick = onDelete, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f).height(52.dp)) {
                        Text("Excluir", color = Palette.Red)
                    }
                }
                Button(
                    enabled = name.isNotBlank() && uri.isNotBlank(),
                    onClick = { onSave(Link(name.trim(), uri.trim(), packageName.trim())) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).height(52.dp),
                ) { Text("Salvar", fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaceholderSheet(link: Link, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val names = remember(link) { Links.placeholders(link.uri) }
    var values by remember { mutableStateOf(names.associateWith { Links.lastValue(context, it) }) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Palette.Card) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(link.name, color = Palette.Text, style = MaterialTheme.typography.titleMedium)
            Text(Links.fill(link.uri, values), color = Palette.Cyan, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            names.forEach { name ->
                OutlinedTextField(
                    value = values[name].orEmpty(),
                    onValueChange = { values = values + (name to it) },
                    label = { Text(name) },
                    trailingIcon = { if (values[name].orEmpty().isNotEmpty()) ClearButton { values = values + (name to "") } },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Button(
                enabled = values.values.all { it.isNotBlank() },
                onClick = {
                    values.forEach { (name, value) -> Links.setLastValue(context, name, value) }
                    Links.open(context, Links.fill(link.uri, values), link.packageName)
                    onDismiss()
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("Abrir", fontWeight = FontWeight.SemiBold) }
        }
    }
}

private fun linkCount(n: Int) = if (n == 1) "1 link" else "$n links"

@Composable
fun ClearButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(painterResource(R.drawable.ic_close), contentDescription = "Limpar", modifier = Modifier.size(20.dp))
    }
}
