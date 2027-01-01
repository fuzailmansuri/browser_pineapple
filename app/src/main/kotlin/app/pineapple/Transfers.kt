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
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.provider.MediaStore
import android.text.format.Formatter
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import app.pineapple.core.Names
import app.pineapple.core.Queue
import app.pineapple.core.Queue.Move
import app.pineapple.core.Queue.Stage
import app.pineapple.core.Resume
import app.pineapple.core.fileName
import app.pineapple.core.mediaType
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoWebExecutor
import org.mozilla.geckoview.WebRequest
import org.mozilla.geckoview.WebResponse
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** A failure whose words are fit to show. */
class Stop(message: String) : IOException(message)

/** A server's answer, from the engine or from our own connection. */
class Reply(val status: Int, val header: (String) -> String?, val body: InputStream)

/**
 * One row of the download list. Two kinds: a file fetched from an address, which can pause and continue, and
 * [work] done in the app (joining a video, writing a PDF), which can only run or be cancelled.
 */
class Transfer(name: String, private val work: ((Transfer) -> Uri)? = null) {
    var id = UUID.randomUUID().toString()
    var name by mutableStateOf(name)
    var stage by mutableStateOf(Stage.RUNNING)
    /** The finished share, or -1 when the size is unknown. */
    var share by mutableFloatStateOf(-1f)
    var done by mutableLongStateOf(0L)
    var total by mutableLongStateOf(-1L)
    var note by mutableStateOf<String?>(null)
    /** The server can continue from the middle. */
    var resumable by mutableStateOf(false)
    var url = ""
    var referrer: String? = null
    var type = ""
    var etag: String? = null
    var modified: String? = null
    var uri: Uri? = null
    /** Kept in memory only, and forgotten when the private tabs close. */
    var private = false
    var time = System.currentTimeMillis()
    /** Work that can be run again from the start. */
    var again = false
    /** Our own connection, for a video whose cookies we hold. Gone after a restart. */
    internal var connect: ((Map<String, String>) -> Reply)? = null
    /** The stream the engine handed over, with the page's sign-in. Used once. */
    internal var first: Reply? = null
    internal val job get() = work
    internal var busy = false
    /** Goes up to tell a running thread that it is no longer wanted. */
    @Volatile internal var turn = 0
    @Volatile var cancelled = false
        internal set
    /** Unblocks a read that is waiting for the network. */
    @Volatile var onCancel: () -> Unit = {}

    val fromNet get() = work == null && url.startsWith("http", true)
    val retryable get() = fromNet || work != null && again
    /** Something is saved that the server won't add to: only starting from zero helps, and only when asked. */
    val startsOver get() = fromNet && done > 0 && !resumable
    /** Call often from work: throws once the user has cancelled. */
    fun step(f: Float) { if (cancelled) throw IOException("Download cancelled"); if (f < 0 || f - share > 0.004f || f >= 1f) share = f }
}

/** A file Pineapple has saved. */
data class Saved(val uri: Uri, val name: String, val type: String, val size: Long, val time: Long)

/** Everything on its way to, or already in, the phone's Downloads folder. */
object Transfers {
    private val all = mutableStateListOf<Transfer>()
    /** Downloading or waiting for a turn. */
    val running: List<Transfer> get() = all.filter { it.stage == Stage.RUNNING || it.stage == Stage.WAITING }
    val unfinished: List<Transfer> get() = all.filter { it.stage != Stage.DONE }
    /** Goes up whenever the list of saved files may have changed. */
    var version by mutableIntStateOf(0)
        private set
    private val workers = Executors.newCachedThreadPool()
    private val writer = Executors.newSingleThreadExecutor()
    private val working = ThreadLocal<Transfer>()
    private var app: Context? = null
    private var watching = false

    private val browser get() = (app as? PineappleApp)?.browser
    private fun main(run: () -> Unit) { app?.mainExecutor?.execute(run) }
    fun inPrivate(context: Context) = (context.applicationContext as? PineappleApp)?.browser?.current?.info?.private == true

    /** Reads the saved list, once. What was downloading when the app was closed waits for a tap. */
    @Synchronized fun load(context: Context) {
        if (app === context.applicationContext) return
        val c = context.applicationContext
        app = c
        all.clear()
        val read = runCatching { JSONArray(File(c.filesDir, "downloads.json").readText()).let { a -> List(a.length()) { read(a.getJSONObject(it)) } } }.getOrNull()
        if (read != null) all.addAll(read.onEach { restore(c, it) })
        // The first start with a list: what earlier versions saved belongs in it.
        else { all.addAll(runCatching { media(c).map { f -> Transfer(f.name).apply { stage = Stage.DONE; uri = f.uri; time = f.time; done = f.size; total = f.size } } }.getOrDefault(emptyList())); keep() }
        val now = System.currentTimeMillis()
        val mine = all.mapNotNull { it.uri?.let { u -> runCatching { ContentUris.parseId(u) }.getOrNull() } }.toSet()
        workers.execute {
            runCatching { dropOrphans(c, mine, now) }
            runCatching { (c.externalCacheDir ?: c.cacheDir).listFiles { f -> f.name.startsWith("saving-") && f.lastModified() < now }?.forEach { it.deleteRecursively() } }
        }
    }

    private fun restore(c: Context, t: Transfer) {
        if (t.stage == Stage.DONE) return
        val live = t.stage == Stage.RUNNING || t.stage == Stage.WAITING
        t.stage = Queue.next(t.stage, Move.APP_CLOSED) ?: t.stage
        if (live) t.note = "Stopped when Pineapple closed"
        // Work lived in memory: nothing is left to run again.
        if (!t.fromNet) { if (live) { t.stage = Stage.FAILED; t.note = "Stopped when Pineapple closed. Save it again from the page" }; return }
        t.uri?.let { u -> runCatching { c.contentResolver.openFileDescriptor(u, "r")!!.use { t.done = it.statSize } } }
        if (t.total > 0) t.share = (t.done.toFloat() / t.total).coerceIn(0f, 1f)
        if (t.startsOver) t.note = CANT
    }

    private const val CANT = "The site can't continue this download"

    private fun read(j: JSONObject): Transfer {
        fun text(k: String) = j.optString(k).ifEmpty { null }
        return Transfer(j.getString("name")).apply {
            id = j.getString("id"); stage = Stage.valueOf(j.getString("stage")); done = j.optLong("done"); total = j.optLong("total", -1); url = j.optString("url"); referrer = text("referrer"); type = j.optString("type")
            etag = text("etag"); modified = text("modified"); uri = text("uri")?.let(Uri::parse); time = j.optLong("time"); note = text("note"); resumable = j.optBoolean("resumable")
        }
    }

    /** Writes the list. Private downloads are never written. */
    private fun keep() {
        val c = app ?: return
        val text = JSONArray(all.toList().filter { !it.private }.map { t ->
            JSONObject().put("id", t.id).put("name", t.name).put("stage", t.stage.name).put("done", t.done).put("total", t.total).put("url", t.url.takeIf { it.startsWith("http", true) }).put("referrer", t.referrer)
                .put("type", t.type).put("etag", t.etag).put("modified", t.modified).put("uri", t.uri?.toString()).put("time", t.time).put("note", t.note).put("resumable", t.resumable)
        }).toString()
        writer.execute { runCatching { val tmp = File(c.filesDir, "downloads.tmp"); tmp.writeText(text); check(tmp.renameTo(File(c.filesDir, "downloads.json"))) } }
    }

    /** Half files nothing points to any more, left by a killed private download. */
    private fun dropOrphans(c: Context, mine: Set<Long>, before: Long) {
        val uri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val columns = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DATE_ADDED)
        val cursor = if (Build.VERSION.SDK_INT >= 30) c.contentResolver.query(uri, columns, Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_ONLY) }, null)
        else @Suppress("DEPRECATION") c.contentResolver.query(MediaStore.setIncludePending(uri), columns, "${MediaStore.Downloads.IS_PENDING}=1", null, null)
        cursor?.use { while (it.moveToNext()) if (it.getLong(0) !in mine && it.getLong(1) * 1000 < before - 2000) c.contentResolver.delete(ContentUris.withAppendedId(uri, it.getLong(0)), null, null) }
    }

    // Adding

    /** Work done in the app, such as joining a video. */
    fun start(context: Context, t: Transfer) { load(context); t.private = t.private || inPrivate(context); add(t) }

    /** A file the engine is already receiving. Returns its name, or null if there is nothing to receive. */
    fun receive(context: Context, r: WebResponse, referrer: String?, private: Boolean): String? {
        load(context)
        val header = { n: String -> r.headers.entries.firstOrNull { it.key.equals(n, true) }?.value }
        val type = header("Content-Type")?.substringBefore(';')?.trim() ?: "application/octet-stream"
        val name = Names.of(r.uri, header("Content-Disposition"), type, MimeTypeMap.getSingleton()::getExtensionFromMimeType)
        val body = r.body ?: return null
        r.setReadTimeoutMillis(60_000)
        add(Transfer(name).also { t ->
            t.url = r.uri; t.referrer = referrer; t.type = type; t.private = private; t.first = Reply(r.statusCode, header, body)
            take(t, header)
        })
        return name
    }

    /** A video file, fetched with the headers the page used. [headers] says which go to which host. */
    fun fetch(context: Context, name: String, url: String, headers: (String?) -> Map<String, String>, private: Boolean) {
        load(context)
        add(Transfer(name).also { t ->
            t.url = url; t.private = private; t.type = mediaType(name) ?: "video/mp4"; t.referrer = headers(Uri.parse(url).host)["Referer"]
            t.connect = { extra -> connect(url, headers, extra) }
        })
    }

    private fun add(t: Transfer) {
        t.stage = Stage.WAITING
        all.add(0, t)
        if (t.private) watch()
        keep(); serve(); pump()
    }

    private fun take(t: Transfer, header: (String) -> String?) {
        val encoding = header("Content-Encoding")
        t.total = header("Content-Length")?.toLongOrNull()?.takeIf { encoding == null || encoding.equals("identity", true) } ?: -1
        t.etag = header("ETag"); t.modified = header("Last-Modified")
        t.resumable = Resume.possible(t.url, t.etag, t.modified, header("Accept-Ranges"), encoding)
    }

    private fun serve() {
        val c = app ?: return
        // Android refuses this from the background. The download still runs; it can be continued if the app is frozen.
        runCatching { c.startForegroundService(Intent(c, TransferService::class.java)) }
    }

    private fun pump() {
        Queue.toStart(all.asReversed().toList(), { it.stage }, { it.busy }).forEach { t ->
            t.stage = Queue.next(t.stage, Move.BEGIN) ?: return@forEach
            t.busy = true; t.cancelled = false
            val turn = t.turn
            workers.execute {
                // True once the file is published; false when the row was paused or removed first.
                val result = runCatching { val job = t.job; if (job == null) download(t, turn) else { working.set(t); try { t.uri = job(t) } finally { working.remove() }; true } }
                main { ended(t, turn, result.getOrDefault(false), result.exceptionOrNull()) }
            }
        }
    }

    private fun ended(t: Transfer, turn: Int, published: Boolean, error: Throwable?) {
        val c = app ?: return
        t.busy = false
        if (t !in all) { if (t.stage != Stage.DONE) discard(t); pump(); return }
        // A file that got published just as it was paused is finished all the same.
        if (published) {
            t.stage = Stage.DONE; t.note = null; t.share = 1f
            say(c, t, "Saved to Downloads", t.uri)
        } else if (t.turn == turn && error != null) {
            t.stage = Queue.next(t.stage, Move.FAIL) ?: Stage.FAILED
            t.note = words(c, t, error)
            say(c, t, t.note!!, null)
        }
        version++; keep(); sweep(); pump()
    }

    private fun say(c: Context, t: Transfer, text: String, file: Uri?) {
        val name = if (t.private) "Private download" else t.name
        runCatching { TransferService.finished(c, t.id.hashCode(), name, text, file, file?.let { c.contentResolver.getType(it) }) }
        Toast.makeText(c, if (file != null) "${if (t.private) "File" else t.name} saved" else text, Toast.LENGTH_LONG).show()
    }

    private fun words(c: Context, t: Transfer, e: Throwable): String {
        if (e is Stop) return e.message!!
        val online = runCatching { c.getSystemService(ConnectivityManager::class.java).let { it.getNetworkCapabilities(it.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true } }.getOrDefault(true)
        val said = Resume.failure(e.message, online, free(), if (t.total > 0) t.total - t.done else 0)
        // The video code already words its own failures.
        return if (t.job != null && online && said != Resume.NO_SPACE && e.javaClass == IOException::class.java) e.message ?: said else said
    }

    private fun free() = runCatching { StatFs(Environment.getExternalStorageDirectory().path).availableBytes }.getOrDefault(Long.MAX_VALUE)

    // The row's buttons

    fun pause(t: Transfer) {
        val next = Queue.next(t.stage, Move.PAUSE) ?: return
        t.turn++; t.stage = next; t.note = null
        t.first?.let { runCatching { it.body.close() }; t.first = null }
        // Closing a network stream can wait for the network.
        workers.execute { runCatching { t.onCancel() } }
        keep()
    }

    fun resume(t: Transfer) {
        if (!t.retryable || t.startsOver) return
        if (t.private && browser?.privacy?.tor == true) { t.note = "Can't continue through Tor. Download it again from the page"; return }
        t.stage = Queue.next(t.stage, Move.RESUME) ?: return
        t.note = null
        keep(); serve(); pump()
    }

    fun startOver(t: Transfer) {
        discard(t)
        t.uri = null; t.done = 0; t.share = -1f; t.total = -1; t.etag = null; t.modified = null; t.resumable = false
        resume(t)
    }

    /** Takes the row away, with whatever was half saved. A finished file stays. */
    fun cancel(t: Transfer) {
        all.remove(t)
        t.cancelled = true; t.turn++
        t.first?.let { runCatching { it.body.close() }; t.first = null }
        workers.execute { runCatching { t.onCancel() } }
        if (t.stage != Stage.DONE) discard(t)
        keep()
    }

    private fun discard(t: Transfer) { val u = t.uri ?: return; runCatching { app?.contentResolver?.delete(u, null, null) } }

    // Private

    private fun watch() {
        val b = browser ?: return
        if (watching) return
        watching = true
        MainScope().launch { snapshotFlow { b.tabs.any { it.info.private } }.collect { if (!it) sweep() } }
    }

    /** With no private tab left, nothing private stays in the list. A file still arriving is let finish first. */
    private fun sweep() {
        if (browser?.tabs?.any { it.info.private } != false) return
        all.filter { it.private && it.stage != Stage.RUNNING && it.stage != Stage.WAITING }.forEach { cancel(it); version++ }
    }

    // Fetching

    private fun ask(t: Transfer, headers: Map<String, String>): Reply = t.connect?.invoke(headers) ?: engine(t, headers)

    /** Through the engine, so its cookies go along. It has no cookies of a private tab or of a space with its own sign-ins. */
    private fun engine(t: Transfer, headers: Map<String, String>): Reply {
        val b = browser ?: throw Stop("Download it again from its page")
        val answer = LinkedBlockingQueue<Result<WebResponse>>()
        main {
            runCatching {
                val request = WebRequest.Builder(t.url).cacheMode(WebRequest.CACHE_MODE_NO_STORE).apply { t.referrer?.let(::referrer); headers.forEach { (k, v) -> header(k, v) } }.build()
                GeckoWebExecutor(b.engine.runtime).fetch(request, if (t.private) GeckoWebExecutor.FETCH_FLAGS_PRIVATE else GeckoWebExecutor.FETCH_FLAGS_NONE)
                    .accept({ answer.offer(if (it != null) Result.success(it) else Result.failure(IOException("no answer"))) }, { answer.offer(Result.failure(IOException(it?.message))) })
            }.onFailure { answer.offer(Result.failure(it)) }
        }
        val r = (answer.poll(60, TimeUnit.SECONDS) ?: throw IOException("no answer")).getOrThrow()
        r.setReadTimeoutMillis(60_000)
        return Reply(r.statusCode, { n -> r.headers.entries.firstOrNull { it.key.equals(n, true) }?.value }, r.body ?: ByteArray(0).inputStream())
    }

    private fun connect(url: String, headers: (String?) -> Map<String, String>, extra: Map<String, String>): Reply {
        val u = URL(url)
        val c = u.openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        val own = headers(u.host)
        if (own.keys.none { it.equals("User-Agent", true) }) c.setRequestProperty("User-Agent", GeckoSession.getDefaultUserAgent())
        (own + extra).forEach(c::setRequestProperty)
        val status = c.responseCode
        return Reply(status, { c.getHeaderField(it) }, if (status in 200..299) c.inputStream else ByteArray(0).inputStream())
    }

    /** Fetches [t] into a pending file, continuing what is there if the server agrees. Returns once it is published or no longer wanted. */
    private fun download(t: Transfer, turn: Int): Boolean {
        val c = app ?: throw IOException("closed")
        val resolver = c.contentResolver
        fun wanted() = t.turn == turn
        var file = t.uri?.let { runCatching { resolver.openFileDescriptor(it, "rw") }.getOrNull() }
        if (file == null && t.uri != null && t.done > 0) { t.resumable = false; throw Stop("The half-saved file is gone") }
        try {
            val have = file?.statSize?.coerceAtLeast(0) ?: 0
            if (have > 0 && !t.resumable) { t.done = have; throw Stop(CANT) }
            val stream = t.first?.takeIf { have == 0L }
            t.first = null
            val reply = stream ?: ask(t, Resume.headers(have, t.etag, t.modified))
            reply.body.use { body ->
                if (!wanted()) return false
                // The engine's own stream is the file, whatever status came with it.
                val verdict = if (stream != null) Resume.Verdict.APPEND else Resume.judge(have, reply.status, reply.header("Content-Range"), reply.header("ETag"), t.etag, t.total, reply.header("Content-Type"), t.type)
                if (verdict != Resume.Verdict.APPEND && verdict != Resume.Verdict.COMPLETE) {
                    if (verdict == Resume.Verdict.WHOLE || verdict == Resume.Verdict.CHANGED) t.resumable = false
                    throw Stop(Resume.words(verdict, reply.status))
                }
                if (have == 0L && stream == null) take(t, reply.header)
                var input = body
                if (t.uri == null) {
                    // Nobody said what it is, so the file itself does.
                    var name = t.name
                    if (Names.ending(name).isEmpty()) {
                        input = BufferedInputStream(body, 1 shl 16)
                        input.mark(4096); val head = ByteArray(4096); var n = 0
                        while (n < head.size) { val k = input.read(head, n, head.size - n); if (k < 0) break; n += k }
                        input.reset(); Names.look(head.copyOf(n))?.let { name = "$name.$it" }
                    }
                    t.uri = insert(c, name, typeOf(name, t.type))
                    t.name = displayName(c, t.uri!!) ?: name
                    main { keep() }
                }
                if (verdict == Resume.Verdict.APPEND) {
                    if (t.total > 0 && free() < t.total - have) throw Stop(Resume.NO_SPACE)
                    t.onCancel = { input.close() }
                    val target = file ?: resolver.openFileDescriptor(t.uri!!, "rw")!!.also { file = it }
                    val out = FileOutputStream(target.fileDescriptor).channel
                    out.truncate(have); out.position(have)
                    val buffer = ByteArray(1 shl 16)
                    var done = have; var shown = 0L
                    try {
                        while (wanted()) {
                            val n = input.read(buffer); if (n < 0) break
                            val part = ByteBuffer.wrap(buffer, 0, n)
                            while (part.hasRemaining()) out.write(part)
                            done += n
                            val now = System.nanoTime()
                            if (now - shown > 300_000_000) { shown = now; if (wanted()) progress(t, done) }
                        }
                    } finally { progress(t, done) }
                    if (!wanted()) return false
                    if (t.total > 0 && done < t.total) throw IOException("The connection dropped before the end")
                    t.total = done
                }
            }
            t.name = publish(c, t.uri!!, t.name)
            return true
        } finally { file?.close() }
    }

    private fun progress(t: Transfer, done: Long) { t.done = done; t.share = if (t.total > 0) (done.toFloat() / t.total).coerceIn(0f, 1f) else -1f }

    // The phone's storage

    /** The type that belongs to the name: with another one Android would add a second ending, and not know which app opens it. */
    private fun typeOf(name: String, said: String): String {
        val ending = Names.ending(name)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ending) ?: mediaType(name) ?: if (ending.isEmpty() && said.isNotEmpty()) said else "application/octet-stream"
    }

    /** A new hidden file. Android numbers a name that is taken; after too many it gives up, so a time is added. */
    private fun insert(c: Context, name: String, type: String): Uri {
        fun put(n: String) = runCatching { c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, n); put(MediaStore.Downloads.MIME_TYPE, type); put(MediaStore.Downloads.IS_PENDING, 1) }) }.getOrNull()
        return put(fileName(name)) ?: put(stamped(name)) ?: throw Stop(if (free() < 1_000_000) Resume.NO_SPACE else "The phone wouldn't make the file")
    }

    private fun stamped(name: String) = fileName(name).let { n -> val e = Names.ending(n); val base = if (e.isEmpty()) n else n.dropLast(e.length + 1); "$base ${System.currentTimeMillis() / 1000}" + if (e.isEmpty()) "" else ".$e" }

    private fun displayName(c: Context, uri: Uri) = runCatching { c.contentResolver.query(uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()

    private fun publish(c: Context, uri: Uri, name: String): String {
        val shown = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        runCatching { c.contentResolver.update(uri, shown, null, null) }.onFailure { c.contentResolver.update(uri, shown.apply { put(MediaStore.Downloads.DISPLAY_NAME, stamped(name)) }, null, null) }
        return displayName(c, uri) ?: name
    }

    /** Writes a file of our own into Downloads. One that fails half-way is removed. */
    fun save(context: Context, name: String, type: String, private: Boolean = inPrivate(context), write: (Uri) -> Unit): Uri {
        load(context)
        val uri = insert(context, name, type)
        try { write(uri) } catch (e: Exception) { context.contentResolver.delete(uri, null, null); throw e }
        val real = publish(context, uri, name)
        val row = working.get()
        if (row != null) { row.uri = uri; row.name = real }
        else main { all.add(0, Transfer(real).also { it.stage = Stage.DONE; it.uri = uri; it.private = private }); if (private) watch(); version++; keep() }
        return uri
    }

    /** Files this app saved, newest first, as the phone knows them now. */
    fun saved(context: Context): List<Saved> {
        load(context)
        val there = media(context).associateBy { it.uri }
        return all.toList().filter { it.stage == Stage.DONE }.mapNotNull { t -> there[t.uri]?.copy(time = t.time) }.sortedByDescending { it.time }
    }

    /** Android shows an app only the files it saved itself. */
    private fun media(context: Context): List<Saved> = context.contentResolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.MIME_TYPE, MediaStore.Downloads.SIZE, MediaStore.Downloads.DATE_ADDED),
        null, null, MediaStore.Downloads.DATE_ADDED + " DESC",
    )?.use { c -> buildList { while (c.moveToNext()) add(Saved(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0)), c.getString(1).orEmpty(), c.getString(2).orEmpty().ifEmpty { "*/*" }, c.getLong(3), c.getLong(4) * 1000)) } }.orEmpty()

    fun delete(context: Context, f: Saved) { runCatching { context.contentResolver.delete(f.uri, null, null) }; all.removeAll { it.uri == f.uri }; version++; keep() }

    fun view(f: Uri, type: String): Intent = Intent(Intent.ACTION_VIEW).setDataAndType(f, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    /** How far a row has got, in words. */
    fun amount(c: Context, t: Transfer) = when {
        t.done <= 0 -> ""
        t.total > 0 -> "${Formatter.formatShortFileSize(c, t.done)} of ${Formatter.formatShortFileSize(c, t.total)}"
        else -> Formatter.formatShortFileSize(c, t.done)
    }
}

/** Keeps downloads going when Pineapple isn't on screen or the screen is off. */
class TransferService : Service() {
    private var awake: PowerManager.WakeLock? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (Transfers.running.isEmpty()) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); return }
            manager(this@TransferService).notify(ID, notification())
            handler.postDelayed(this, 1000)
        }
    }

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        runCatching { startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) }.onFailure { stopSelf(); return START_NOT_STICKY }
        when (intent?.action) {
            PAUSE -> Transfers.running.filter { it.fromNet && it.resumable }.forEach(Transfers::pause)
            CANCEL -> Transfers.running.forEach(Transfers::cancel)
        }
        if (awake == null) awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pineapple:downloads").apply { setReferenceCounted(false); acquire(6 * 60 * 60 * 1000L) }
        handler.removeCallbacks(tick); handler.postDelayed(tick, 300)
        return START_NOT_STICKY
    }

    /** Android allows six hours a day. Nothing is thrown away: what can continue is paused. */
    override fun onTimeout(startId: Int, type: Int) {
        Transfers.running.forEach { if (it.fromNet) Transfers.pause(it) else Transfers.cancel(it) }
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
    }

    override fun onDestroy() { handler.removeCallbacks(tick); awake?.let { if (it.isHeld) it.release() }; awake = null; super.onDestroy() }

    private fun notification(): Notification {
        val all = Transfers.running
        val known = all.takeIf { a -> a.isNotEmpty() && a.all { it.share >= 0 } }?.map { it.share }?.average()
        val one = all.singleOrNull()
        fun button(code: Int, action: String, label: String) = Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_note), label, PendingIntent.getService(this, code, Intent(this, TransferService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)).build()
        return builder(this).setContentTitle(if (one != null) { if (one.private) "Private download" else one.name } else "${all.size} downloads")
            .setContentText(one?.let { Transfers.amount(this, it) }).setOngoing(true).setOnlyAlertOnce(true)
            .setProgress(100, ((known ?: 0.0) * 100).toInt(), known == null).setContentIntent(openList(this))
            .apply { if (all.any { it.fromNet && it.resumable }) addAction(button(4, PAUSE, "Pause")) }
            .addAction(button(3, CANCEL, "Cancel")).build()
    }

    companion object {
        private const val ID = 7
        private const val PAUSE = "pause"
        private const val CANCEL = "cancel"
        const val SHOW = "app.pineapple.DOWNLOADS"

        private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)
        private fun builder(c: Context): Notification.Builder {
            manager(c).createNotificationChannel(NotificationChannel("downloads", "Downloads", NotificationManager.IMPORTANCE_LOW))
            return Notification.Builder(c, "downloads").setSmallIcon(R.drawable.ic_note)
        }
        private fun openList(c: Context) = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).setAction(SHOW), PendingIntent.FLAG_IMMUTABLE)

        fun finished(c: Context, id: Int, name: String, text: String, file: Uri?, type: String?) {
            val number = if (id == ID || id == 1) id + 100 else id
            val open = if (file == null) openList(c) else PendingIntent.getActivity(c, number, Transfers.view(file, type ?: "*/*"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            manager(c).notify(number, builder(c).setContentTitle(name).setContentText(text).setAutoCancel(true).setContentIntent(open).build())
        }
    }
}
