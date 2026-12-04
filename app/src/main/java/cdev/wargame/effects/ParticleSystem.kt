package cdev.wargame.effects

import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Standalone manager for rotating square [Particle] effects only.
 */
class ParticleSystem {
    val particles = mutableListOf<Particle>()

    fun spawn(particle: Particle) {
        if (particles.size >= GameConfig.PARTICLE_MAX_COUNT) return
        particles.add(particle)
    }

    fun update(dtMs: Float) {
        val pIter = particles.iterator()
        while (pIter.hasNext()) {
            val p = pIter.next()
            p.update(dtMs)
            if (p.isDead) pIter.remove()
        }
    }

    fun spawnBlockHitBurst(pos: Vector2, blockColor: Int, unitColor: Int) {
        val count = GameConfig.BLOCK_HIT_PARTICLE_COUNT
        val minSpd = GameConfig.BLOCK_HIT_PARTICLE_SPEED_MIN
        val maxSpd = GameConfig.BLOCK_HIT_PARTICLE_SPEED_MAX.coerceAtLeast(minSpd)
        val minSize = GameConfig.BLOCK_HIT_PARTICLE_SIZE_MIN
        val maxSize = GameConfig.BLOCK_HIT_PARTICLE_SIZE_MAX.coerceAtLeast(minSize)
        val minLife = GameConfig.BLOCK_HIT_PARTICLE_LIFE_MIN_MS
        val maxLife = GameConfig.BLOCK_HIT_PARTICLE_LIFE_MAX_MS.coerceAtLeast(minLife)
        val minRot = GameConfig.BLOCK_HIT_PARTICLE_ROT_SPEED_MIN_DEG
        val maxRot = GameConfig.BLOCK_HIT_PARTICLE_ROT_SPEED_MAX_DEG.coerceAtLeast(minRot)

        for (i in 0 until count) {
            if (particles.size >= GameConfig.PARTICLE_MAX_COUNT) return
            val angle = Random.nextFloat() * 2f * PI.toFloat()
            val speed = minSpd + Random.nextFloat() * (maxSpd - minSpd)
            val color = if (i % 3 == 0) unitColor else blockColor
            particles.add(
                Particle(
                    position = Vector2(pos.x, pos.y),
                    velocity = Vector2(cos(angle) * speed, sin(angle) * speed),
                    color = color,
                    maxLifeMs = minLife + Random.nextFloat() * (maxLife - minLife),
                    size = minSize + Random.nextFloat() * (maxSize - minSize),
                    angleDeg = Random.nextFloat() * 360f,
                    rotationSpeedDeg = minRot + Random.nextFloat() * (maxRot - minRot)
                )
            )
        }
    }

    fun clear() {
        particles.clear()
    }
}
