package app.pineapple.ui

import android.app.DownloadManager
import android.content.Intent
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pineapple.Saved
import app.pineapple.Transfer
import app.pineapple.Transfers
import app.pineapple.browser.Browser
import app.pineapple.core.Queue.Stage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DownloadsPage(browser: Browser, onClose: () -> Unit) {
    val context = LocalContext.current
    var files by remember { mutableStateOf<List<Saved>?>(null) }
    // The list is read before the rows are shown, so what a closed app left behind is there.
    remember { Transfers.load(context) }
    LaunchedEffect(Transfers.version) { files = withContext(Dispatchers.IO) { runCatching { Transfers.saved(context) }.getOrDefault(emptyList()) } }
    DownloadsContent(
        Transfers.unfinished, files, onClose,
        onOpen = { f -> if (f.type.startsWith("video/") || app.pineapple.core.isVideoName(f.name)) browser.openSaved(f.uri.toString(), f.name) else runCatching { context.startActivity(Transfers.view(f.uri, f.type)) }.onFailure { browser.notice = "No app on this phone opens this file" } },
        onShare = { f -> context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(f.type).putExtra(Intent.EXTRA_STREAM, f.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) },
        onDelete = { f -> files = files?.minus(f); Transfers.delete(context, f) },
        onFolder = { runCatching { context.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)) }.onFailure { browser.notice = "The files are in the Downloads folder" } },
    )
}

/** Past this many files a search field is worth its room. */
private const val LONG = 12

@Composable
fun DownloadsContent(rows: List<Transfer>, files: List<Saved>?, onClose: () -> Unit, onOpen: (Saved) -> Unit, onShare: (Saved) -> Unit, onDelete: (Saved) -> Unit, onFolder: () -> Unit = {}) {
    val context = LocalContext.current
    var gone by remember { mutableStateOf<Saved?>(null) }
    var query by remember { mutableStateOf("") }
    val found = files.orEmpty().filter { query.isBlank() || it.name.contains(query.trim(), true) }
    Surface(Modifier.appear().fillMaxSize().page(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Downloads", Modifier.weight(1f).semantics { heading() }, fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
                IconButton(onClose) { Icon(Glyphs.Close, "Close downloads") }
            }
            if (files.orEmpty().size > LONG) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 4.dp), singleLine = true, placeholder = { Text("Search downloads") }, leadingIcon = { Icon(Glyphs.Search, null) }, shape = MaterialTheme.shapes.large)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (rows.isNotEmpty()) item("now") { Group("Now") { rows.forEach { t -> androidx.compose.runtime.key(t.id) { Pending(t) } } } }
                if (files?.isEmpty() == true && rows.isEmpty()) item("none") { Text("Files you download appear here.", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                else if (found.isEmpty() && query.isNotBlank()) item("no match") { Text("No file with that name", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                found.groupBy { DateUtils.getRelativeTimeSpanString(it.time, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS, DateUtils.FORMAT_SHOW_DATE).toString() }.forEach { (day, all) ->
                    item(day) { Header(day, Modifier.padding(start = 16.dp, top = 20.dp, bottom = 6.dp)) }
                    items(all, { it.uri.toString() }) { f ->
                        var menu by remember { mutableStateOf(false) }
                        Column(Modifier.animateItem().fillMaxWidth()) {
                            Line(f.name, Formatter.formatShortFileSize(context, f.size), { onOpen(f) }, Symbol(if (f.type.startsWith("video") || f.type.startsWith("audio")) Glyphs.Play else Glyphs.File)) {
                                Box {
                                    IconButton({ menu = true }) { Icon(Glyphs.More, "More for ${f.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                                    DropdownMenu(menu, { menu = false }) {
                                        DropdownMenuItem({ Text("Share") }, { menu = false; onShare(f) })
                                        DropdownMenuItem({ Text("Show in Downloads folder") }, { menu = false; onFolder() })
                                        DropdownMenuItem({ Text("Delete") }, { menu = false; gone = f })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    gone?.let { f -> AlertDialog({ gone = null }, { TextButton({ gone = null; onDelete(f) }) { Text("Delete") } }, dismissButton = { TextButton({ gone = null }) { Text("Cancel") } }, title = { Text("Delete this file?") }, text = { Text(f.name) }) }
}

/** A download that is running, waiting, paused or failed. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Pending(t: Transfer) {
    val context = LocalContext.current
    val live = t.stage == Stage.RUNNING || t.stage == Stage.WAITING
    val amount = Transfers.amount(context, t)
    val said = when (t.stage) {
        Stage.WAITING -> "Waiting"
        Stage.RUNNING -> amount
        else -> listOf(t.note ?: if (t.stage == Stage.PAUSED) "Paused" else "Failed", amount).filter { it.isNotEmpty() }.joinToString(". ")
    }
    Segment {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (t.stage == Stage.RUNNING) { if (t.share >= 0) LinearWavyProgressIndicator({ t.share }, Modifier.fillMaxWidth()) else LinearWavyProgressIndicator(Modifier.fillMaxWidth()) }
                if (said.isNotEmpty()) Text(said, style = MaterialTheme.typography.bodyMedium, color = if (t.stage == Stage.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                if (!live && t.retryable) TextButton({ if (t.startsOver) Transfers.startOver(t) else Transfers.resume(t) }) { Text(if (t.startsOver) "Start over" else if (t.stage == Stage.PAUSED) "Resume" else "Retry") }
            }
            if (live && t.fromNet && t.resumable) IconButton({ Transfers.pause(t) }) { Icon(Glyphs.Pause, "Pause ${t.name}") }
            IconButton({ Transfers.cancel(t) }) { Icon(Glyphs.Close, if (live) "Cancel ${t.name}" else "Remove ${t.name}") }
        }
    }
}
