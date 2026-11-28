package com.depthclock.media

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Track(
    val title: String,
    val artist: String,
    val art: Bitmap?,
    val durationMs: Long,
    val positionMs: Long,
    /** [SystemClock.elapsedRealtime] when [positionMs] was reported. */
    val updatedAt: Long,
    val speed: Float,
    val playing: Boolean,
    val packageName: String,
    val sessionActivity: PendingIntent?,
) {
    fun positionNow(): Long {
        if (!playing) return positionMs
        val p = positionMs + ((SystemClock.elapsedRealtime() - updatedAt) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }
}

/**
 * Follows the media session of whatever app is playing music (Aurora, Spotify, YouTube Music...)
 * and exposes it as a [Track], plus transport controls for the lock screen card.
 */
object NowPlaying {
    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track.asStateFlow()

    private val main = Handler(Looper.getMainLooper())
    private var manager: MediaSessionManager? = null
    private var controller: MediaController? = null
    private var component: ComponentName? = null
    private var listening = false

    fun hasAccess(context: Context): Boolean {
        val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
        val me = ComponentName(context, MediaListenerService::class.java)
        return flat.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    /** Safe to call repeatedly; does nothing until notification access is granted. */
    fun start(context: Context) {
        val app = context.applicationContext
        if (listening || !hasAccess(app)) return
        val msm = app.getSystemService(MediaSessionManager::class.java) ?: return
        val component = ComponentName(app, MediaListenerService::class.java)
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, component, main)
            manager = msm
            this.component = component
            listening = true
            pick(msm.getActiveSessions(component))
        } catch (_: SecurityException) {
            listening = false
        }
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { pick(it.orEmpty()) }

    private fun pick(sessions: List<MediaController>) {
        val best = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controller?.takeIf { cur -> sessions.any { it.sessionToken == cur.sessionToken } }
            ?: sessions.firstOrNull { it.metadata != null && it.playbackState?.state == PlaybackState.STATE_PAUSED }
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = best
            best?.registerCallback(callback, main)
        }
        publish()
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            // Another app may have started playing while this one paused.
            val msm = manager
            val cn = component
            if (state?.state != PlaybackState.STATE_PLAYING && msm != null && cn != null) {
                runCatching { pick(msm.getActiveSessions(cn)) }.onFailure { publish() }
            } else publish()
        }
        override fun onSessionDestroyed() {
            controller?.unregisterCallback(this)
            controller = null
            publish()
        }
    }

    private fun publish() {
        val c = controller
        val m = c?.metadata
        val s = c?.playbackState
        val active = s?.state == PlaybackState.STATE_PLAYING ||
            s?.state == PlaybackState.STATE_PAUSED || s?.state == PlaybackState.STATE_BUFFERING
        if (c == null || m == null || !active) {
            _track.value = null
            return
        }
        val title = m.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: m.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        _track.value = Track(
            title = title,
            artist = artist,
            art = art,
            durationMs = m.getLong(MediaMetadata.METADATA_KEY_DURATION),
            positionMs = s!!.position,
            updatedAt = s.lastPositionUpdateTime.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
            speed = if (s.state == PlaybackState.STATE_PLAYING) s.playbackSpeed.takeIf { it != 0f } ?: 1f else 0f,
            playing = s.state == PlaybackState.STATE_PLAYING || s.state == PlaybackState.STATE_BUFFERING,
            packageName = c.packageName,
            sessionActivity = c.sessionActivity,
        )
    }

    fun playPause() {
        val t = controller?.transportControls ?: return
        if (_track.value?.playing == true) t.pause() else t.play()
    }

    fun next() { controller?.transportControls?.skipToNext() }

    /** Like iOS: restart the song if past 3 s, otherwise go to the previous one. */
    fun previous() {
        val c = controller ?: return
        if ((_track.value?.positionNow() ?: 0) > 3000) c.transportControls.seekTo(0)
        else c.transportControls.skipToPrevious()
    }

    fun seekTo(ms: Long) { controller?.transportControls?.seekTo(ms) }
}
