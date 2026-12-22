package com.nimbus.launcher.media

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.nimbus.launcher.Launcher
import com.nimbus.launcher.service.BadgeService
import java.util.concurrent.CopyOnWriteArrayList

/**
 * One shared "Now Playing" source for the Dynamic Island, the Music widget and Control Center.
 * It listens only while something is subscribed (no listeners = no callbacks, no CPU), and keeps
 * one downscaled album-art bitmap instead of the full-size artwork apps publish.
 */
object NowPlaying {
    class Track(
        val pkg: String,
        val title: String,
        val artist: String,
        val art: Bitmap?,
        val playing: Boolean,
        val duration: Long,
        private val position: Long,
        private val updated: Long,
        private val speed: Float
    ) {
        /** Current playback position, extrapolated from the last state update. */
        fun positionNow(): Long {
            if (!playing) return position
            val p = position + ((SystemClock.elapsedRealtime() - updated) * speed).toLong()
            return if (duration > 0) p.coerceIn(0, duration) else p.coerceAtLeast(0)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private var appCtx: Context? = null
    private var msm: MediaSessionManager? = null
    private var controller: MediaController? = null
    private var artKey: Any? = null
    private var artSmall: Bitmap? = null
    private var listening = false

    @Volatile var track: Track? = null
        private set

    val available: Boolean get() = listening

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> pick(list) }
    private val cb = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = refresh()
        override fun onMetadataChanged(metadata: MediaMetadata?) = refresh()
        override fun onSessionDestroyed() = pick(sessions())
    }

    fun addListener(ctx: Context, l: () -> Unit) {
        listeners.addIfAbsent(l)
        appCtx = ctx.applicationContext
        if (!listening) start()
    }

    fun removeListener(l: () -> Unit) {
        listeners.remove(l)
        if (listeners.isEmpty()) stop()
    }

    /** Call after notification access is granted (listening needs it). */
    fun retry() { if (!listening && listeners.isNotEmpty()) start() }

    private fun component(c: Context) = ComponentName(c, BadgeService::class.java)

    private fun start() {
        val c = appCtx ?: return
        try {
            val m = c.getSystemService(MediaSessionManager::class.java) ?: return
            m.addOnActiveSessionsChangedListener(sessionsListener, component(c), main)
            msm = m
            listening = true
            pick(m.getActiveSessions(component(c)))
        } catch (e: SecurityException) {
            listening = false // notification access not granted yet
        } catch (e: Exception) {
            listening = false
        }
    }

    private fun stop() {
        try { msm?.removeOnActiveSessionsChangedListener(sessionsListener) } catch (_: Exception) {}
        controller?.unregisterCallback(cb)
        controller = null
        listening = false
        track = null
        artSmall = null
        artKey = null
    }

    private fun sessions(): List<MediaController> = try {
        val c = appCtx
        if (c == null) emptyList() else msm?.getActiveSessions(component(c)) ?: emptyList()
    } catch (e: Exception) { emptyList() }

    private fun pick(list: List<MediaController>?) {
        val l = list ?: emptyList()
        val best = l.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: l.firstOrNull { it.sessionToken == controller?.sessionToken }
            ?: appCtx?.let { c -> MusicApp.pkg(c) }?.let { p -> l.firstOrNull { it.packageName == p } }
            ?: l.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(cb)
            controller = best
            best?.registerCallback(cb, main)
        }
        refresh()
    }

    private fun refresh() {
        val c = controller
        val md = c?.metadata
        val st = c?.playbackState
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        track = if (c == null || md == null || title.isNullOrBlank()) null else {
            val rawArt = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            if (rawArt !== artKey) {
                artKey = rawArt
                artSmall = rawArt?.let { shrink(it) }
            }
            Track(
                pkg = c.packageName,
                title = title,
                artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: "",
                art = artSmall,
                playing = st?.state == PlaybackState.STATE_PLAYING || st?.state == PlaybackState.STATE_BUFFERING,
                duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION),
                position = st?.position ?: 0L,
                updated = st?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
                speed = st?.playbackSpeed?.takeIf { it > 0f } ?: 1f
            )
        }
        for (l in listeners) l()
    }

    /** Album art is often 1000+ px; 192 px is plenty for the island and widget (saves ~4 MB per track). */
    private fun shrink(b: Bitmap): Bitmap? = try {
        val max = 192
        if (b.width <= max && b.height <= max) b.copy(Bitmap.Config.ARGB_8888, false)
        else {
            val s = max.toFloat() / maxOf(b.width, b.height)
            Bitmap.createScaledBitmap(b, (b.width * s).toInt().coerceAtLeast(1), (b.height * s).toInt().coerceAtLeast(1), true)
        }
    } catch (e: Exception) { null }

    fun playPause() {
        val tc = controller?.transportControls ?: return
        if (track?.playing == true) tc.pause() else tc.play()
    }

    fun next() { controller?.transportControls?.skipToNext() }
    fun previous() { controller?.transportControls?.skipToPrevious() }
    fun seekTo(ms: Long) { controller?.transportControls?.seekTo(ms) }

    /** Opens the playing app (its session activity, or its launcher activity). */
    fun open(ctx: Context): Boolean {
        val c = controller ?: return false
        if (ctx is Launcher && ctx.lockedApp(c.packageName) != null) { ctx.withAppLock(c.packageName) { start(ctx, c) }; return true }
        return start(ctx, c)
    }

    private fun start(ctx: Context, c: MediaController): Boolean {
        val pi = c.sessionActivity
        if (pi != null) {
            try {
                if (Build.VERSION.SDK_INT >= 34) {
                    val o = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    pi.send(ctx, 0, null, null, null, null, o.toBundle())
                } else pi.send()
                return true
            } catch (_: Exception) {}
        }
        val i = ctx.packageManager.getLaunchIntentForPackage(c.packageName) ?: return false
        return try { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (e: Exception) { false }
    }
}
