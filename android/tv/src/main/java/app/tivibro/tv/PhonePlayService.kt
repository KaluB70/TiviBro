package app.tivibro.tv

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What plays on this phone (PhoneEngine), for Android: a media session and its notification, so the lock screen, the
 * headphones' buttons and picture in picture have play, pause and the channel before and after, and Android lets the
 * sound go on with the screen off.  Runs while something is on; [PhoneEngine.play] says what.
 */
class PhonePlayService : Service() {
    companion object {
        private const val TAG = "TiviBroPhone"
        private const val CHANNEL = "tivibro-playing"
        private const val NOTE = 4712
        private const val KEY = "key"
        @Volatile var running = false; private set
        fun start(c: Context) {
            running = true
            try { c.startService(Intent(c, PhonePlayService::class.java)) } catch (e: Exception) { running = false; Log.w(TAG, "no playing notification", e) }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var session: MediaSession? = null
    private var wake: android.os.PowerManager.WakeLock? = null
    private var ending: Job? = null
    private var shown = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val w = PhoneEngine.words
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, w("Watch on this phone"), NotificationManager.IMPORTANCE_LOW))
        session = MediaSession(this, "TiviBro").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { if (!PhoneEngine.play.value.playing) PhoneEngine.press("playpause") }
                override fun onPause() { if (PhoneEngine.play.value.playing) PhoneEngine.press("playpause") }
                override fun onSkipToNext() = PhoneEngine.press("chup")
                override fun onSkipToPrevious() = PhoneEngine.press("chdown")
                override fun onStop() = PhoneEngine.stopPlay()
            })
            isActive = true
        }
        wake = getSystemService(android.os.PowerManager::class.java)?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "tivibro:playing")?.apply { setReferenceCounted(false) }
        scope.launch { PhoneEngine.play.collect { show(it) } }
    }

    // A button of the notification (Android 12 and older draw these; newer ones take the session's).
    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        i?.getStringExtra(KEY)?.let { if (it == "stop") PhoneEngine.stopPlay() else PhoneEngine.press(it) }
        show(PhoneEngine.play.value)
        return START_NOT_STICKY
    }

    private fun button(key: String, icon: Int, label: String): Notification.Action {
        val p = PendingIntent.getService(this, key.hashCode(), Intent(this, PhonePlayService::class.java).putExtra(KEY, key), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon), PhoneEngine.words(label), p).build()
    }

    /* The session and the notification as things are now.  Nothing on: ended, but only after a few seconds, since a
       channel change stops one video before it starts the next, and Android refuses a new start with the app left. */
    private fun show(s: PhonePlay) {
        val ses = session ?: return
        if (s.on || s.open) { ending?.cancel(); ending = null }
        else if (ending == null) ending = scope.launch { delay(5000); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
        val w = PhoneEngine.words
        val title = s.title.ifBlank { "TiviBro" }
        val sub = if (s.askData) w("Play over mobile data?") else s.sub
        ses.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putString(MediaMetadata.METADATA_KEY_ARTIST, sub).build())
        val can = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
            (if (s.live) PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS else 0L)
        val st = if (s.playing) PlaybackState.STATE_PLAYING else if (s.buffering) PlaybackState.STATE_BUFFERING else PlaybackState.STATE_PAUSED
        ses.setPlaybackState(PlaybackState.Builder().setActions(can).setState(st, PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (s.playing) 1f else 0f).build())
        // The page's own clockwork (a channel that has to be opened again) goes on with the screen off, for an hour at most a time.
        if (s.playing || s.buffering) { if (wake?.isHeld != true) wake?.acquire(60 * 60_000L) } else if (wake?.isHeld == true) wake?.release()
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let { PendingIntent.getActivity(this, 1, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        val b = Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(title).setContentText(sub)
            .setContentIntent(open).setOngoing(s.playing).setVisibility(Notification.VISIBILITY_PUBLIC).setCategory(Notification.CATEGORY_TRANSPORT)
        if (s.live) b.addAction(button("chdown", android.R.drawable.ic_media_previous, "Channel down"))
        b.addAction(if (s.playing) button("playpause", android.R.drawable.ic_media_pause, "Pause") else button("playpause", android.R.drawable.ic_media_play, "Play"))
        if (s.live) b.addAction(button("chup", android.R.drawable.ic_media_next, "Channel up"))
        b.addAction(button("stop", android.R.drawable.ic_menu_close_clear_cancel, "Stop"))
        b.setStyle(Notification.MediaStyle().setMediaSession(ses.sessionToken).setShowActionsInCompactView(*(if (s.live) intArrayOf(0, 1, 2) else intArrayOf(0, 1))))
        try {
            if (!shown) {
                if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE, b.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(NOTE, b.build())
                shown = true
            } else getSystemService(NotificationManager::class.java).notify(NOTE, b.build())
        } catch (e: Exception) { Log.w(TAG, "could not show what plays", e) }
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        session?.release(); session = null
        if (wake?.isHeld == true) wake?.release()
        super.onDestroy()
    }
}
