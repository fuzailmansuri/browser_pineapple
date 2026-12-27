package app.pineapple.pilot

import android.annotation.SuppressLint
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import app.pineapple.core.Hearing
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** Mango, our keyboard, hears for other apps with the model on the phone, once it has one. */
private val MANGO = android.content.ComponentName("app.mango", "app.mango.mind.Recognizer")
class NoMango : Exception()
fun mangoHere(context: android.content.Context) = runCatching { context.packageManager.getServiceInfo(MANGO, 0) }.isSuccess
/** Throws [NoMango] if it has no model or no microphone, before anything was said. */
suspend fun mangoHears(context: android.content.Context, names: List<String>, onLevel: (Float) -> Unit, onWords: (String) -> Unit, onReady: (() -> Unit) -> Unit) = recognize(context, true, names, onLevel, onWords, onReady)

/** The phone's own recognizer, without its window. Every guess it has, the likeliest first, or null if nobody spoke. Main thread. */
suspend fun phoneHears(context: android.content.Context, names: List<String>, onLevel: (Float) -> Unit, onWords: (String) -> Unit, onReady: (() -> Unit) -> Unit): List<String>? = recognize(context, false, names, onLevel, onWords, onReady)

private suspend fun recognize(context: android.content.Context, mango: Boolean, names: List<String>, onLevel: (Float) -> Unit, onWords: (String) -> Unit, onReady: (() -> Unit) -> Unit): List<String>? = kotlinx.coroutines.coroutineScope {
    if (!mango && !SpeechRecognizer.isRecognitionAvailable(context)) throw BrainError("This phone can't hear speech. Add a voice key in Pilot")
    val r = if (mango) SpeechRecognizer.createSpeechRecognizer(context, MANGO) else SpeechRecognizer.createSpeechRecognizer(context)
    // Some recognizers never notice that someone has finished, and some never answer. The words themselves tell: when no new ones come for two seconds it is told to stop, and what it has shown so far is better than nothing.
    var words = ""; var changed = 0L; var give: () -> Unit = {}
    // Mango shows words only at each breath and always ends by itself.
    val watch = launch {
        while (!mango) {
            delay(250)
            val quiet = android.os.SystemClock.uptimeMillis() - changed
            if (changed != 0L && quiet > 2000) { r.stopListening(); delay(4000); give(); break }
        }
    }
    try {
        kotlinx.coroutines.suspendCancellableCoroutine { c ->
            fun end(v: Result<List<String>?>) { if (c.isActive) c.resumeWith(v) }
            give = { end(Result.success(listOf(words).filter { it.isNotBlank() }.ifEmpty { null })) }
            r.setRecognitionListener(object : android.speech.RecognitionListener {
                override fun onResults(b: android.os.Bundle?) = end(Result.success(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() } ?: listOf(words).filter { it.isNotBlank() }.ifEmpty { null }))
                override fun onError(error: Int) = if (words.isNotBlank()) give() else if (mango && error in setOf(SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 10, 11)) end(Result.failure(NoMango())) else end(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Result.success(null)
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> Result.failure(BrainError("Your phone's speech recognizer can't be reached"))
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> Result.failure(BrainError("Your phone's speech recognizer isn't allowed to use the microphone"))
                    else -> Result.failure(BrainError("Your phone's speech recognizer stopped ($error). Try again"))
                })
                override fun onRmsChanged(db: Float) = onLevel(((db + 2) / 12).coerceIn(0f, 1f))
                override fun onReadyForSpeech(p: android.os.Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(b: android.os.Bundle?) {
                    val now = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (now.isNotBlank() && now != words) { words = now; changed = android.os.SystemClock.uptimeMillis(); onWords(now) }
                }
                override fun onEvent(t: Int, b: android.os.Bundle?) {}
            })
            onReady { r.stopListening() }
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true).putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, Hearing.PAUSE.toLong()).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName).apply { better(this, context, names) })
        }
    } finally { watch.cancel(); r.destroy() }
}

/** What newer recognizers can be told. Others ignore it. */
private fun better(i: Intent, context: android.content.Context, names: List<String>) {
    if (android.os.Build.VERSION.SDK_INT >= 33) {
        i.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(names))
        i.putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
    }
    val spoken = context.resources.configuration.locales.let { l -> (0 until l.size()).map { l[it].toLanguageTag() } }
    if (android.os.Build.VERSION.SDK_INT >= 34 && spoken.size > 1) {
        i.putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
        i.putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, ArrayList(spoken))
    }
}

/**
 * One recording from the first word to the last. The microphone is never closed in between, so nothing is lost; each breath hands over what was said so far.
 * The sound is only ever held in memory. How the microphone is opened is Hex's way.
 */
class Ears(private val context: android.content.Context) {
    @Volatile private var done = false
    @Volatile private var gone = false
    fun finish() { done = true }
    fun cancel() { gone = true }

    /** Blocking. Gives every piece of speech to [onPiece] as a WAV file. False if nobody spoke or it was cancelled. */
    @SuppressLint("MissingPermission")
    fun listen(onLevel: (Float) -> Unit, onPiece: (ByteArray) -> Unit): Boolean {
        // Two seconds of room, so a busy phone doesn't drop any sound.
        val room = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE * 4)
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, room)
        if (mic.state != AudioRecord.STATE_INITIALIZED) { mic.release(); throw BrainError("The microphone is busy or not available") }
        val audio = context.getSystemService(AudioManager::class.java)
        // Music stops while someone speaks, and goes on afterwards.
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE).setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setOnAudioFocusChangeListener {}.build()
        var headset = false
        try {
            runCatching { audio?.requestAudioFocus(focus) }
            headset = headset(audio, mic)
            mic.startRecording()
            var sound = ShortArray(RATE * 20); var size = 0; val piece = ShortArray(RATE / 25); val hearing = Hearing(); var turn = 0; var zeros = 0; var spoke = false; var empty = 0
            fun hand() { hearing.take()?.let { r -> val a = (r.first * (RATE / 1000)).coerceIn(0, size); val b = ((r.last + 1) * (RATE / 1000)).coerceIn(a, size); if (b > a) { spoke = true; onPiece(wav(sound, a, b)) } } }
            while (!gone) {
                val n = mic.read(piece, 0, piece.size)
                if (n < 0) throw BrainError("The microphone stopped working")
                if (n == 0) { if (++empty > 50) throw BrainError("The microphone stopped working"); continue }
                empty = 0
                if (size + n > sound.size) sound = sound.copyOf(sound.size * 2)
                piece.copyInto(sound, size, 0, n); size += n
                var sum = 0.0; var silent = true
                for (i in 0 until n) { sum += piece[i].toDouble() * piece[i]; if (piece[i].toInt() != 0) silent = false }
                // A real microphone is never perfectly silent.
                if (zeros >= 0) { if (silent) zeros += n else zeros = -1 }
                if (zeros >= RATE) throw BrainError("The phone muted the microphone. Check its microphone switch")
                val state = if (done) hearing.finish() else hearing.feed(sqrt(sum / n), n * 1000 / RATE)
                if (turn++ % 2 == 0) onLevel(hearing.level)
                if (state == Hearing.State.NOTHING) return spoke
                if (state == Hearing.State.DONE) { hand(); return spoke }
                if (hearing.breath) hand()
            }
            return false
        } finally {
            runCatching { mic.stop() }; mic.release()
            if (headset && android.os.Build.VERSION.SDK_INT >= 31) runCatching { audio?.clearCommunicationDevice() }
            runCatching { audio?.abandonAudioFocusRequest(focus) }
        }
    }

    /** A Bluetooth headset's own microphone is nearer to the mouth than the phone's. */
    private fun headset(audio: AudioManager?, mic: AudioRecord): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 31 || audio == null) return false
        val kinds = setOf(AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
        return runCatching {
            val d = audio.availableCommunicationDevices.firstOrNull { it.type in kinds } ?: return false
            audio.setCommunicationDevice(d).also { audio.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type in kinds }?.let(mic::setPreferredDevice) }
        }.getOrDefault(false)
    }

    companion object {
        const val RATE = 16_000
        fun wav(sound: ShortArray, from: Int = 0, to: Int = sound.size): ByteArray { val bytes = (to - from) * 2; return ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + bytes); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(bytes); for (i in from until to) putShort(sound[i])
        }.array() }
    }
}
