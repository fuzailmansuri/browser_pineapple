package app.pineapple.hdr

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import app.pineapple.PlaybackService
import app.pineapple.R

/** Lets a headset, the lock screen, the notification and the floating window control the video. */
internal class Remote(private val activity: ComponentActivity, private val player: Player, private val title: String) {
    private val session = MediaSession(activity, "player").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() = player.play()
            override fun onPause() = player.pause()
            override fun onSeekTo(pos: Long) = player.seekTo(pos)
            override fun onRewind() = jump(-10_000)
            override fun onFastForward() = jump(10_000)
            override fun onSkipToPrevious() = jump(-10_000)
            override fun onSkipToNext() = jump(10_000)
        })
        isActive = true
    }
    private val taps = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { when (i.getIntExtra("do", 0)) { 1 -> jump(-10_000); 2 -> if (player.isPlaying) player.pause() else player.play(); 3 -> jump(10_000) } }
    }
    private val listener = object : Player.Listener { override fun onEvents(p: Player, e: Player.Events) { if (awake && e.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_TIMELINE_CHANGED)) update() } }
    private var awake = true
    /** Behind other apps with nothing playing, the system hears nothing from the player. */
    fun rest(on: Boolean) { awake = !on; session.isActive = !on; if (awake) update() }

    init {
        ContextCompat.registerReceiver(activity, taps, IntentFilter(ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        player.addListener(listener)
        update()
    }

    private fun jump(ms: Long) = player.seekTo((player.currentPosition + ms).coerceIn(0, player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE))

    private var shown: Pair<Boolean, Long>? = null
    private fun update() {
        val length = player.duration.takeIf { it != C.TIME_UNSET } ?: -1
        session.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_REWIND or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(if (player.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, player.currentPosition, player.playbackParameters.speed).build())
        val now = player.isPlaying to length
        if (now == shown) return
        shown = now
        session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putLong(MediaMetadata.METADATA_KEY_DURATION, length).build())
        if (activity.isInPictureInPictureMode) runCatching { activity.setPictureInPictureParams(PictureInPictureParams.Builder().setActions(actions()).build()) }
        if (listening) listen()
    }

    private fun action(code: Int, icon: Int, name: String) = RemoteAction(Icon.createWithResource(activity, icon), name, name,
        PendingIntent.getBroadcast(activity, code, Intent(ACTION).setPackage(activity.packageName).putExtra("do", code), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    private fun actions() = listOf(
        action(1, R.drawable.ic_back10, "Back 10 seconds"),
        if (player.isPlaying) action(2, R.drawable.ic_pause, "Pause") else action(2, R.drawable.ic_note, "Play"),
        action(3, R.drawable.ic_ahead10, "Ahead 10 seconds"),
    )

    /** False when the phone doesn't allow it. */
    fun float(ratio: Float) = runCatching {
        val shape = if (ratio in 0.42f..2.39f) Rational((ratio * 1000).toInt(), 1000) else Rational(16, 9)
        activity.enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(shape).setActions(actions()).build())
    }.getOrDefault(false)

    private var listening = false
    /** Keeps the sound going behind other apps or a dark screen. */
    fun listen() { listening = true; PlaybackService.hold(activity, this, player.isPlaying, title, session.sessionToken, HdrActivity::class.java, player::play, player::pause) }
    fun endListening() { if (listening) { listening = false; PlaybackService.release(activity, this) } }

    fun release() { endListening(); player.removeListener(listener); runCatching { activity.unregisterReceiver(taps) }; session.release() }

    private companion object { const val ACTION = "app.pineapple.PLAYER" }
}
