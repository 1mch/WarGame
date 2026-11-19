package cdev.wargame.core

import cdev.wargame.entities.Base
import cdev.wargame.entities.BlockedRegion
import cdev.wargame.entities.Obstacle
import cdev.wargame.entities.Unit
import kotlin.math.max
import kotlin.math.min

object SteeringBehavior {
    fun calculateSteering(
        unit: Unit,
        allUnits: List<Unit>,
        bases: List<Base>,
        obstacles: List<Obstacle>,
        blockedRegions: List<BlockedRegion> = emptyList(),
        dtSeconds: Float
    ): Vector2 {
        val toTarget = unit.target.position.sub(unit.position)
        if (toTarget.magSq() == 0f) return Vector2(0f, 0f)
        val targetDir = toTarget.normalize()

        // 1. Separation from friendly units
        var separation = Vector2(0f, 0f)
        var sepCount = 0
        for (other in allUnits) {
            if (other === unit || other.isDead || other.ownerId != unit.ownerId) continue
            val d = unit.position.distanceTo(other.position)
            if (d in 0.0001f..GameConfig.SEPARATION_RADIUS) {
                val diff = unit.position.sub(other.position).normalize()
                val factor = 1f - (d / GameConfig.SEPARATION_RADIUS)
                separation = separation.add(diff.mul(factor))
                sepCount++
            }
        }
        if (sepCount > 0) {
            separation = separation.div(sepCount.toFloat()).mul(GameConfig.SEPARATION_WEIGHT)
        }

        // 2. Repulsion and tangential flow around non-target bases
        var baseRepel = Vector2(0f, 0f)
        for (base in bases) {
            if (base === unit.target) continue
            if (base === unit.sourceBase && !unit.hasLeftSourceBase) continue

            val toBase = base.position.sub(unit.position)
            val d = toBase.mag()
            val minDist = base.radius + unit.radius
            val avoidDist = minDist + GameConfig.BASE_AVOIDANCE_RADIUS

            if (d >= 0.0001f && d < avoidDist) {
                val fromBase = unit.position.sub(base.position).normalize()
                val ratio = max(0f, (avoidDist - d) / (avoidDist - minDist))
                val intensity = ratio * ratio

                val radial = fromBase.mul(intensity * GameConfig.BASE_REPEL_WEIGHT)
                val cross = unit.velocity.x * toBase.y - unit.velocity.y * toBase.x
                val tangent = if (cross >= 0f) Vector2(-fromBase.y, fromBase.x) else Vector2(fromBase.y, -fromBase.x)
                val tangentForce = tangent.mul(intensity * GameConfig.BASE_TANGENT_WEIGHT)

                baseRepel = baseRepel.add(radial).add(tangentForce)
            }
        }

        // 3. Repulsion and tangential flow around obstacles
        var obstacleRepel = Vector2(0f, 0f)
        for (obs in obstacles) {
            val toObs = obs.position.sub(unit.position)
            val d = toObs.mag()
            val minDist = obs.radius + unit.radius
            val avoidDist = minDist + GameConfig.OBSTACLE_AVOIDANCE_RADIUS

            if (d >= 0.0001f && d < avoidDist) {
                val fromObs = unit.position.sub(obs.position).normalize()
                val ratio = max(0f, (avoidDist - d) / (avoidDist - minDist))
                val intensity = ratio * ratio

                val radial = fromObs.mul(intensity * GameConfig.OBSTACLE_REPEL_WEIGHT)
                val cross = unit.velocity.x * toObs.y - unit.velocity.y * toObs.x
                val tangent = if (cross >= 0f) Vector2(-fromObs.y, fromObs.x) else Vector2(fromObs.y, -fromObs.x)
                val tangentForce = tangent.mul(intensity * GameConfig.OBSTACLE_TANGENT_WEIGHT)

                obstacleRepel = obstacleRepel.add(radial).add(tangentForce)
            }
        }

        // 3.5 Repulsion and tangential flow around impassable blocked regions
        var blockedRepel = Vector2(0f, 0f)
        val blockedAvoidDist = unit.radius + GameConfig.BLOCKED_REGION_AVOIDANCE_MARGIN
        for (region in blockedRegions) {
            if (!region.isValid()) continue
            val (closestPt, dist) = region.closestPointOnBoundary(unit.position)
            val isInside = region.containsPoint(unit.position)
            if (isInside || dist < blockedAvoidDist) {
                val rawVec = if (isInside) {
                    closestPt.sub(unit.position)
                } else {
                    unit.position.sub(closestPt)
                }
                val outward = if (rawVec.magSq() > 0.00001f) rawVec.normalize() else Vector2(0f, -1f)
                val ratio = if (isInside) 1f else max(0f, (blockedAvoidDist - dist) / GameConfig.BLOCKED_REGION_AVOIDANCE_MARGIN)
                val intensity = ratio * ratio

                val radial = outward.mul(intensity * GameConfig.BLOCKED_REGION_REPEL_WEIGHT)
                val toEdge = closestPt.sub(unit.position)
                val cross = unit.velocity.x * toEdge.y - unit.velocity.y * toEdge.x
                val tangent = if (cross >= 0f) Vector2(-outward.y, outward.x) else Vector2(outward.y, -outward.x)
                val tangentForce = tangent.mul(intensity * GameConfig.BLOCKED_REGION_TANGENT_WEIGHT)

                blockedRepel = blockedRepel.add(radial).add(tangentForce)
            }
        }

        // 4. Desired steering vector
        var desiredDir = targetDir.mul(GameConfig.SEEK_WEIGHT)
            .add(separation)
            .add(baseRepel)
            .add(obstacleRepel)
            .add(blockedRepel)

        if (desiredDir.magSq() == 0f) desiredDir = targetDir

        val effectiveSpeed = getEffectiveSpeed(unit, bases)
        val desiredVelocity = desiredDir.normalize().mul(effectiveSpeed)
        val steer = desiredVelocity.sub(unit.velocity)
        return steer.mul(min(1f, dtSeconds * 16f))
    }

    /**
     * Returns unit speed adjusted by [GameConfig.REGION_ENEMY_SPEED_MULTIPLIER] when the unit
     * is passing through an enemy base's polygon region.
     */
    fun getEffectiveSpeed(unit: Unit, bases: List<Base>): Float {
        for (base in bases) {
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

    fun applySteering(
        unit: Unit,
        allUnits: List<Unit>,
        bases: List<Base>,
        obstacles: List<Obstacle>,
        blockedRegions: List<BlockedRegion> = emptyList(),
        dtSeconds: Float
    ) {
        val steer = calculateSteering(unit, allUnits, bases, obstacles, blockedRegions, dtSeconds)
        val effectiveSpeed = getEffectiveSpeed(unit, bases)
        unit.velocity = unit.velocity.add(steer).normalize().mul(effectiveSpeed)

        // Hard boundary collision correction for non-target bases
        for (base in bases) {
            if (base === unit.target) continue
            if (base === unit.sourceBase && !unit.hasLeftSourceBase) continue

            val d = unit.position.distanceTo(base.position)
            val minDist = base.radius + unit.radius
            if (d < minDist && d > 0.0001f) {
                val pushDir = unit.position.sub(base.position).normalize()
                unit.position = base.position.add(pushDir.mul(minDist))
            }
        }

        // Hard boundary collision correction for obstacles
        for (obs in obstacles) {
            val d = unit.position.distanceTo(obs.position)
            val minDist = obs.radius + unit.radius
            if (d < minDist && d > 0.0001f) {
                val pushDir = unit.position.sub(obs.position).normalize()
                unit.position = obs.position.add(pushDir.mul(minDist))
            }
        }

        // Hard boundary collision correction for impassable blocked regions
        for (region in blockedRegions) {
            if (!region.isValid()) continue
            val isInside = region.containsPoint(unit.position)
            val (closestPt, dist) = region.closestPointOnBoundary(unit.position)
            if (isInside) {
                val pushOut = closestPt.sub(unit.position)
                val dir = if (pushOut.magSq() > 0.00001f) pushOut.normalize() else Vector2(0f, -1f)
                unit.position = closestPt.add(dir.mul(unit.radius + 0.5f))
            } else if (dist < unit.radius && dist > 0.0001f) {
                val pushOut = unit.position.sub(closestPt).normalize()
                unit.position = closestPt.add(pushOut.mul(unit.radius))
            }
        }
    }
}
