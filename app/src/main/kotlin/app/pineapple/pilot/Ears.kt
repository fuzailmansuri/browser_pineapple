package app.pineapple.pilot

import android.annotation.SuppressLint
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import app.pineapple.core.Hearing
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** The phone's own recognizer, without its window. Every guess it has, the likeliest first, or null if nobody spoke. Main thread. */
suspend fun phoneHears(context: android.content.Context, names: List<String>, onLevel: (Float) -> Unit, onReady: (() -> Unit) -> Unit): List<String>? {
    if (!SpeechRecognizer.isRecognitionAvailable(context)) throw BrainError("This phone can't hear speech. Add a voice key in Pilot")
    val r = SpeechRecognizer.createSpeechRecognizer(context)
    try {
        return kotlinx.coroutines.suspendCancellableCoroutine { c ->
            fun end(v: Result<List<String>?>) { if (c.isActive) c.resumeWith(v) }
            r.setRecognitionListener(object : android.speech.RecognitionListener {
                override fun onResults(b: android.os.Bundle?) = end(Result.success(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }))
                override fun onError(error: Int) = end(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Result.success(null)
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER -> Result.failure(BrainError("Your phone's speech recognizer can't be reached"))
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> Result.failure(BrainError("Your phone's speech recognizer isn't allowed to use the microphone"))
                    else -> Result.failure(BrainError("Your phone's speech recognizer stopped ($error). Try again"))
                })
                override fun onRmsChanged(db: Float) = onLevel(((db + 1) / 10).coerceIn(0f, 1f))
                override fun onReadyForSpeech(p: android.os.Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(b: android.os.Bundle?) {}
                override fun onEvent(t: Int, b: android.os.Bundle?) {}
            })
            onReady { r.stopListening() }
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5).putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName).apply { better(this, context, names) })
        }
    } finally { r.destroy() }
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

/** Listens until someone has finished speaking. The sound is only ever held in memory. */
class Ears {
    @Volatile private var done = false
    @Volatile private var gone = false
    fun finish() { done = true }
    fun cancel() { gone = true }

    /** Blocking. A WAV file, or null if nobody spoke or it was cancelled. */
    @SuppressLint("MissingPermission")
    fun listen(onLevel: (Float) -> Unit): ByteArray? {
        val room = maxOf(AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE)
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, room)
        if (mic.state != AudioRecord.STATE_INITIALIZED) { mic.release(); throw BrainError("The microphone is busy or not available") }
        try {
            mic.startRecording()
            val sound = ByteArrayOutputStream(RATE * 20); val piece = ShortArray(RATE / 25); val hearing = Hearing()
            while (!gone) {
                val n = mic.read(piece, 0, piece.size)
                if (n < 0) throw BrainError("The microphone stopped working")
                if (n == 0) continue
                val b = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN); var sum = 0.0
                for (i in 0 until n) { b.putShort(piece[i]); sum += piece[i].toDouble() * piece[i] }
                sound.write(b.array())
                val state = if (done) hearing.finish() else hearing.feed(sqrt(sum / n), n * 1000 / RATE)
                onLevel(hearing.level)
                if (state == Hearing.State.NOTHING) return null
                if (state == Hearing.State.DONE) return wav(sound.toByteArray())
            }
            return null
        } finally { runCatching { mic.stop() }; mic.release() }
    }

    companion object {
        const val RATE = 16_000
        fun wav(sound: ByteArray): ByteArray = ByteBuffer.allocate(44 + sound.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + sound.size); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(RATE); putInt(RATE * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(sound.size); put(sound)
        }.array()
    }
}
