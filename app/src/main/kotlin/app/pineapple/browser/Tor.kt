package app.pineapple.browser

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.torproject.jni.TorService

/** Tor for private tabs, running inside the app only while it is wanted. */
class Tor(private val context: Context, private val scope: CoroutineScope) {
    /** How far along it is, 0 to 100. Null while off. */
    var progress by mutableStateOf<Int?>(null)
        private set
    var stuck by mutableStateOf(false)
        private set
    /** Where it listens, once connected. 0 before. */
    var port = 0
        private set
    val ready get() = progress == 100 && port != 0

    private var link: ServiceConnection? = null
    private var job: Job? = null

    fun start(onReady: () -> Unit) {
        if (link != null) return
        progress = 0; stuck = false
        val l = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                val tor = (binder as TorService.LocalBinder).service
                job = scope.launch {
                    var last = 0; var still = 0
                    while (true) {
                        val said = withContext(Dispatchers.IO) { runCatching { tor.getInfo("status/bootstrap-phase") }.getOrNull() }
                        val now = percent(said)
                        progress = now
                        if (now == last) still++ else { still = 0; stuck = false }
                        last = now
                        if (still > 90) stuck = true
                        if (now == 100 && tor.socksPort > 0) { port = tor.socksPort; onReady(); break }
                        delay(500)
                    }
                }
            }
            override fun onServiceDisconnected(name: ComponentName) { port = 0; progress = 0 }
        }
        link = l
        context.bindService(Intent(context, TorService::class.java), l, Context.BIND_AUTO_CREATE)
    }

    fun stop() {
        job?.cancel(); port = 0; progress = null; stuck = false
        link?.let { runCatching { context.unbindService(it) } }
        link = null
    }

    companion object { internal fun percent(said: String?) = said?.let { Regex("PROGRESS=(\\d+)").find(it)?.groupValues?.get(1)?.toInt() } ?: 0 }
}
