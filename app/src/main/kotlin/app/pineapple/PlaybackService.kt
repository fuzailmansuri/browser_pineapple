package app.pineapple

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.MediaSession

/** Keeps a page's audio playing with the screen off, with a notification to pause it. */
class PlaybackService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        when (intent?.action) {
            PAUSE -> pauseNow?.invoke()
            PLAY -> playNow?.invoke()
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("playback", "Playback", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        // Paused, only the notification stays. Its button starts this again.
        if (media == null) stopForeground(STOP_FOREGROUND_REMOVE) else if (!playing) stopForeground(STOP_FOREGROUND_DETACH)
        if (!playing) stopSelf()
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, screen).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val toggle = PendingIntent.getForegroundService(this, 1, Intent(this, PlaybackService::class.java).setAction(if (playing) PAUSE else PLAY), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, "playback").setSmallIcon(R.drawable.ic_note).setContentTitle(title).setContentIntent(open)
            .setOngoing(playing).setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, if (playing) R.drawable.ic_pause else R.drawable.ic_note), if (playing) "Pause" else "Play", toggle).build())
            .setStyle(Notification.MediaStyle().setShowActionsInCompactView(0).also { token?.let(it::setMediaSession) })
            .build()
    }

    /** One per session. Private tabs show no title. */
    class Watcher(private val context: Context, private val private: Boolean, private val onPlay: () -> Unit) : MediaSession.Delegate {
        override fun onMetadata(s: GeckoSession, m: MediaSession, meta: MediaSession.Metadata) { if (media == m || media == null) { val was = title; title = if (private) "Private tab" else meta.title ?: "Playing"; if (media == m && playing && title != was) update() } }
        override fun onPlay(s: GeckoSession, m: MediaSession) { take(m, m::play, m::pause); source = s; playing = true; update(); onPlay() }
        override fun onPause(s: GeckoSession, m: MediaSession) { if (media == m && playing) { playing = false; update() } }
        override fun onStop(s: GeckoSession, m: MediaSession) = onDeactivated(s, m)
        override fun onDeactivated(s: GeckoSession, m: MediaSession) { if (media == m) { drop(context) } }

        // Android refuses to start this from the background; the audio then plays until the app is suspended.
        private fun update() { runCatching { context.startForegroundService(Intent(context, PlaybackService::class.java)) } }
    }

    companion object {
        private const val PAUSE = "pause"
        private const val PLAY = "play"
        /** Whatever is sounding: a page's media, or the player. */
        private var media: Any? = null
        private var playNow: (() -> Unit)? = null
        private var pauseNow: (() -> Unit)? = null
        private var token: android.media.session.MediaSession.Token? = null
        private var screen: Class<*> = MainActivity::class.java
        private fun take(by: Any, play: () -> Unit, pause: () -> Unit) { media = by; playNow = play; pauseNow = pause; token = null; screen = MainActivity::class.java }
        private fun drop(context: Context) { media = null; playNow = null; pauseNow = null; token = null; source = null; playing = false; context.stopService(Intent(context, PlaybackService::class.java)); context.getSystemService(NotificationManager::class.java).cancel(1) }

        /** For the player: keeps [by] sounding with the screen off. */
        fun hold(context: Context, by: Any, on: Boolean, name: String, session: android.media.session.MediaSession.Token, opens: Class<*>, play: () -> Unit, pause: () -> Unit) {
            take(by, play, pause); token = session; screen = opens; source = null; playing = on; title = name
            runCatching { context.startForegroundService(Intent(context, PlaybackService::class.java)) }
        }
        fun release(context: Context, by: Any) { if (media === by) drop(context) }
        private var playing = false
        private var title = "Playing"
        private var source: GeckoSession? = null
        fun isPlaying(s: GeckoSession?) = playing && media != null && s != null && s === source

        /** So a page does not keep sounding under another player. */
        fun pause() { pauseNow?.invoke() }
    }
}
