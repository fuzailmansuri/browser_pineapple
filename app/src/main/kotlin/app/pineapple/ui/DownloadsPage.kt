package app.pineapple.ui

import android.content.Intent
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun DownloadsPage(browser: Browser, onClose: () -> Unit) {
    val context = LocalContext.current
    var files by remember { mutableStateOf<List<Saved>?>(null) }
    LaunchedEffect(Transfers.version) { files = withContext(Dispatchers.IO) { runCatching { Transfers.saved(context) }.getOrDefault(emptyList()) } }
    DownloadsContent(
        Transfers.running, files, onClose,
        onOpen = { f -> if (f.type.startsWith("video/") || app.pineapple.core.isVideoName(f.name)) browser.openSaved(f.uri.toString(), f.name) else runCatching { context.startActivity(Transfers.view(f.uri, f.type)) }.onFailure { browser.notice = "No app on this phone opens this file" } },
        onShare = { f -> context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(f.type).putExtra(Intent.EXTRA_STREAM, f.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) },
        onDelete = { f -> files = files?.minus(f); Transfers.delete(context, f) },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DownloadsContent(running: List<Transfer>, files: List<Saved>?, onClose: () -> Unit, onOpen: (Saved) -> Unit, onShare: (Saved) -> Unit, onDelete: (Saved) -> Unit) {
    val context = LocalContext.current
    var gone by remember { mutableStateOf<Saved?>(null) }
    Surface(Modifier.appear().fillMaxSize().page(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
            Row(Modifier.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Downloads", Modifier.weight(1f).semantics { heading() }, fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
                IconButton(onClose) { Icon(Glyphs.Close, "Close downloads") }
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (running.isNotEmpty()) item("running") {
                    Group("Now") {
                        running.forEach { t ->
                            Segment {
                                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                                    Symbol(Glyphs.Download)()
                                    Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
                                        Text(t.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (t.share >= 0) LinearWavyProgressIndicator({ t.share }, Modifier.fillMaxWidth()) else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                                    }
                                    IconButton({ t.cancel() }) { Icon(Glyphs.Close, "Cancel ${t.name}") }
                                }
                            }
                        }
                    }
                }
                if (files?.isEmpty() == true && running.isEmpty()) item("none") { Text("Files you download will appear here. To save a video, open it in the player and tap the download button.", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                files.orEmpty().groupBy { DateUtils.getRelativeTimeSpanString(it.time, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS, DateUtils.FORMAT_SHOW_DATE).toString() }.forEach { (day, all) ->
                    item(day) { Header(day, Modifier.padding(start = 16.dp, top = 20.dp, bottom = 6.dp)) }
                    items(all, { it.uri.toString() }) { f ->
                        Row(Modifier.animateItem().fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Line(f.name, Formatter.formatShortFileSize(context, f.size), { onOpen(f) }, Symbol(if (f.type.startsWith("video") || f.type.startsWith("audio")) Icons.Default.PlayArrow else Glyphs.File)) {
                                    Row {
                                        IconButton({ onShare(f) }) { Icon(Icons.Default.Share, "Share ${f.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                                        IconButton({ gone = f }) { Icon(Icons.Default.Delete, "Delete ${f.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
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
