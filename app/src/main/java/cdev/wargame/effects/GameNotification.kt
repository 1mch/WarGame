package cdev.wargame.effects

import android.graphics.Color
import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2
import kotlin.math.exp

/**
 * Floating in-game notification badge rendered on the battlefield canvas.
 * Supports background/text colors, rounded or sharp corners, padding, velocity + friction,
 * delay, hold duration before fading, fade duration + easing, pop-in scale animation, and optional border.
 */
class GameNotification(
    val text: String,
    startX: Float,
    startY: Float,
    val backgroundColor: Int = GameConfig.COLOR_DISPATCH_NOTIF_BG,
    val textColor: Int = GameConfig.COLOR_DISPATCH_NOTIF_TEXT,
    val textSize: Float = GameConfig.DISPATCH_NOTIF_TEXT_SIZE,
    val roundedCorners: Boolean = GameConfig.DISPATCH_NOTIF_ROUNDED,
    val cornerRadius: Float = GameConfig.DISPATCH_NOTIF_CORNER_RADIUS,
    val paddingX: Float = GameConfig.DISPATCH_NOTIF_PADDING_X,
    val paddingY: Float = GameConfig.DISPATCH_NOTIF_PADDING_Y,
    var velocity: Vector2 = Vector2(0f, GameConfig.DISPATCH_NOTIF_VELOCITY_Y),
    val friction: Float = GameConfig.DISPATCH_NOTIF_FRICTION,
    val holdDurationMs: Float = GameConfig.DISPATCH_NOTIF_HOLD_MS,
    val fadeDurationMs: Float = GameConfig.DISPATCH_NOTIF_FADE_MS,
    val delayMs: Float = 0f,
    val startAlpha: Float = 1f,
    val endAlpha: Float = 0f,
    val backgroundAlpha: Float = GameConfig.DISPATCH_NOTIF_BG_ALPHA,
    val fadeEasing: RingEasing = RingEasing.EASE_OUT_QUAD,
    val popInDurationMs: Float = GameConfig.NOTIFICATION_POP_IN_MS,
    val startScale: Float = GameConfig.NOTIFICATION_START_SCALE,
    val scaleEasing: RingEasing = RingEasing.EASE_OUT_BACK,
    val borderColor: Int? = null,
    val borderWidth: Float = 0f,
    val bold: Boolean = true
) {
    var position: Vector2 = Vector2(startX, startY)
    private var totalElapsedMs: Float = 0f

    val activeAgeMs: Float
        get() = (totalElapsedMs - delayMs).coerceAtLeast(0f)

    val isVisible: Boolean
        get() = totalElapsedMs >= delayMs && !isDead

    val isDead: Boolean
        get() = totalElapsedMs >= delayMs + holdDurationMs.coerceAtLeast(0f) + fadeDurationMs.coerceAtLeast(1f)

    val currentAlphaFraction: Float
        get() {
            val age = activeAgeMs
            val hold = holdDurationMs.coerceAtLeast(0f)
            if (age <= hold) return startAlpha.coerceIn(0f, 1f)
            val fadeDur = fadeDurationMs.coerceAtLeast(1f)
            val t = ((age - hold) / fadeDur).coerceIn(0f, 1f)
            val eased = fadeEasing.apply(t)
            return (startAlpha + (endAlpha - startAlpha) * eased).coerceIn(0f, 1f)
        }

    val currentScale: Float
        get() {
            if (popInDurationMs <= 0f) return 1f
            val t = (activeAgeMs / popInDurationMs).coerceIn(0f, 1f)
            val eased = scaleEasing.apply(t)
            return (startScale + (1f - startScale) * eased).coerceAtLeast(0.1f)
        }

    fun update(dtMs: Float) {
        totalElapsedMs += dtMs
        if (totalElapsedMs < delayMs) return

        val dtSec = dtMs / 1000f
        if (velocity.x != 0f || velocity.y != 0f) {
            position = Vector2(
                position.x + velocity.x * dtSec,
                position.y + velocity.y * dtSec
            )
            if (friction > 0f) {
                val damp = exp((-friction * dtSec).toDouble()).toFloat()
                velocity = Vector2(velocity.x * damp, velocity.y * damp)
            }
        }
    }
}

class NotificationSystem {

    val notifications = mutableListOf<GameNotification>()

    fun spawn(notification: GameNotification) {
        if (!GameConfig.NOTIFICATIONS_ENABLED) return
        notifications.add(notification)
        val overflow = notifications.size - GameConfig.NOTIFICATION_MAX_COUNT
        if (overflow > 0) {
            notifications.subList(0, overflow).clear()
        }
    }

    /**
     * Convenience helper for spawning a floating notification with a uniform [padding].
     */
    fun spawnBadge(
        text: String,
        x: Float,
        y: Float,
        backgroundColor: Int = GameConfig.COLOR_DISPATCH_NOTIF_BG,
        textColor: Int = GameConfig.COLOR_DISPATCH_NOTIF_TEXT,
        textSize: Float = GameConfig.DISPATCH_NOTIF_TEXT_SIZE,
        roundedCorners: Boolean = GameConfig.DISPATCH_NOTIF_ROUNDED,
        cornerRadius: Float = GameConfig.DISPATCH_NOTIF_CORNER_RADIUS,
        padding: Float = GameConfig.DISPATCH_NOTIF_PADDING_Y,
        paddingX: Float = padding * 1.8f,
        paddingY: Float = padding,
        velocity: Vector2 = Vector2(0f, GameConfig.DISPATCH_NOTIF_VELOCITY_Y),
        friction: Float = GameConfig.DISPATCH_NOTIF_FRICTION,
        holdDurationMs: Float = GameConfig.DISPATCH_NOTIF_HOLD_MS,
        fadeDurationMs: Float = GameConfig.DISPATCH_NOTIF_FADE_MS,
        borderColor: Int? = Color.TRANSPARENT,
        borderWidth: Float = 0f
    ) {
        spawn(
            GameNotification(
                text = text,
                startX = x,
                startY = y,
                backgroundColor = backgroundColor,
                textColor = textColor,
                textSize = textSize,
                roundedCorners = roundedCorners,
                cornerRadius = cornerRadius,
                paddingX = paddingX,
                paddingY = paddingY,
                velocity = velocity,
                friction = friction,
                holdDurationMs = holdDurationMs,
                fadeDurationMs = fadeDurationMs,
                borderColor = borderColor?.takeIf { it != Color.TRANSPARENT },
                borderWidth = borderWidth
            )
        )
    }

    fun update(dtMs: Float) {
        if (notifications.isEmpty()) return
        val iter = notifications.iterator()
        while (iter.hasNext()) {
            val n = iter.next()
            n.update(dtMs)
            if (n.isDead) {
                iter.remove()
            }
        }
    }

    fun clear() {
        notifications.clear()
    }
}
