package cdev.wargame.physics

import cdev.wargame.audio.SoundManager
import cdev.wargame.core.GameConfig
import cdev.wargame.effects.FeedbackRing
import cdev.wargame.effects.FeedbackRingLayer
import cdev.wargame.effects.FeedbackRingStyle
import cdev.wargame.effects.FeedbackRingSystem
import cdev.wargame.effects.ParticleSystem
import cdev.wargame.effects.Residuals
import cdev.wargame.effects.RingEasing
import cdev.wargame.entities.Base
import cdev.wargame.entities.DestructibleBlock
import cdev.wargame.entities.Unit
import kotlin.random.Random

class CollisionSystem(
    private val particleSystem: ParticleSystem,
    private val soundManager: SoundManager,
    private val residuals: Residuals = Residuals(),
    private val feedbackRings: FeedbackRingSystem = FeedbackRingSystem()
) {
    /**
     * Handles all unit-vs-unit, unit-vs-block, and unit-vs-base collisions using spatial grids
     * for O(N) performance even with hundreds of units and destructible blocks.
     * Returns true if any destructible block was destroyed (so the caller can refresh [blockGrid]).
     */
    fun handleCollisions(
        units: MutableList<Unit>,
        bases: List<Base>,
        destructibleBlocks: MutableList<DestructibleBlock> = mutableListOf(),
        unitGrid: SpatialGrid<Unit>? = null,
        blockGrid: SpatialGrid<DestructibleBlock>? = null
    ): Boolean {
        // 1. Unit vs Unit collisions (clash between hostile units via O(1) spatial lookup)
        val unitCount = units.size
        val clashRadius = GameConfig.UNIT_RADIUS * 2f
        val clashRadiusSq = clashRadius * clashRadius

        if (unitGrid != null) {
            for (i in 0 until unitCount) {
                val u1 = units[i]
                if (u1.isDead) continue

                unitGrid.forEachNearby(u1.position.x, u1.position.y, 1) { u2 ->
                    if (!u1.isDead && !u2.isDead && u1 !== u2 && u1.ownerId != u2.ownerId) {
                        val dx = u1.position.x - u2.position.x
                        val dy = u1.position.y - u2.position.y
                        if (dx * dx + dy * dy <= clashRadiusSq) {
                            resolveUnitClash(u1, u2)
                        }
                    }
                }
            }
        } else {
            for (i in 0 until unitCount) {
                val u1 = units[i]
                if (u1.isDead) continue

                for (j in i + 1 until unitCount) {
                    val u2 = units[j]
                    if (u2.isDead || u1.ownerId == u2.ownerId) continue
                    val dx = u1.position.x - u2.position.x
                    val dy = u1.position.y - u2.position.y
                    if (dx * dx + dy * dy <= clashRadiusSq) {
                        resolveUnitClash(u1, u2)
                        if (u1.isDead) break
                    }
                }
            }
        }

        // 2. Unit vs DestructibleBlock collisions (O(1) spatial lookup per unit)
        var anyBlockDestroyed = false
        if (destructibleBlocks.isNotEmpty()) {
            val unitRadius = GameConfig.UNIT_RADIUS
            if (blockGrid != null) {
                for (i in 0 until unitCount) {
                    val unit = units[i]
                    if (unit.isDead) continue
                    blockGrid.forEachNearby(unit.position.x, unit.position.y, 1) { block ->
                        if (!unit.isDead && !block.isDestroyed && block.intersectsCircle(unit.position, unitRadius)) {
                            unit.isDead = true
                            if (block.takeHit()) anyBlockDestroyed = true
                            val unitFaction = GameConfig.getFaction(unit.ownerId)
                            particleSystem.spawnClashSparks(
                                block.position,
                                unitFaction.primaryColor,
                                GameConfig.COLOR_DESTRUCTIBLE_BLOCK_FILL
                            )
                            soundManager.playUnitClash()
                        }
                    }
                }
            } else {
                for (i in 0 until unitCount) {
                    val unit = units[i]
                    if (unit.isDead) continue
                    for (j in 0 until destructibleBlocks.size) {
                        val block = destructibleBlocks[j]
                        if (block.isDestroyed) continue
                        if (block.intersectsCircle(unit.position, unitRadius)) {
                            unit.isDead = true
                            if (block.takeHit()) anyBlockDestroyed = true
                            val unitFaction = GameConfig.getFaction(unit.ownerId)
                            particleSystem.spawnClashSparks(
                                block.position,
                                unitFaction.primaryColor,
                                GameConfig.COLOR_DESTRUCTIBLE_BLOCK_FILL
                            )
                            soundManager.playUnitClash()
                            break
                        }
                    }
                }
            }
            if (anyBlockDestroyed) {
                destructibleBlocks.removeAll { it.isDestroyed }
            }
        }

        // 3. Unit vs Target Base collisions
        for (i in 0 until unitCount) {
            val unit = units[i]
            if (unit.isDead) continue
            val target = unit.target

            val dx = unit.position.x - target.position.x
            val dy = unit.position.y - target.position.y
            if (dx * dx + dy * dy <= target.radius * target.radius) {
                unit.isDead = true

                val unitColor = GameConfig.getFaction(unit.ownerId).primaryColor
                feedbackRings.spawn(
                    FeedbackRing(
                        startX = unit.position.x,
                        startY = unit.position.y,
                        startRadius = GameConfig.UNIT_BASE_ENTRY_RING_START_RADIUS,
                        endRadius = GameConfig.UNIT_BASE_ENTRY_RING_END_RADIUS,
                        durationMs = GameConfig.UNIT_BASE_ENTRY_RING_DURATION_MS,
                        startAlpha = GameConfig.UNIT_BASE_ENTRY_RING_START_ALPHA,
                        endAlpha = GameConfig.UNIT_BASE_ENTRY_RING_END_ALPHA,
                        startColor = unitColor,
                        endColor = unitColor,
                        radiusEasing = RingEasing.EASE_OUT_CUBIC,
                        alphaEasing = RingEasing.EASE_OUT_QUAD,
                        strokeWidthEasing = RingEasing.EASE_OUT_QUAD,
                        style = FeedbackRingStyle.STROKE,
                        startStrokeWidth = GameConfig.UNIT_BASE_ENTRY_RING_START_STROKE,
                        endStrokeWidth = GameConfig.UNIT_BASE_ENTRY_RING_END_STROKE,
                        layer = FeedbackRingLayer.OVERLAY
                    )
                )

                if (target.ownerId == unit.ownerId) {
                    // Reinforcing friendly base
                    target.unitCount++
                    soundManager.playBaseReinforce()
                    particleSystem.spawnBaseHit(unit.position, GameConfig.getFaction(target.ownerId).glowColor)
                } else {
                    // Attacking foreign / neutral base:
                    // Garrison goes all the way down to 0 first;
                    // the base is captured only when another attacking unit enters it at 0.
                    target.unitCount--
                    if (target.unitCount < 0) {
                        val prevOwner = target.ownerId
                        target.ownerId = unit.ownerId
                        target.unitCount = 1
                        target.targetBase = null
                        target.sendingUnitsCount = 0
                        target.resetRegenTimer()

                        val newFaction = GameConfig.getFaction(target.ownerId)
                        particleSystem.spawnCaptureRipple(target.position, newFaction.primaryColor, target.radius)

                        if (unit.ownerId == 1) {
                            soundManager.playBaseCaptured()
                        } else if (prevOwner == 1) {
                            soundManager.playBaseLost()
                        } else {
                            soundManager.playBaseCaptured()
                        }
                    } else {
                        val hitFaction = GameConfig.getFaction(target.ownerId)
                        particleSystem.spawnBaseHit(unit.position, hitFaction.primaryColor)
                        soundManager.playBaseHit()
                    }
                }
            }
        }

        // Remove dead units
        units.removeAll { it.isDead }
        return anyBlockDestroyed
    }

    private fun resolveUnitClash(u1: Unit, u2: Unit) {
        val midPoint = cdev.wargame.core.Vector2(
            (u1.position.x + u2.position.x) * 0.5f,
            (u1.position.y + u2.position.y) * 0.5f
        )
        val f1 = GameConfig.getFaction(u1.ownerId)
        val f2 = GameConfig.getFaction(u2.ownerId)

        particleSystem.spawnClashSparks(midPoint, f1.primaryColor, f2.primaryColor)
        soundManager.playUnitClash()

        if (Random.nextFloat() < GameConfig.CLASH_DESTROY_CHANCE) {
            u1.isDead = true
            u2.isDead = true
        } else {
            if (Random.nextBoolean()) {
                u1.isDead = true
            } else {
                u2.isDead = true
            }
        }

        if (u1.isDead) {
            residuals.spawnForDestroyedUnit(midPoint, f1.primaryColor)
        }
        if (u2.isDead) {
            residuals.spawnForDestroyedUnit(midPoint, f2.primaryColor)
        }
    }
}
