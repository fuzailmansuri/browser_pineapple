package app.pineapple.hdr

import android.graphics.ImageDecoder
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.pineapple.browser.Browser
import app.pineapple.browser.fetch
import app.pineapple.browser.openPhoto
import app.pineapple.core.showsHdr
import app.pineapple.ui.Line
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The menu's way to a picture alone. It says HDR only after the file has shown that it carries it. */
@Composable
fun PhotoLine(browser: Browser, url: String, close: () -> Unit) {
    val context = LocalContext.current
    val screen = LocalConfiguration.current.isScreenHdr
    val scope = rememberCoroutineScope()
    var hdr by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        // Looking means writing a file, which a private tab does only when asked to.
        if (!screen || browser.current?.info?.private != false) return@LaunchedEffect
        val file = File(context.cacheDir, "probe-" + System.nanoTime())
        browser.fetch(url, file) { ok -> scope.launch { hdr = withContext(Dispatchers.IO) { (ok && carriesHdr(file)).also { file.delete() } } } }
    }
    Line(if (hdr) "View in HDR" else "View full screen", onClick = { close(); browser.openPhoto(url) })
}

private fun carriesHdr(file: File) = runCatching {
    var pq = false
    val small = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        pq = pqOrHlg(info.colorSpace)
        val side = maxOf(info.size.width, info.size.height)
        if (side > 256) d.setTargetSize(maxOf(1, info.size.width * 256 / side), maxOf(1, info.size.height * 256 / side))
    }
    showsHdr(Build.VERSION.SDK_INT >= 34 && small.hasGainmap(), pq, screenHdr = true)
}.getOrDefault(false)
