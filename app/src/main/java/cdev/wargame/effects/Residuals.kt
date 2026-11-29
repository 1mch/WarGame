package cdev.wargame.effects

import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * A single small colored square left on the battlefield when a unit is destroyed in a clash.
 * Sprays outward with smooth friction and then settles permanently on the floor.
 */
class ResidualPiece(
    var position: Vector2,
    var velocity: Vector2,
    val color: Int,
    val size: Float,
    var angleDeg: Float,
    var rotationSpeedDeg: Float
) {
    var isSettled: Boolean = false

    fun update(dtSec: Float) {
        if (isSettled) return
        position = Vector2(
            position.x + velocity.x * dtSec,
            position.y + velocity.y * dtSec
        )
        angleDeg += rotationSpeedDeg * dtSec

        // Frame-rate independent exponential friction so splash distance is identical at 60/120 FPS
        val damping = exp((-GameConfig.RESIDUAL_DRAG * dtSec).toDouble()).toFloat()
        velocity = Vector2(velocity.x * damping, velocity.y * damping)
        rotationSpeedDeg *= damping

        if (velocity.x * velocity.x + velocity.y * velocity.y < 2.25f) {
            velocity = Vector2(0f, 0f)
            rotationSpeedDeg = 0f
            isSettled = true
        }
    }
}

/**
 * Manages persistent battlefield residual marks spawned when units clash and destroy each other.
 */
class Residuals {
    val pieces = ArrayDeque<ResidualPiece>(256)

    fun spawnForDestroyedUnit(pos: Vector2, color: Int) {
        if (!GameConfig.RESIDUALS_ENABLED) return

        val minCount = GameConfig.RESIDUAL_COUNT_MIN.coerceAtLeast(1)
        val maxCount = GameConfig.RESIDUAL_COUNT_MAX.coerceAtLeast(minCount)
        val count = if (minCount == maxCount) minCount else Random.nextInt(minCount, maxCount + 1)

        val minSize = GameConfig.RESIDUAL_SIZE_MIN.coerceAtLeast(0.4f)
        val maxSize = GameConfig.RESIDUAL_SIZE_MAX.coerceAtLeast(minSize)
        val minSpeed = GameConfig.RESIDUAL_SPEED_MIN.coerceAtLeast(0f)
        val maxSpeed = GameConfig.RESIDUAL_SPEED_MAX.coerceAtLeast(minSpeed)

        for (i in 0 until count) {
            val angle = Random.nextFloat() * 2f * PI.toFloat()
            val speed = minSpeed + Random.nextFloat() * (maxSpeed - minSpeed)
            val size = minSize + Random.nextFloat() * (maxSize - minSize)
            val rotDir = if (Random.nextBoolean()) 1f else -1f
            val rotSpeed = rotDir * (140f + Random.nextFloat() * 320f)

            pieces.addLast(
                ResidualPiece(
                    position = pos.copy(),
                    velocity = Vector2(cos(angle) * speed, sin(angle) * speed),
                    color = color,
                    size = size,
                    angleDeg = Random.nextFloat() * 360f,
                    rotationSpeedDeg = rotSpeed
                )
            )
        }

        val maxCap = GameConfig.RESIDUAL_MAX_COUNT.coerceAtLeast(1)
        while (pieces.size > maxCap) {
            pieces.removeFirst()
        }
    }

    fun update(dtMs: Float) {
        if (pieces.isEmpty()) return
        val dtSec = dtMs / 1000f
        for (piece in pieces) {
            if (!piece.isSettled) {
                piece.update(dtSec)
            }
        }
    }

    fun clear() {
        pieces.clear()
    }
}
