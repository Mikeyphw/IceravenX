package io.github.mikeyphw.iceravenx.foundation

import kotlin.math.roundToInt

/** UI values are observations, never synthetic engine state or an exportable native URL. */
object MediaPresentation {
    const val TICKS = 1000
    const val MENU_WINDOW_MS = 2000L
    data class Timeline(val position: Double?, val duration: Double?, val progress: Int?, val seekable: Boolean)
    fun timeline(value: MediaObservation): Timeline {
        val duration = value.duration?.takeIf { it > 0.0 }
        val position = value.position?.let { if (duration == null) it else it.coerceAtMost(duration) }
        val progress = if (duration != null && position != null) ((position / duration) * TICKS).roundToInt() else null
        return Timeline(position, duration, progress, progress != null && value.supports(MediaAction.SEEK))
    }
    fun seek(reviewed: MediaObservation, current: MediaObservation?, progress: Int): Double? {
        if (current == null || current.identity != reviewed.identity || progress !in 0..TICKS) return null
        val t = timeline(reviewed)
        if (!t.seekable || !timeline(current).seekable || current.duration != t.duration) return null
        val seconds = requireNotNull(t.duration) * (progress.toDouble() / TICKS)
        return seconds.takeIf { MediaGate.request(reviewed, current, MediaAction.SEEK, it) == MediaResult.REQUESTED }
    }
    /** Prefer a state-appropriate primary action; retain every other supported transport action. */
    fun transport(value: MediaObservation): List<MediaAction> {
        val primary = if (value.playback == MediaPlayback.PLAYING) MediaAction.PAUSE else MediaAction.PLAY
        val other = if (primary == MediaAction.PLAY) MediaAction.PAUSE else MediaAction.PLAY
        return listOf(MediaAction.PREVIOUS, primary, MediaAction.NEXT, other, MediaAction.STOP).filter(value::supports)
    }
    fun columns(widthDp: Int, fontScale: Float): Int = if (widthDp >= 360 && fontScale.isFinite() && fontScale in 0f..1.15f) 2 else 1
    fun clock(seconds: Double?): String {
        if (seconds == null || !seconds.isFinite() || seconds < 0 || seconds >= 360_000_000.0) return "Unknown"
        val total = seconds.toLong()
        val s = (total % 60).toString().padStart(2, '0')
        val minutes = total / 60
        return if (minutes < 60) "$minutes:$s" else "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}:$s"
    }
    fun pendingMenuValid(start: Long, now: Long, same: Boolean, ready: Boolean): Boolean =
        start >= 0 && now >= start && now - start <= MENU_WINDOW_MS && same && ready
}

/** Public, navigation-only intent. It conveys no browser or media data. */
object MediaPresentationRoute {
    const val ACTION = "io.github.mikeyphw.iceravenx.action.MEDIA_SETTINGS"
    fun initial(action: String?): SettingsSection = if (action == ACTION) SettingsSection.MEDIA else SettingsSection.OVERVIEW
}
