package app.pineapple.pilot

import android.app.ActivityManager
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** The speech models to choose from. Both are OpenAI's Whisper and know the same languages. Small is Hex's choice: on its 40 test clips it got half as many words wrong as Base. */
enum class Ear(val file: String, val size: Long, val sha256: String, val path: String) {
    SMALL("whisper-small.bin", 190_085_487, "ae85e4a935d7a567bd102fe55afc16bb595bdb618e11b2fc7591bc08120411bb", "ggml-small-q5_1.bin"),
    BASE("whisper-base.bin", 59_707_625, "422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898", "ggml-base-q5_1.bin");
    val megabytes get() = Math.round(size / 1e6).toInt()
}

/** A speech model that runs on the phone. It isn't part of the app: whoever wants it downloads it, and can delete it. */
class Whisper(context: Context, private val scope: CoroutineScope) {
    // Not in backups, and not in Pineapple's own.
    private val folder = context.noBackupFilesDir
    private val file get() = File(folder, (ear ?: Ear.BASE).file)
    private fun there(e: Ear) = File(folder, e.file).length() == e.size
    /** Phones with little memory would close the page to make room. */
    private val memory = context.getSystemService(ActivityManager::class.java)
    val fits = !memory.isLowRamDevice
    /** Small needs about 350 MB while it listens. With less than 4 GB in the phone Base is the better idea. */
    val advised = if (ActivityManager.MemoryInfo().also(memory::getMemoryInfo).totalMem > 3_500_000_000) Ear.SMALL else Ear.BASE

    /** The one on this phone. */
    var ear by mutableStateOf(Ear.entries.firstOrNull(::there))
        internal set
    val ready get() = ear != null
    var coming by mutableStateOf<Ear?>(null)
        private set
    /** How much has arrived, 0 to 1, while downloading. */
    var arrived by mutableStateOf<Float?>(null)
        private set
    var trouble by mutableStateOf<String?>(null)
    private var fetching: Job? = null

    fun download(e: Ear = advised) {
        if (ear == e || fetching?.isActive == true) return
        trouble = null; arrived = 0f; coming = e
        fetching = scope.launch {
            val file = File(folder, e.file); val part = File(file.path + ".part"); val size = e.size
            try {
                withContext(Dispatchers.IO) {
                    if (file.parentFile!!.usableSpace < size + 200_000_000) throw BrainError("There isn't enough free space for it")
                    val sum = MessageDigest.getInstance("SHA-256")
                    val c = URL(from + e.path).openConnection() as HttpURLConnection
                    c.connectTimeout = 15_000; c.readTimeout = 30_000
                    try {
                        if (c.responseCode != 200) throw BrainError("The download isn't available right now (${c.responseCode})")
                        c.inputStream.use { i -> part.outputStream().use { o ->
                            val b = ByteArray(1 shl 16); var got = 0L; var shown = 0L
                            while (true) {
                                ensureActive()
                                val n = i.read(b); if (n < 0) break
                                got += n; if (got > size) throw BrainError("The download was damaged. Try again")
                                sum.update(b, 0, n); o.write(b, 0, n)
                                if (got - shown > size / 100) { shown = got; arrived = got.toFloat() / size }
                            }
                        } }
                    } finally { c.disconnect() }
                    if (sum.digest().joinToString("") { "%02x".format(it) } != e.sha256 || !part.renameTo(file)) throw BrainError("The download was damaged. Try again")
                }
                // The one before it makes room.
                withContext(Dispatchers.IO) { release(); Ear.entries.filter { it != e }.forEach { File(folder, it.file).delete() } }
                ear = e
            } catch (x: CancellationException) { throw x } catch (x: Exception) {
                trouble = (x as? BrainError)?.message ?: "The download stopped. Check your connection and try again"
            } finally { part.delete(); arrived = null; coming = null }
        }
    }

    fun cancel() { fetching?.cancel() }
    fun delete() { val f = file; ear = null; scope.launch(Dispatchers.IO) { release(); f.delete() } }

    private var at = 0L
    private var resting: Job? = null

    /** Blocking. Loads the model, so that it is ready by the time someone has finished speaking. */
    @Synchronized
    fun warm() {
        resting?.cancel()
        if (at == 0L) { open(); at = load(file.path) }
        if (at == 0L) throw BrainError("The voice on this phone couldn't start. Delete it and download it again")
        // It takes 150 to 350 MB of memory, so it doesn't stay.
        resting = scope.launch(Dispatchers.IO) { delay(120_000); release() }
    }

    /** Blocking. */
    @Synchronized
    fun write(wav: ByteArray, language: String, words: String): String {
        warm()
        val sound = ShortArray((wav.size - 44) / 2).also { java.nio.ByteBuffer.wrap(wav, 44, wav.size - 44).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) }
        return hear(at, sound, language.toByteArray(), words.toByteArray(), Runtime.getRuntime().availableProcessors().coerceIn(1, 4))?.let { String(it).trim() } ?: throw BrainError("The voice on this phone stopped. Try again")
    }

    @Synchronized
    private fun release() { if (at != 0L) free(at); at = 0L }

    companion object {
        internal var from = "https://huggingface.co/ggerganov/whisper.cpp/resolve/5359861c739e955e79d9a303bcbc70fb988958b1/ggml-base-q5_1.bin"

        private var opened = false
        /** Chips since about 2018 have instructions that make it several times faster. Older ones would crash on them. */
        private fun open() {
            if (opened) return
            val fast = runCatching { File("/proc/cpuinfo").readLines().filter { it.startsWith("Features") }.let { f -> f.isNotEmpty() && f.all { "asimddp" in it && "asimdhp" in it } } }.getOrDefault(false)
            try { System.loadLibrary(if (fast) "hear_fast" else "hear") } catch (e: UnsatisfiedLinkError) { throw BrainError("The voice on this phone can't run here") }
            opened = true
        }
        @JvmStatic private external fun load(path: String): Long
        @JvmStatic private external fun free(at: Long)
        /** Ends [hear] early. */
        @JvmStatic private external fun stop()
        @JvmStatic private external fun hear(at: Long, sound: ShortArray, language: ByteArray, words: ByteArray, threads: Int): ByteArray?
        fun hush() { if (opened) stop() }
    }
}
