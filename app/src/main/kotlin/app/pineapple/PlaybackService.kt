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
            PAUSE -> media?.pause()
            PLAY -> media?.play()
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("playback", "Playback", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        if (!playing) stopForeground(STOP_FOREGROUND_DETACH)
        if (media == null) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val toggle = PendingIntent.getService(this, 1, Intent(this, PlaybackService::class.java).setAction(if (playing) PAUSE else PLAY), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, "playback").setSmallIcon(R.drawable.ic_note).setContentTitle(title).setContentIntent(open)
            .setOngoing(playing).setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_note), if (playing) "Pause" else "Play", toggle).build())
            .build()
    }

    /** One per session. Private tabs show no title. */
    class Watcher(private val context: Context, private val private: Boolean, private val onPlay: () -> Unit) : MediaSession.Delegate {
        override fun onMetadata(s: GeckoSession, m: MediaSession, meta: MediaSession.Metadata) { if (media == m || media == null) { title = if (private) "Private tab" else meta.title ?: "Playing"; if (media == m) update() } }
        override fun onPlay(s: GeckoSession, m: MediaSession) { media = m; source = s; playing = true; update(); onPlay() }
        override fun onPause(s: GeckoSession, m: MediaSession) { if (media == m) { playing = false; update() } }
        override fun onStop(s: GeckoSession, m: MediaSession) = onDeactivated(s, m)
        override fun onDeactivated(s: GeckoSession, m: MediaSession) { if (media == m) { media = null; source = null; playing = false; context.stopService(Intent(context, PlaybackService::class.java)) } }

        // Android refuses to start this from the background; the audio then plays until the app is suspended.
        private fun update() { runCatching { context.startForegroundService(Intent(context, PlaybackService::class.java)) } }
    }

    companion object {
        private const val PAUSE = "pause"
        private const val PLAY = "play"
        private var media: MediaSession? = null
        private var playing = false
        private var title = "Playing"
        private var source: GeckoSession? = null
        fun isPlaying(s: GeckoSession?) = playing && media != null && s != null && s === source

        /** So a page does not keep sounding under another player. */
        fun pause() { media?.pause() }
    }
}
