package cdev.wargame.entities

import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class Obstacle(
    override val id: String,
    override var position: Vector2,
    override val radius: Float = 13f,
    val type: String = "rock"
) : Entity(id, position, radius, 0) {

    val isAttractor: Boolean = type.equals(GameConfig.OBSTACLE_TYPE_ATTRACTOR, ignoreCase = true)
    val sides: Int = GameConfig.OBSTACLE_SIDES.coerceAtLeast(3)
    var rotationDeg: Float
    val rotationSpeedDeg: Float
    var ringPhase: Float

    // Precomputed unit-circle polygon vertices for fast rotated rendering
    val unitVerticesX: FloatArray = FloatArray(sides)
    val unitVerticesY: FloatArray = FloatArray(sides)

    init {
        val rand = Random(id.hashCode())
        rotationDeg = rand.nextFloat() * 360f
        ringPhase = rand.nextFloat()
        val minSpd = GameConfig.OBSTACLE_ROT_SPEED_MIN_DEG
        val maxSpd = GameConfig.OBSTACLE_ROT_SPEED_MAX_DEG.coerceAtLeast(minSpd)
        val spd = minSpd + rand.nextFloat() * (maxSpd - minSpd)
        rotationSpeedDeg = if (rand.nextBoolean()) spd else -spd

        for (i in 0 until sides) {
            val angle = (i.toFloat() / sides) * 2f * PI.toFloat()
            unitVerticesX[i] = cos(angle)
            unitVerticesY[i] = sin(angle)
        }
    }

    fun update(dtSec: Float) {
        if (GameConfig.OBSTACLE_ROTATION_ENABLED) {
            rotationDeg = (rotationDeg + rotationSpeedDeg * dtSec) % 360f
        }
        if (GameConfig.OBSTACLE_RING_ANIM_ENABLED) {
            ringPhase = (ringPhase + GameConfig.OBSTACLE_RING_SPEED * dtSec) % 1f
            if (ringPhase < 0f) ringPhase += 1f
        }
    }
}
