package cdev.wargame.effects

import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2
import kotlin.math.exp

/**
 * Square visual particle with independent position, velocity, drag, lifetime, and rotation.
 */
class Particle(
    var position: Vector2,
    var velocity: Vector2,
    val color: Int,
    val maxLifeMs: Float = 400f,
    val size: Float = 2.2f,
    var angleDeg: Float = 0f,
    val rotationSpeedDeg: Float = 0f,
    val drag: Float = GameConfig.PARTICLE_DEFAULT_DRAG
) {
    var ageMs: Float = 0f
    val isDead: Boolean get() = ageMs >= maxLifeMs
    val alphaFraction: Float get() = (1f - (ageMs / maxLifeMs.coerceAtLeast(1f))).coerceIn(0f, 1f)

    fun update(dtMs: Float) {
        ageMs += dtMs
        val dtSec = dtMs / 1000f
        position = Vector2(
            position.x + velocity.x * dtSec,
            position.y + velocity.y * dtSec
        )
        if (drag > 0f) {
            val damp = exp((-drag * dtSec).toDouble()).toFloat()
            velocity = Vector2(velocity.x * damp, velocity.y * damp)
        }
        if (rotationSpeedDeg != 0f) {
            angleDeg = (angleDeg + rotationSpeedDeg * dtSec) % 360f
        }
    }
}
