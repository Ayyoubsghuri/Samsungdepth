package com.depthclock.media

import android.app.PendingIntent
import android.content.ComponentName
import android.content.ContentUris
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Size
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val shuffle: Boolean = false,
    /** One of Player.REPEAT_MODE_OFF / _ALL / _ONE. */
    val repeat: Int = 0,
) {
    fun positionNow(): Long {
        if (!playing) return positionMs
        val p = positionMs + ((SystemClock.elapsedRealtime() - updatedAt) * speed).toLong()
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }
}

/**
 * Connects to the Aurora music player's media session (a public, permission-free API) while a
 * lock screen is showing, and exposes the current song as a [Track] plus transport controls.
 *
 * Reading *any* app's music would need notification access, which Play Protect blocks for
 * apps installed from an APK, so this talks to Aurora directly instead.
 */
object NowPlaying {
    const val PLAYER_PACKAGE = "com.aurora.player"
    private val PLAYER_SERVICE = ComponentName(PLAYER_PACKAGE, "com.aurora.player.playback.PlaybackService")

    private val _track = MutableStateFlow<Track?>(null)
    val track: StateFlow<Track?> = _track.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var users = 0
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var appContext: Context? = null
    private var artJob: Job? = null
    private var artUri: Uri? = null
    private var art: Bitmap? = null

    fun isPlayerInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PLAYER_PACKAGE, 0) }.isSuccess

    /** Call from the main thread when a screen that shows music appears; pair with [release]. */
    fun acquire(context: Context) {
        users++
        if (future != null) return
        val app = context.applicationContext
        appContext = app
        if (!isPlayerInstalled(app)) return
        val f = MediaController.Builder(app, SessionToken(app, PLAYER_SERVICE)).buildAsync()
        future = f
        f.addListener({
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            if (future !== f) { c.release(); return@addListener }
            controller = c
            c.addListener(listener)
            publish()
        }, { scope.launch { it.run() } })
    }

    fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users > 0) return
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        _track.value = null
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish()
    }

    private fun publish() {
        val c = controller
        if (c == null || !c.isConnected || c.currentMediaItem == null ||
            c.playbackState == Player.STATE_IDLE || c.playbackState == Player.STATE_ENDED
        ) {
            _track.value = null
            return
        }
        val m = c.mediaMetadata
        loadArt(m.artworkUri, m.artworkData, c.currentMediaItem?.mediaId)
        _track.value = Track(
            title = (m.title ?: m.displayTitle ?: "").toString(),
            artist = (m.artist ?: m.albumArtist ?: "").toString(),
            art = art,
            durationMs = c.duration.takeIf { it != C.TIME_UNSET } ?: 0L,
            positionMs = c.currentPosition,
            updatedAt = SystemClock.elapsedRealtime(),
            speed = if (c.isPlaying) c.playbackParameters.speed else 0f,
            playing = c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING),
            packageName = PLAYER_PACKAGE,
            sessionActivity = c.sessionActivity,
            shuffle = c.shuffleModeEnabled,
            repeat = c.repeatMode,
        )
    }

    /** Album covers come as MediaStore URIs; reading them needs the "Music and audio" permission. */
    private fun loadArt(uri: Uri?, data: ByteArray?, mediaId: String?) {
        val key = uri ?: data?.let { Uri.parse("data:${it.contentHashCode()}") }
            ?: mediaId?.toLongOrNull()?.let { ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it) }
        if (key == artUri) return
        artUri = key
        art = null
        artJob?.cancel()
        val ctx = appContext ?: return
        if (key == null) return
        artJob = scope.launch {
            val bmp = withContext(Dispatchers.IO) { findArt(ctx, uri, data, mediaId) }
            if (artUri == key) {
                art = bmp
                _track.value = _track.value?.copy(art = bmp)
            }
        }
    }

    /** Tries every way to get a cover: embedded data, the album art URI, then the song file itself. */
    private fun findArt(ctx: Context, uri: Uri?, data: ByteArray?, mediaId: String?): Bitmap? {
        val cr = ctx.contentResolver
        val song = mediaId?.toLongOrNull()?.let { ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it) }
        val attempts = listOf<() -> Bitmap?>(
            { data?.let { BitmapFactory.decodeByteArray(it, 0, it.size) } },
            { if (uri != null && Build.VERSION.SDK_INT >= 29) cr.loadThumbnail(uri, Size(300, 300), null) else null },
            { uri?.let { u -> cr.openInputStream(u)?.use { BitmapFactory.decodeStream(it) } } },
            { if (song != null && Build.VERSION.SDK_INT >= 29) cr.loadThumbnail(song, Size(300, 300), null) else null },
            {
                song?.let { s ->
                    val r = MediaMetadataRetriever()
                    try {
                        r.setDataSource(ctx, s)
                        r.embeddedPicture?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    } finally { r.release() }
                }
            },
        )
        for (a in attempts) runCatching { a() }.getOrNull()?.let { return it }
        return null
    }

    fun playPause() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { controller?.seekToNext() }

    /** Restarts the song if past 3 s, otherwise goes to the previous one (like iOS). */
    fun previous() { controller?.seekToPrevious() }

    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }

    fun cycleRepeat() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun seekTo(ms: Long) { controller?.seekTo(ms) }
}
