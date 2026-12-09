package cdev.wargame.core

import cdev.wargame.effects.FeedbackRing
import cdev.wargame.effects.FeedbackRingLayer
import cdev.wargame.effects.FeedbackRingStyle
import cdev.wargame.effects.FeedbackRingSystem
import cdev.wargame.effects.RingEasing
import cdev.wargame.entities.Base
import cdev.wargame.entities.BlockedRegion
import cdev.wargame.entities.Obstacle
import cdev.wargame.entities.Unit
import cdev.wargame.physics.SpatialGrid
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

object SteeringBehavior {

    /**
     * Returns unit speed adjusted by [GameConfig.REGION_ENEMY_SPEED_MULTIPLIER] when the unit
     * is passing through an enemy base's polygon region.
     */
    fun getEffectiveSpeed(unit: Unit, bases: List<Base>): Float {
        val count = bases.size
        for (i in 0 until count) {
            val base = bases[i]
            if (base.region.size < 3) continue
            val isHostileRegion = if (GameConfig.NEUTRAL_REGION_SLOWS_UNITS) {
                base.ownerId != unit.ownerId
            } else {
                base.ownerId != 0 && base.ownerId != unit.ownerId
            }
            if (isHostileRegion && base.containsPointInRegion(unit.position)) {
                return unit.speed * GameConfig.REGION_ENEMY_SPEED_MULTIPLIER
            }
        }
        return unit.speed
    }

    /**
     * Zero-allocation steering & hard-boundary collision correction using [unitGrid] for O(1) local separation.
     */
    fun applySteering(
        unit: Unit,
        allUnits: List<Unit>,
        bases: List<Base>,
        obstacles: List<Obstacle>,
        blockedRegions: List<BlockedRegion> = emptyList(),
        dtSeconds: Float,
        unitGrid: SpatialGrid<Unit>? = null,
        feedbackRings: FeedbackRingSystem? = null
    ) {
        val ux = unit.position.x
        val uy = unit.position.y
        val vx = unit.velocity.x
        val vy = unit.velocity.y

        val toTargetX = unit.target.position.x - ux
        val toTargetY = unit.target.position.y - uy
        val toTargetMagSq = toTargetX * toTargetX + toTargetY * toTargetY
        if (toTargetMagSq <= 0.000001f) return

        val invToTargetMag = 1f / sqrt(toTargetMagSq)
        val targetDirX = toTargetX * invToTargetMag
        val targetDirY = toTargetY * invToTargetMag

        // 1. Separation from nearby friendly units (O(1) via SpatialGrid)
        var sepX = 0f
        var sepY = 0f
        var sepCount = 0
        val sepRadius = GameConfig.SEPARATION_RADIUS
        val sepRadiusSq = sepRadius * sepRadius
        val invSepRadius = 1f / sepRadius

        if (unitGrid != null) {
            unitGrid.forEachNearby(ux, uy, 1) { other ->
                if (other !== unit && !other.isDead && other.ownerId == unit.ownerId) {
                    val dx = ux - other.position.x
                    val dy = uy - other.position.y
                    val dSq = dx * dx + dy * dy
                    if (dSq > 0.0000001f && dSq <= sepRadiusSq) {
                        val d = sqrt(dSq)
                        val factor = (1f - d * invSepRadius) / d
                        sepX += dx * factor
                        sepY += dy * factor
                        sepCount++
                    }
                }
            }
        } else {
            val uCount = allUnits.size
            for (i in 0 until uCount) {
                val other = allUnits[i]
                if (other === unit || other.isDead || other.ownerId != unit.ownerId) continue
                val dx = ux - other.position.x
                val dy = uy - other.position.y
                val dSq = dx * dx + dy * dy
                if (dSq > 0.0000001f && dSq <= sepRadiusSq) {
                    val d = sqrt(dSq)
                    val factor = (1f - d * invSepRadius) / d
                    sepX += dx * factor
                    sepY += dy * factor
                    sepCount++
                }
            }
        }
        if (sepCount > 0) {
            val scale = GameConfig.SEPARATION_WEIGHT / sepCount.toFloat()
            sepX *= scale
            sepY *= scale
        }

        // 2. Repulsion and tangential flow around non-target bases
        var baseRepelX = 0f
        var baseRepelY = 0f
        val baseCount = bases.size
        for (i in 0 until baseCount) {
            val base = bases[i]
            if (base === unit.target) continue
            if (base === unit.sourceBase && !unit.hasLeftSourceBase) continue

            val toBaseX = base.position.x - ux
            val toBaseY = base.position.y - uy
            val dSq = toBaseX * toBaseX + toBaseY * toBaseY
            val minDist = base.radius + unit.radius
            val avoidDist = minDist + GameConfig.BASE_AVOIDANCE_RADIUS
            if (dSq > 0.0000001f && dSq < avoidDist * avoidDist) {
                val d = sqrt(dSq)
                val invD = 1f / d
                val fromX = -toBaseX * invD
                val fromY = -toBaseY * invD
                val ratio = max(0f, (avoidDist - d) / (avoidDist - minDist))
                val intensity = ratio * ratio

                val radW = intensity * GameConfig.BASE_REPEL_WEIGHT
                val tanW = intensity * GameConfig.BASE_TANGENT_WEIGHT
                val cross = vx * toBaseY - vy * toBaseX
                val tanX = if (cross >= 0f) -fromY else fromY
                val tanY = if (cross >= 0f) fromX else -fromX

                baseRepelX += fromX * radW + tanX * tanW
                baseRepelY += fromY * radW + tanY * tanW
            }
        }

        // 3. Repulsion around repulsor obstacles & smooth pull / close-range random fling for attractor obstacles
        var obsRepelX = 0f
        var obsRepelY = 0f
        var justEjected = false
        val obsCount = obstacles.size
        for (i in 0 until obsCount) {
            val obs = obstacles[i]
            val toObsX = obs.position.x - ux
            val toObsY = obs.position.y - uy
            val dSq = toObsX * toObsX + toObsY * toObsY
            if (obs.isAttractor) {
                if (unit.ejectCooldownSec <= 0f) {
                    val ejectDist = (obs.radius * GameConfig.ATTRACTOR_EJECT_RADIUS_RATIO).coerceAtLeast(unit.radius + 1f)
                    if (dSq <= ejectDist * ejectDist) {
                        val angle = Random.nextFloat() * 2f * PI.toFloat()
                        val flingSpeed = unit.speed * GameConfig.ATTRACTOR_EJECT_SPEED_MULT
                        unit.velocity = Vector2(cos(angle) * flingSpeed, sin(angle) * flingSpeed)
                        unit.ejectTimerSec = GameConfig.ATTRACTOR_EJECT_DURATION_SEC
                        unit.ejectCooldownSec = GameConfig.ATTRACTOR_EJECT_COOLDOWN_SEC
                        val unitColor = GameConfig.getFaction(unit.ownerId).primaryColor
                        feedbackRings?.spawn(
                            FeedbackRing(
                                startX = ux,
                                startY = uy,
                                startRadius = GameConfig.ATTRACTOR_EJECT_RING_START_RADIUS,
                                endRadius = GameConfig.ATTRACTOR_EJECT_RING_END_RADIUS,
                                durationMs = GameConfig.ATTRACTOR_EJECT_RING_DURATION_MS,
                                startAlpha = GameConfig.ATTRACTOR_EJECT_RING_START_ALPHA,
                                endAlpha = GameConfig.ATTRACTOR_EJECT_RING_END_ALPHA,
                                startColor = unitColor,
                                endColor = unitColor,
                                radiusEasing = RingEasing.EASE_OUT_CUBIC,
                                alphaEasing = RingEasing.EASE_OUT_QUAD,
                                strokeWidthEasing = RingEasing.EASE_OUT_QUAD,
                                style = FeedbackRingStyle.STROKE,
                                startStrokeWidth = GameConfig.ATTRACTOR_EJECT_RING_START_STROKE,
                                endStrokeWidth = GameConfig.ATTRACTOR_EJECT_RING_END_STROKE,
                                layer = FeedbackRingLayer.OVERLAY
                            )
                        )
                        justEjected = true
                        continue
                    }
                    val influenceDist = obs.radius + GameConfig.ATTRACTOR_INFLUENCE_RADIUS
                    if (dSq > 0.0001f && dSq < influenceDist * influenceDist) {
                        val d = sqrt(dSq)
                        val invD = 1f / d
                        val towardX = toObsX * invD
                        val towardY = toObsY * invD
                        val outerFalloff = ((influenceDist - d) / influenceDist).coerceIn(0f, 1f)
                        val centerTaper = (d / (obs.radius * 0.6f).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        val pullW = outerFalloff * centerTaper * GameConfig.ATTRACTOR_PULL_WEIGHT
                        obsRepelX += towardX * pullW
                        obsRepelY += towardY * pullW
                    }
                }
            } else {
                val minDist = obs.radius + unit.radius
                val avoidDist = minDist + GameConfig.OBSTACLE_AVOIDANCE_RADIUS
                if (dSq > 0.0000001f && dSq < avoidDist * avoidDist) {
                    val d = sqrt(dSq)
                    val invD = 1f / d
                    val fromX = -toObsX * invD
                    val fromY = -toObsY * invD
                    val ratio = max(0f, (avoidDist - d) / (avoidDist - minDist))
                    val intensity = ratio * ratio

                    val radW = intensity * GameConfig.OBSTACLE_REPEL_WEIGHT
                    val tanW = intensity * GameConfig.OBSTACLE_TANGENT_WEIGHT
                    val cross = vx * toObsY - vy * toObsX
                    val tanX = if (cross >= 0f) -fromY else fromY
                    val tanY = if (cross >= 0f) fromX else -fromX

                    obsRepelX += fromX * radW + tanX * tanW
                    obsRepelY += fromY * radW + tanY * tanW
                }
            }
        }

        // 3.5 Repulsion and tangential flow around impassable blocked regions
        var blkRepelX = 0f
        var blkRepelY = 0f
        val blkCount = blockedRegions.size
        val blockedAvoidDist = unit.radius + GameConfig.BLOCKED_REGION_AVOIDANCE_MARGIN
        for (i in 0 until blkCount) {
            val region = blockedRegions[i]
            if (!region.isValid()) continue
            val (closestPt, dist) = region.closestPointOnBoundary(unit.position)
            val isInside = region.containsPoint(unit.position)
            if (isInside || dist < blockedAvoidDist) {
                val rawX = if (isInside) closestPt.x - ux else ux - closestPt.x
                val rawY = if (isInside) closestPt.y - uy else uy - closestPt.y
                val rawMagSq = rawX * rawX + rawY * rawY
                val outX: Float
                val outY: Float
                if (rawMagSq > 0.00001f) {
                    val inv = 1f / sqrt(rawMagSq)
                    outX = rawX * inv
                    outY = rawY * inv
                } else {
                    outX = 0f
                    outY = -1f
                }
                val ratio = if (isInside) 1f else max(0f, (blockedAvoidDist - dist) / GameConfig.BLOCKED_REGION_AVOIDANCE_MARGIN)
                val intensity = ratio * ratio

                val radW = intensity * GameConfig.BLOCKED_REGION_REPEL_WEIGHT
                val tanW = intensity * GameConfig.BLOCKED_REGION_TANGENT_WEIGHT
                val toEdgeX = closestPt.x - ux
                val toEdgeY = closestPt.y - uy
                val cross = vx * toEdgeY - vy * toEdgeX
                val tanX = if (cross >= 0f) -outY else outY
                val tanY = if (cross >= 0f) outX else -outX

                blkRepelX += outX * radW + tanX * tanW
                blkRepelY += outY * radW + tanY * tanW
            }
        }

        // 4. Desired velocity & steering blend (effectiveSpeed computed ONCE)
        var desX = targetDirX * GameConfig.SEEK_WEIGHT + sepX + baseRepelX + obsRepelX + blkRepelX
        var desY = targetDirY * GameConfig.SEEK_WEIGHT + sepY + baseRepelY + obsRepelY + blkRepelY
        val desMagSq = desX * desX + desY * desY
        if (desMagSq <= 0.000001f) {
            desX = targetDirX
            desY = targetDirY
        } else {
            val invDes = 1f / sqrt(desMagSq)
            desX *= invDes
            desY *= invDes
        }

        if (!justEjected) {
            val effectiveSpeed = getEffectiveSpeed(unit, bases)
            if (unit.ejectTimerSec > 0f) {
                val dur = GameConfig.ATTRACTOR_EJECT_DURATION_SEC.coerceAtLeast(0.05f)
                val remainFrac = (unit.ejectTimerSec / dur).coerceIn(0f, 1f)
                val targetSpeed = effectiveSpeed * (1f + (GameConfig.ATTRACTOR_EJECT_SPEED_MULT - 1f) * remainFrac)
                val steerBlend = min(1f, dtSeconds * 3.5f * (1f - remainFrac * 0.75f))
                val newVx = vx + (desX * targetSpeed - vx) * steerBlend
                val newVy = vy + (desY * targetSpeed - vy) * steerBlend
                val newMagSq = newVx * newVx + newVy * newVy
                if (newMagSq > 0.000001f) {
                    val invNew = targetSpeed / sqrt(newMagSq)
                    unit.velocity = Vector2(newVx * invNew, newVy * invNew)
                }
            } else {
                val blend = min(1f, dtSeconds * 16f)
                val newVx = vx + (desX * effectiveSpeed - vx) * blend
                val newVy = vy + (desY * effectiveSpeed - vy) * blend
                val newMagSq = newVx * newVx + newVy * newVy
                if (newMagSq > 0.000001f) {
                    val invNew = effectiveSpeed / sqrt(newMagSq)
                    unit.velocity = Vector2(newVx * invNew, newVy * invNew)
                }
            }
        }

        // Hard boundary collision correction for non-target bases
        var curX = ux
        var curY = uy
        var posChanged = false
        for (i in 0 until baseCount) {
            val base = bases[i]
            if (base === unit.target) continue
            if (base === unit.sourceBase && !unit.hasLeftSourceBase) continue

            val dx = curX - base.position.x
            val dy = curY - base.position.y
            val minDist = base.radius + unit.radius
            val dSq = dx * dx + dy * dy
            if (dSq < minDist * minDist && dSq > 0.0000001f) {
                val scale = minDist / sqrt(dSq)
                curX = base.position.x + dx * scale
                curY = base.position.y + dy * scale
                posChanged = true
            }
        }

        // Hard boundary collision correction for solid (repulsor) obstacles; attractors are pass-through
        for (i in 0 until obsCount) {
            val obs = obstacles[i]
            if (obs.isAttractor) continue
            val dx = curX - obs.position.x
            val dy = curY - obs.position.y
            val minDist = obs.radius + unit.radius
            val dSq = dx * dx + dy * dy
            if (dSq < minDist * minDist && dSq > 0.0000001f) {
                val scale = minDist / sqrt(dSq)
                curX = obs.position.x + dx * scale
                curY = obs.position.y + dy * scale
                posChanged = true
            }
        }

        if (posChanged) {
            unit.position = Vector2(curX, curY)
        }

        // Hard boundary collision correction for impassable blocked regions
        for (i in 0 until blkCount) {
            val region = blockedRegions[i]
            if (!region.isValid()) continue
            val isInside = region.containsPoint(unit.position)
            val (closestPt, dist) = region.closestPointOnBoundary(unit.position)
            if (isInside) {
                val pushX = closestPt.x - unit.position.x
                val pushY = closestPt.y - unit.position.y
                val magSq = pushX * pushX + pushY * pushY
                val pushDist = unit.radius + 0.5f
                if (magSq > 0.00001f) {
                    val scale = pushDist / sqrt(magSq)
                    unit.position = Vector2(closestPt.x + pushX * scale, closestPt.y + pushY * scale)
                } else {
                    unit.position = Vector2(closestPt.x, closestPt.y - pushDist)
                }
            } else if (dist < unit.radius && dist > 0.0001f) {
                val scale = unit.radius / dist
                unit.position = Vector2(
                    closestPt.x + (unit.position.x - closestPt.x) * scale,
                    closestPt.y + (unit.position.y - closestPt.y) * scale
                )
            }
        }
    }
}
