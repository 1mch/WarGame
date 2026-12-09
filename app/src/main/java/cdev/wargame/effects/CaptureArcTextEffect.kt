package cdev.wargame.effects

import cdev.wargame.core.GameConfig
import cdev.wargame.entities.Base

class CaptureArcText(
    val base: Base,
    val text: String,
    val color: Int
) {
    var elapsedMs: Float = 0f
        private set

    val letterCount: Int = text.length
    val enterStaggerMs: Float = GameConfig.CAPTURE_ARC_TEXT_LETTER_STAGGER_MS.coerceAtLeast(0f)
    val enterTravelMs: Float = GameConfig.CAPTURE_ARC_TEXT_LETTER_TRAVEL_MS.coerceAtLeast(1f)
    val holdMs: Float = GameConfig.CAPTURE_ARC_TEXT_HOLD_MS.coerceAtLeast(0f)
    val glintDurationMs: Float = GameConfig.CAPTURE_ARC_TEXT_GLINT_DURATION_MS.coerceAtLeast(1f)
    val exitStaggerMs: Float = GameConfig.CAPTURE_ARC_TEXT_EXIT_STAGGER_MS.coerceAtLeast(0f)
    val exitDurationMs: Float = GameConfig.CAPTURE_ARC_TEXT_EXIT_DURATION_MS.coerceAtLeast(1f)

    val allArrivedMs: Float = (letterCount - 1).coerceAtLeast(0) * enterStaggerMs + enterTravelMs
    val exitBaseStartMs: Float = allArrivedMs + holdMs
    private val totalDurationMs: Float =
        exitBaseStartMs + (letterCount - 1).coerceAtLeast(0) * exitStaggerMs + exitDurationMs

    val isFinished: Boolean
        get() = elapsedMs >= totalDurationMs

    fun update(dtMs: Float) {
        elapsedMs += dtMs
    }

    /**
     * Progress of the slow CCW drift during the hold phase (0f..1f).
     */
    fun getHoldDriftFraction(): Float {
        if (holdMs <= 0f || elapsedMs <= allArrivedMs) return 0f
        return ((elapsedMs - allArrivedMs) / holdMs).coerceIn(0f, 1f)
    }

    /**
     * Progress of the white glint sweep across letters right after the word completes (-1f if inactive).
     */
    fun getGlintProgress(): Float {
        val dt = elapsedMs - allArrivedMs
        if (dt < 0f || dt > glintDurationMs) return -1f
        return (dt / glintDurationMs).coerceIn(0f, 1f)
    }
}

class CaptureArcTextSystem {
    val items = mutableListOf<CaptureArcText>()

    fun spawn(base: Base, text: String, color: Int) {
        if (text.isEmpty()) return
        // Replace any active arc text on the same base so letters never overlap
        items.removeAll { it.base === base }
        items.add(CaptureArcText(base = base, text = text, color = color))
    }

    fun update(dtMs: Float) {
        if (items.isEmpty()) return
        val iter = items.iterator()
        while (iter.hasNext()) {
            val item = iter.next()
            item.update(dtMs)
            if (item.isFinished) {
                iter.remove()
            }
        }
    }

    fun clear() {
        items.clear()
    }
}
