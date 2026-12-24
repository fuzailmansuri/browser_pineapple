package app.pineapple

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import java.io.IOException
import java.util.concurrent.Executors

/** One running download. [work] reports the finished share, or -1 when the size is unknown, and returns the saved file. */
class Transfer(val name: String, private val work: (Transfer) -> Uri) {
    var share by mutableFloatStateOf(-1f)
    @Volatile var cancelled = false
        private set
    /** Unblocks a read that is waiting for the network. */
    @Volatile var onCancel: () -> Unit = {}
    fun cancel() { cancelled = true; runCatching { onCancel() } }
    /** Call often: throws once the user has cancelled. */
    fun step(f: Float) { if (cancelled) throw IOException("Download cancelled"); if (f < 0 || f - share > 0.004f || f >= 1f) share = f }
    fun run() = work(this).also { step(1f) }
}

/** A file Pineapple has saved. */
data class Saved(val uri: Uri, val name: String, val type: String, val size: Long, val time: Long)

/** Everything on its way to, or already in, the phone's Downloads folder. */
object Transfers {
    val running = mutableStateListOf<Transfer>()
    /** Goes up whenever the list of saved files may have changed. */
    var version by mutableIntStateOf(0)
        private set
    private val workers = Executors.newFixedThreadPool(3)

    fun start(context: Context, t: Transfer) {
        val app = context.applicationContext
        val main = app.mainExecutor
        running.add(t)
        app.startForegroundService(Intent(app, TransferService::class.java))
        workers.execute {
            val result = runCatching { t.run() }
            main.execute {
                running.remove(t); version++
                val text = result.fold({ "Saved to Downloads" }, { if (t.cancelled) "Download cancelled" else (it as? IOException)?.message ?: "The download failed" })
                if (!t.cancelled) TransferService.finished(app, t.name, text, result.getOrNull())
                Toast.makeText(app, if (result.isSuccess) "${t.name} saved" else text, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Writes into Downloads. A file that fails half-way is removed. */
    fun save(context: Context, name: String, type: String, write: (Uri) -> Unit): Uri {
        val resolver = context.contentResolver
        val clean = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().ifEmpty { "Download" }
        val values = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, clean); put(MediaStore.Downloads.MIME_TYPE, type); put(MediaStore.Downloads.IS_PENDING, 1) }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Downloads isn't available")
        try { write(uri) } catch (e: Exception) { resolver.delete(uri, null, null); throw e }
        resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
        return uri
    }

    /** Files this app saved, newest first. Android shows an app only its own. */
    fun saved(context: Context): List<Saved> = context.contentResolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.MIME_TYPE, MediaStore.Downloads.SIZE, MediaStore.Downloads.DATE_ADDED),
        null, null, MediaStore.Downloads.DATE_ADDED + " DESC",
    )?.use { c -> buildList { while (c.moveToNext()) add(Saved(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)), c.getString(1).orEmpty(), c.getString(2).orEmpty().ifEmpty { "*/*" }, c.getLong(3), c.getLong(4) * 1000)) } }.orEmpty()

    fun delete(context: Context, f: Saved) { runCatching { context.contentResolver.delete(f.uri, null, null) }; version++ }

    fun view(f: Uri, type: String): Intent = Intent(Intent.ACTION_VIEW).setDataAndType(f, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** Keeps downloads going when Pineapple isn't on screen. */
class TransferService : Service() {
    private val tick = object : Runnable {
        override fun run() {
            if (Transfers.running.isEmpty()) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return }
            manager(this@TransferService).notify(ID, notification())
            mainThreadHandler.postDelayed(this, 800)
        }
    }

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        if (intent?.action == CANCEL) Transfers.running.toList().forEach { it.cancel() }
        mainThreadHandler.removeCallbacks(tick); mainThreadHandler.postDelayed(tick, 300)
        return START_NOT_STICKY
    }

    /** Android allows six hours a day. */
    override fun onTimeout(startId: Int, type: Int) { Transfers.running.toList().forEach { it.cancel() }; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
    override fun onDestroy() { mainThreadHandler.removeCallbacks(tick); super.onDestroy() }

    private val mainThreadHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun notification(): Notification {
        val all = Transfers.running.toList()
        val known = all.map { it.share }.takeIf { s -> s.isNotEmpty() && s.all { it >= 0 } }?.average()
        return builder(this).setContentTitle(all.singleOrNull()?.name ?: "${all.size} downloads").setOngoing(true).setOnlyAlertOnce(true)
            .setProgress(100, ((known ?: 0.0) * 100).toInt(), known == null).setContentIntent(openList(this))
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_note), "Cancel", PendingIntent.getService(this, 3, Intent(this, TransferService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE)).build()).build()
    }

    companion object {
        private const val ID = 7
        private const val CANCEL = "cancel"
        const val SHOW = "app.pineapple.DOWNLOADS"
        private var next = 100

        private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)
        private fun builder(c: Context): Notification.Builder {
            manager(c).createNotificationChannel(NotificationChannel("downloads", "Downloads", NotificationManager.IMPORTANCE_LOW))
            return Notification.Builder(c, "downloads").setSmallIcon(R.drawable.ic_note)
        }
        private fun openList(c: Context) = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).setAction(SHOW), PendingIntent.FLAG_IMMUTABLE)

        fun finished(c: Context, name: String, text: String, file: Uri?) {
            val open = if (file == null) openList(c) else PendingIntent.getActivity(c, next, Transfers.view(file, c.contentResolver.getType(file) ?: "*/*"), PendingIntent.FLAG_IMMUTABLE)
            manager(c).notify(next++, builder(c).setContentTitle(name).setContentText(text).setAutoCancel(true).setContentIntent(open).build())
        }
    }
}
