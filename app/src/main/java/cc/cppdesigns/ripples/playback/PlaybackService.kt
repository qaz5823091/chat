package cc.cppdesigns.ripples.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import cc.cppdesigns.ripples.RipplesApplication
import cc.cppdesigns.ripples.MainActivity
import cc.cppdesigns.ripples.R
import cc.cppdesigns.ripples.domain.model.PlaybackPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps TTS playing in the background and owns the
 * media notification (prev-sentence / play-pause / next-sentence). Mirrors
 * [PlaybackController] state into the notification and a [MediaSession] (which
 * drives lock-screen and Bluetooth transport controls).
 */
class PlaybackService : Service() {

    private lateinit var controller: PlaybackController
    private var mediaSession: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var promoted = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        controller = (application as RipplesApplication).container.playbackController
        createChannel()
        // NB: don't use MediaSession.apply { } here — its `controller` property
        // (getController()) would shadow this service's `controller` field.
        val session = MediaSession(this, "ripples-tts")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() { controller.resume() }
            override fun onPause() { controller.pause() }
            override fun onSkipToNext() { controller.next() }
            override fun onSkipToPrevious() { controller.previous() }
            override fun onStop() { controller.stop() }
        })
        session.isActive = true
        mediaSession = session
        scope.launch {
            controller.state.collect { st ->
                syncMediaSession(st)
                if (promoted) {
                    getSystemService(NotificationManager::class.java)
                        .notify(NOTIF_ID, buildNotification(st))
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> controller.togglePlayPause()
            ACTION_NEXT -> controller.next()
            ACTION_PREV -> controller.previous()
            ACTION_STOP -> controller.stop()
        }
        // Promote to foreground promptly (required after startForegroundService).
        val notification = buildNotification(controller.state.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        promoted = true
        return START_NOT_STICKY
    }

    /** Swiping the app away from Recents stops playback and clears the notification. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        controller.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        scope.cancel()
        super.onDestroy()
    }

    // --- Notification ---------------------------------------------------------

    private fun buildNotification(st: PlaybackController.State): Notification {
        val toggleIcon = if (st.isPlaying) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val toggleLabel = if (st.isPlaying) "暫停" else "播放"

        val style = Notification.MediaStyle()
            .setMediaSession(mediaSession!!.sessionToken)
            .setShowActionsInCompactView(0, 1, 2)

        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val title = st.title.ifBlank { "Ripples · Kokoro TTS" }
        val content = st.currentText ?: when (st.phase) {
            PlaybackPhase.LOADING_MODEL -> "載入模型中…"
            PlaybackPhase.SYNTHESIZING -> "合成中…"
            else -> "準備就緒"
        }

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setLargeIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
            .setContentTitle(title)
            .setContentText(content)
            .setContentIntent(openApp)
            .setOngoing(st.isPlaying)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setStyle(style)
            .addAction(action(android.R.drawable.ic_media_previous, "上一句", ACTION_PREV))
            .addAction(action(toggleIcon, toggleLabel, ACTION_TOGGLE))
            .addAction(action(android.R.drawable.ic_media_next, "下一句", ACTION_NEXT))
            .build()
    }

    private fun action(icon: Int, title: String, action: String): Notification.Action {
        val pi = PendingIntent.getService(
            this, action.hashCode(),
            Intent(this, PlaybackService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Action.Builder(icon, title, pi).build()
    }

    private fun syncMediaSession(st: PlaybackController.State) {
        val session = mediaSession ?: return
        val playState = if (st.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS,
                )
                .setState(playState, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
                .build(),
        )
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, st.currentText ?: st.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, st.title.ifBlank { "Ripples · Kokoro TTS" })
                .build(),
        )
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, "語音播放", NotificationManager.IMPORTANCE_LOW,
        ).apply { setShowBadge(false) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        private const val CHANNEL_ID = "playback"
        private const val NOTIF_ID = 1001
        const val ACTION_TOGGLE = "cc.cppdesigns.ripples.TOGGLE"
        const val ACTION_NEXT = "cc.cppdesigns.ripples.NEXT"
        const val ACTION_PREV = "cc.cppdesigns.ripples.PREV"
        const val ACTION_STOP = "cc.cppdesigns.ripples.STOP"
    }
}
