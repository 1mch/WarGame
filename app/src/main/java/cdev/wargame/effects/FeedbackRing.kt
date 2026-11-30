package cdev.wargame.effects

import android.graphics.Color
import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow

enum class FeedbackRingStyle {
    STROKE,
    FILL
}

enum class FeedbackRingLayer {
    UNDER_BASES,
    OVERLAY
}

enum class RingEasing {
    LINEAR,
    EASE_IN_QUAD,
    EASE_OUT_QUAD,
    EASE_IN_OUT_QUAD,
    EASE_IN_CUBIC,
    EASE_OUT_CUBIC,
    EASE_IN_OUT_CUBIC,
    EASE_OUT_EXPO,
    EASE_OUT_BACK,
    EASE_IN_OUT_SINE;

    fun apply(rawT: Float): Float {
        val t = rawT.coerceIn(0f, 1f)
        return when (this) {
            LINEAR -> t
            EASE_IN_QUAD -> t * t
            EASE_OUT_QUAD -> 1f - (1f - t) * (1f - t)
            EASE_IN_OUT_QUAD -> if (t < 0.5f) 2f * t * t else 1f - (-2f * t + 2f).pow(2) / 2f
            EASE_IN_CUBIC -> t * t * t
            EASE_OUT_CUBIC -> {
                val inv = 1f - t
                1f - inv * inv * inv
            }
            EASE_IN_OUT_CUBIC -> if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f
            EASE_OUT_EXPO -> if (t >= 1f) 1f else 1f - 2f.pow(-10f * t)
            EASE_OUT_BACK -> {
                val c1 = 1.70158f
                val c3 = c1 + 1f
                val u = t - 1f
                1f + c3 * u * u * u + c1 * u * u
            }
            EASE_IN_OUT_SINE -> (-(cos(PI * t) - 1.0) / 2.0).toFloat()
        }
    }
}

/**
 * Highly configurable animated ring visual effect (stroke or fill) with independent
 * delay, lifetime, motion (velocity + friction), and per-property easings.
 */
class FeedbackRing(
    startX: Float,
    startY: Float,
    val startRadius: Float,
    val endRadius: Float,
    val durationMs: Float = GameConfig.FEEDBACK_RING_DEFAULT_DURATION_MS,
    val delayMs: Float = 0f,
    val radiusDurationMs: Float = durationMs,
    val alphaDurationMs: Float = durationMs,
    val colorDurationMs: Float = durationMs,
    val strokeWidthDurationMs: Float = durationMs,
    val startAlpha: Float = 1f,
    val endAlpha: Float = 0f,
    val startColor: Int = Color.WHITE,
    val endColor: Int = startColor,
    val radiusEasing: RingEasing = RingEasing.EASE_OUT_CUBIC,
    val alphaEasing: RingEasing = RingEasing.EASE_OUT_QUAD,
    val colorEasing: RingEasing = RingEasing.LINEAR,
    val strokeWidthEasing: RingEasing = RingEasing.EASE_OUT_QUAD,
    var velocity: Vector2 = Vector2(0f, 0f),
    val friction: Float = 0f,
    val style: FeedbackRingStyle = FeedbackRingStyle.STROKE,
    val startStrokeWidth: Float = GameConfig.FEEDBACK_RING_DEFAULT_STROKE_WIDTH,
    val endStrokeWidth: Float = 0.5f,
    val layer: FeedbackRingLayer = FeedbackRingLayer.OVERLAY,
    val followPosition: (() -> Vector2)? = null
) {
    var position: Vector2 = Vector2(startX, startY)
    private var totalElapsedMs: Float = 0f

    val activeAgeMs: Float
        get() = (totalElapsedMs - delayMs).coerceAtLeast(0f)

    val isVisible: Boolean
        get() = totalElapsedMs >= delayMs && !isDead

    val isDead: Boolean
        get() = totalElapsedMs >= delayMs + durationMs.coerceAtLeast(1f)

    val currentRadius: Float
        get() {
            val t = progress(activeAgeMs, radiusDurationMs)
            return lerp(startRadius, endRadius, radiusEasing.apply(t)).coerceAtLeast(0f)
        }

    val currentAlpha: Int
        get() {
            val t = progress(activeAgeMs, alphaDurationMs)
            val a = lerp(startAlpha, endAlpha, alphaEasing.apply(t)).coerceIn(0f, 1f)
            return (a * 255f).toInt().coerceIn(0, 255)
        }

    val currentColor: Int
        get() {
            if (startColor == endColor) return startColor
            val t = colorEasing.apply(progress(activeAgeMs, colorDurationMs)).coerceIn(0f, 1f)
            val r = lerp(Color.red(startColor).toFloat(), Color.red(endColor).toFloat(), t).toInt().coerceIn(0, 255)
            val g = lerp(Color.green(startColor).toFloat(), Color.green(endColor).toFloat(), t).toInt().coerceIn(0, 255)
            val b = lerp(Color.blue(startColor).toFloat(), Color.blue(endColor).toFloat(), t).toInt().coerceIn(0, 255)
            return Color.rgb(r, g, b)
        }

    val currentStrokeWidth: Float
        get() {
            val t = progress(activeAgeMs, strokeWidthDurationMs)
            return lerp(startStrokeWidth, endStrokeWidth, strokeWidthEasing.apply(t)).coerceAtLeast(0f)
        }

    fun update(dtMs: Float) {
        totalElapsedMs += dtMs
        if (totalElapsedMs < delayMs) return

        val follower = followPosition
        if (follower != null) {
            position = follower()
            return
        }

        if (velocity.x != 0f || velocity.y != 0f) {
            val dtSec = dtMs / 1000f
            position = Vector2(
                position.x + velocity.x * dtSec,
                position.y + velocity.y * dtSec
            )
            if (friction > 0f) {
                val damping = exp((-friction * dtSec).toDouble()).toFloat()
                velocity = Vector2(velocity.x * damping, velocity.y * damping)
                if (velocity.x * velocity.x + velocity.y * velocity.y < 0.01f) {
                    velocity = Vector2(0f, 0f)
                }
            }
        }
    }

    private fun progress(age: Float, dur: Float): Float {
        if (dur <= 0f) return 1f
        return (age / dur).coerceIn(0f, 1f)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}

/**
 * Manages active [FeedbackRing] instances on the battlefield.
 */
class FeedbackRingSystem {
    val rings = ArrayDeque<FeedbackRing>(64)

    fun spawn(ring: FeedbackRing) {
        if (!GameConfig.FEEDBACK_RINGS_ENABLED) return
        rings.addLast(ring)
        val maxCap = GameConfig.FEEDBACK_RING_MAX_COUNT.coerceAtLeast(1)
        while (rings.size > maxCap) {
            rings.removeFirst()
        }
    }

    fun update(dtMs: Float) {
        if (rings.isEmpty()) return
        var anyDead = false
        for (ring in rings) {
            ring.update(dtMs)
            if (ring.isDead) anyDead = true
        }
        if (anyDead) {
            rings.removeAll { it.isDead }
        }
    }

    fun clear() {
        rings.clear()
    }
}
