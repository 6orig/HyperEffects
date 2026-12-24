package com.hypereffects.app.island

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import kotlin.math.abs
import androidx.core.graphics.drawable.toBitmap

/** Reads notifications, which is also how timers from the clock app and music players are followed. */
class IslandListener : NotificationListenerService() {
    private var sessions: MediaSessionManager? = null
    private val watched = mutableMapOf<MediaController, MediaController.Callback>()
    private val onSessions = MediaSessionManager.OnActiveSessionsChangedListener { watch(it.orEmpty()) }

    override fun onListenerConnected() {
        running = this
        val me = ComponentName(this, IslandListener::class.java)
        sessions = getSystemService(MediaSessionManager::class.java).also {
            runCatching {
                it.addOnActiveSessionsChangedListener(onSessions, me)
                watch(it.getActiveSessions(me))
            }
        }
        scan()
    }

    override fun onListenerDisconnected() {
        running = null
        sessions?.removeOnActiveSessionsChangedListener(onSessions)
        watch(emptyList())
    }

    private fun scan() {
        runCatching { activeNotifications?.forEach { handle(it, fresh = false) } }
        watched.keys.forEach(::media)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn, fresh = true)

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        Island.remove(sbn.key)
    }

    private fun label(pkg: String) = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault("")

    private fun appIcon(pkg: String): Bitmap? = runCatching { packageManager.getApplicationIcon(pkg).small() }.getOrNull()

    private fun Drawable.small() = toBitmap(96, 96)

    private fun handle(sbn: StatusBarNotification, fresh: Boolean) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val x = n.extras
        if (x.containsKey(Notification.EXTRA_MEDIA_SESSION)) return // music is followed through its session
        if (n.visibility == Notification.VISIBILITY_SECRET) return
        val title = x.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = x.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val app = label(sbn.packageName)
        val actions = n.actions.orEmpty().take(4).map { a ->
            IslandAction(a.title?.toString().orEmpty(), keepOpen = true) { runCatching { a.actionIntent.send() } }
        }
        val open: (() -> Unit)? = n.contentIntent?.let { pi -> { runCatching { pi.send() } } }
        val clock = sbn.packageName.contains("clock", true) || n.category == Notification.CATEGORY_STOPWATCH

        if (clock && n.category != Notification.CATEGORY_ALARM || x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && n.category != Notification.CATEGORY_CALL) {
            val time = liveTime(n, title, body)
            if (time != null) {
                val watch = !time.countDown
                Island.post(
                    IslandEvent(
                        if (watch) Kind.STOPWATCH else Kind.TIMER, title.ifEmpty { if (watch) "Stopwatch" else "Timer" }, body.ifEmpty { app },
                        key = sbn.key, ongoing = true, time = time, actions = actions, open = open,
                    ),
                )
                return
            }
        }
        val kind = when {
            n.category == Notification.CATEGORY_CALL -> if (n.fullScreenIntent != null) Kind.CALL else Kind.ONGOING_CALL
            n.category == Notification.CATEGORY_ALARM -> Kind.ALARM
            n.category == Notification.CATEGORY_NAVIGATION -> Kind.NAVIGATION
            n.category == Notification.CATEGORY_MESSAGE -> Kind.MESSAGE
            n.category == Notification.CATEGORY_EMAIL -> Kind.EMAIL
            n.category == Notification.CATEGORY_REMINDER || n.category == Notification.CATEGORY_EVENT -> Kind.REMINDER
            x.getInt(Notification.EXTRA_PROGRESS_MAX) > 0 -> Kind.PROGRESS
            sbn.isOngoing -> return
            else -> Kind.NOTIFICATION
        }
        // Old notifications aren't news when the island starts.
        val lasting = kind in setOf(Kind.CALL, Kind.ONGOING_CALL, Kind.ALARM, Kind.NAVIGATION, Kind.PROGRESS) && sbn.isOngoing
        if (!fresh && !lasting) return
        val max = x.getInt(Notification.EXTRA_PROGRESS_MAX)
        val level = if (max > 0) x.getInt(Notification.EXTRA_PROGRESS) / max.toFloat() else null
        Island.post(
            IslandEvent(
                kind, title.ifEmpty { app }, body, key = sbn.key, ongoing = lasting, level = level,
                trailing = level?.let { "${(it * 100).toInt()}%" } ?: app, actions = actions, icon = appIcon(sbn.packageName), open = open,
            ),
        )
    }

    /** From the standard chronometer fields, or else from the chronometer inside a custom layout. */
    private fun liveTime(n: Notification, title: String, body: String): LiveTime? {
        val x = n.extras
        if (x.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)) return LiveTime(n.`when`, x.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
        @Suppress("DEPRECATION")
        val views = n.contentView ?: n.headsUpContentView ?: n.bigContentView
        val words = n.actions.orEmpty().joinToString(" ") { it.title?.toString().orEmpty() }.lowercase()
        // A stopped chronometer looks like a running one, so the Resume button is what gives a pause away.
        val paused = listOf("resume", "start", "继续", "繼續", "استئناف").any { it in words }
        val found = views?.let { runCatching { chronometer(it.apply(this, FrameLayout(this))) }.getOrNull() }
        if (found != null) {
            val ahead = found.base - SystemClock.elapsedRealtime()
            return LiveTime(System.currentTimeMillis() + ahead, found.isCountDown, if (paused) abs(ahead) else null)
        }
        // A paused timer has only text, such as "04:59". Without timer buttons a time is just a time of day,
        // as in "Upcoming alarm 7:00".
        if (!paused && n.category != Notification.CATEGORY_STOPWATCH) return null
        val m = Regex("""(\d+:)?\d{1,2}:\d{2}""").find("$title $body") ?: return null
        val seconds = m.value.split(':').fold(0L) { s, p -> s * 60 + p.toLong() }
        return LiveTime(0, countDown = true, frozenMs = seconds * 1000)
    }

    private fun chronometer(v: View): Chronometer? {
        if (v is Chronometer && v.visibility == View.VISIBLE) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) chronometer(v.getChildAt(i))?.let { return it }
        return null
    }

    private fun watch(list: List<MediaController>) {
        for ((c, cb) in watched.toMap()) if (list.none { it.sessionToken == c.sessionToken }) {
            c.unregisterCallback(cb)
            watched.remove(c)
            Island.remove("media:${c.packageName}")
        }
        for (c in list) {
            if (watched.keys.any { it.sessionToken == c.sessionToken }) continue
            val cb = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(state: PlaybackState?) = media(c)
                override fun onMetadataChanged(metadata: MediaMetadata?) = media(c)
                override fun onSessionDestroyed() {
                    Island.remove("media:${c.packageName}")
                }
            }
            c.registerCallback(cb)
            watched[c] = cb
            media(c)
        }
    }

    private fun media(c: MediaController) {
        val key = "media:${c.packageName}"
        val state = c.playbackState?.state
        val data = c.metadata
        val playing = state == PlaybackState.STATE_PLAYING
        if (data == null || (!playing && state != PlaybackState.STATE_PAUSED && state != PlaybackState.STATE_BUFFERING)) {
            Island.remove(key)
            return
        }
        val art = data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: data.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: data.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) ?: appIcon(c.packageName)
        val small = art?.let { Bitmap.createScaledBitmap(it, 96, 96, true) }
        val accent = small?.let {
            val px = IntArray(96 * 96)
            it.copy(Bitmap.Config.ARGB_8888, false).getPixels(px, 0, 96, 0, 0, 96, 96)
            dominantColour(px, Kind.MUSIC.accent.toInt())
        } ?: Kind.MUSIC.accent.toInt()
        val length = data.getLong(MediaMetadata.METADATA_KEY_DURATION)
        val at = c.playbackState?.position ?: 0
        val t = c.transportControls
        Island.post(
            IslandEvent(
                Kind.MUSIC, data.getString(MediaMetadata.METADATA_KEY_TITLE) ?: label(c.packageName),
                data.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(), key = key, ongoing = true, playing = playing,
                art = small, accent = accent, length = length,
                time = LiveTime(System.currentTimeMillis() - at, countDown = false, frozenMs = if (playing) null else at),
                actions = listOf(
                    IslandAction("Previous", Glyph.PREVIOUS, true) { t.skipToPrevious() },
                    IslandAction(if (playing) "Pause" else "Play", if (playing) Glyph.PAUSE else Glyph.PLAY, true) { if (playing) t.pause() else t.play() },
                    IslandAction("Next", Glyph.NEXT, true) { t.skipToNext() },
                ),
                open = c.sessionActivity?.let { pi -> { runCatching { pi.send() } } },
            ),
        )
    }

    companion object {
        @Volatile private var running: IslandListener? = null

        fun rescan() {
            running?.scan()
        }

        fun allowed(context: Context): Boolean =
            androidx.core.app.NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }
}
