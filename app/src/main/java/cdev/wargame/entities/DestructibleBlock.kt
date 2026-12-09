package cdev.wargame.entities

import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * A single destructible square tile spawned inside a DestructibleRegion.
 * Supports multi-hit HP (shrinking proportionally on each lost HP), custom size/gap,
 * arbitrary grid rotation angle, and center symmetry alignment (alignX / alignY).
 */
class DestructibleBlock(
    val position: Vector2,
    val size: Float,
    val angleDeg: Float = 0f,
    val maxHp: Int = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_HP
) {
    val halfSize: Float = size * 0.5f
    var hp: Int = maxHp.coerceAtLeast(1)
    var isDestroyed: Boolean = false

    // Level-start gradual reveal animation state
    var introDelayMs: Float = 0f
    var introPopDurationMs: Float = GameConfig.DESTRUCTIBLE_INTRO_POP_DURATION_MIN_MS
    private var introElapsedMs: Float = 0f
    var introDone: Boolean = !GameConfig.DESTRUCTIBLE_INTRO_ENABLED

    // Occasional idle shrink-and-return animation state
    private var idleAnimating: Boolean = false
    private var idleElapsedMs: Float = 0f
    private var idleDurationMs: Float = 0f
    var idleScaleMult: Float = 1f
        private set

    val isIdleAnimating: Boolean
        get() = idleAnimating

    private val angleRad: Float = (angleDeg * PI / 180.0).toFloat()
    private val cosA: Float = cos(angleRad)
    private val sinA: Float = sin(angleRad)

    /**
     * Size scale based on remaining HP: 1.0 at full HP, shrinking proportionally for each lost HP
     * down to [GameConfig.DESTRUCTIBLE_BLOCK_MIN_HP_SCALE].
     */
    val currentScale: Float
        get() = if (maxHp <= 1) {
            1f
        } else {
            (hp.toFloat() / maxHp.toFloat()).coerceIn(GameConfig.DESTRUCTIBLE_BLOCK_MIN_HP_SCALE, 1f)
        }

    val currentHalfSize: Float
        get() = halfSize * currentScale

    val introScale: Float
        get() {
            if (introDone) return 1f
            val activeMs = introElapsedMs - introDelayMs
            if (activeMs <= 0f) return 0f
            val popDur = introPopDurationMs.coerceAtLeast(1f)
            val t = (activeMs / popDur).coerceIn(0f, 1f)
            // Subtle easeOutBack pop-in
            val c1 = 1.4f
            val c3 = c1 + 1f
            val u = t - 1f
            return (1f + c3 * u * u * u + c1 * u * u).coerceAtLeast(0f)
        }

    val renderScale: Float
        get() = currentScale * introScale * idleScaleMult

    val renderHalfSize: Float
        get() = halfSize * renderScale

    fun startShrinkPulse() {
        idleAnimating = true
        idleElapsedMs = 0f
        idleDurationMs = GameConfig.DESTRUCTIBLE_SHRINK_DURATION_MS.coerceAtLeast(100f)
    }

    fun updateIdleAnim(dtMs: Float) {
        if (!idleAnimating) return
        idleElapsedMs += dtMs
        val t = (idleElapsedMs / idleDurationMs).coerceIn(0f, 1f)
        if (t >= 1f) {
            idleAnimating = false
            idleScaleMult = 1f
            return
        }
        val minScale = GameConfig.DESTRUCTIBLE_SHRINK_MIN_SCALE.coerceIn(0.1f, 0.99f)
        idleScaleMult = if (t < 0.45f) {
            // Smooth easeInOutCubic shrink down
            val p = t / 0.45f
            val ease = if (p < 0.5f) {
                4f * p * p * p
            } else {
                val u = -2f * p + 2f
                1f - (u * u * u) * 0.5f
            }
            1f - (1f - minScale) * ease
        } else {
            // Smooth easeOutBack return to full scale
            val p = (t - 0.45f) / 0.55f
            val c1 = 1.2f
            val c3 = c1 + 1f
            val u = p - 1f
            val ease = 1f + c3 * u * u * u + c1 * u * u
            minScale + (1f - minScale) * ease
        }
    }

    fun updateIntro(dtMs: Float): Boolean {
        if (introDone) return true
        introElapsedMs += dtMs
        val total = introDelayMs + introPopDurationMs.coerceAtLeast(1f)
        if (introElapsedMs >= total) {
            introDone = true
            return true
        }
        return false
    }

    /**
     * Applies 1 hit from a colliding unit. Returns true if the block is destroyed.
     */
    fun takeHit(): Boolean {
        hp--
        if (hp <= 0) {
            hp = 0
            isDestroyed = true
            return true
        }
        return false
    }

    /**
     * Exact Circle-vs-OBB collision test between a unit circle and this (possibly rotated & shrunk) square.
     */
    fun intersectsCircle(center: Vector2, radius: Float): Boolean {
        val relX = center.x - position.x
        val relY = center.y - position.y
        val localX = if (angleDeg == 0f) relX else (relX * cosA + relY * sinA)
        val localY = if (angleDeg == 0f) relY else (-relX * sinA + relY * cosA)

        val hs = currentHalfSize
        val dx = (abs(localX) - hs).coerceAtLeast(0f)
        val dy = (abs(localY) - hs).coerceAtLeast(0f)
        return dx * dx + dy * dy <= radius * radius
    }

    companion object {
        /**
         * Generates a regular grid (checkerboard/matrix) of square [DestructibleBlock]s
         * inside the given polygon whose [relativePoints] are defined relative to [logicalCenter].
         * - [originMode]: `"physical"` aligns the grid to the polygon's geometric center;
         *   `"logical"` aligns the grid to [logicalCenter].
         * - [alignX] / [alignY]: `"block"` centers 1 block on the origin; `"gap"` centers a gap.
         */
        fun spawnInPolygon(
            relativePoints: List<Vector2>,
            logicalCenter: Vector2 = Vector2(0f, 0f),
            blockSize: Float,
            gap: Float,
            hp: Int = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_HP,
            angleDeg: Float = 0f,
            alignX: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_X,
            alignY: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ALIGN_Y,
            originMode: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_ORIGIN_MODE,
            staggerAxis: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_AXIS,
            staggerParity: String = GameConfig.DESTRUCTIBLE_BLOCK_DEFAULT_STAGGER_PARITY
        ): List<DestructibleBlock> {
            if (relativePoints.size < 3 || blockSize <= 0f) return emptyList()

            val worldPts = relativePoints.map { p ->
                Vector2(logicalCenter.x + p.x, logicalCenter.y + p.y)
            }

            val rad = (angleDeg * PI / 180.0).toFloat()
            val cosA = cos(rad)
            val sinA = sin(rad)

            val localPts = if (angleDeg == 0f) {
                worldPts
            } else {
                worldPts.map { p ->
                    Vector2(
                        p.x * cosA + p.y * sinA,
                        -p.x * sinA + p.y * cosA
                    )
                }
            }

            var minX = localPts[0].x
            var maxX = localPts[0].x
            var minY = localPts[0].y
            var maxY = localPts[0].y
            for (i in 1 until localPts.size) {
                val p = localPts[i]
                if (p.x < minX) minX = p.x
                if (p.x > maxX) maxX = p.x
                if (p.y < minY) minY = p.y
                if (p.y > maxY) maxY = p.y
            }

            val baseCenterX: Float
            val baseCenterY: Float
            if (originMode.equals("logical", ignoreCase = true)) {
                if (angleDeg == 0f) {
                    baseCenterX = logicalCenter.x
                    baseCenterY = logicalCenter.y
                } else {
                    baseCenterX = logicalCenter.x * cosA + logicalCenter.y * sinA
                    baseCenterY = -logicalCenter.x * sinA + logicalCenter.y * cosA
                }
            } else {
                baseCenterX = (minX + maxX) * 0.5f
                baseCenterY = (minY + maxY) * 0.5f
            }

            val step = (blockSize + gap).coerceAtLeast(1f)
            val offsetX = if (alignX.equals("gap", ignoreCase = true)) step * 0.5f else 0f
            val offsetY = if (alignY.equals("gap", ignoreCase = true)) step * 0.5f else 0f
            val originX = baseCenterX + offsetX
            val originY = baseCenterY + offsetY

            val kMinX = floor((minX - originX) / step).toInt() - 1
            val kMaxX = ceil((maxX - originX) / step).toInt() + 1
            val kMinY = floor((minY - originY) / step).toInt() - 1
            val kMaxY = ceil((maxY - originY) / step).toInt() + 1

            val staggerH = staggerAxis.equals("horizontal", ignoreCase = true)
            val staggerV = staggerAxis.equals("vertical", ignoreCase = true)
            val targetMod = if (staggerParity.equals("even", ignoreCase = true)) 0 else 1

            val safeHp = hp.coerceAtLeast(1)
            val result = mutableListOf<DestructibleBlock>()
            for (ky in kMinY..kMaxY) {
                val baseY = originY + ky * step
                val rowShiftX = if (staggerH && Math.floorMod(ky, 2) == targetMod) step * 0.5f else 0f
                for (kx in kMinX..kMaxX) {
                    val colShiftY = if (staggerV && Math.floorMod(kx, 2) == targetMod) step * 0.5f else 0f
                    val x = originX + kx * step + rowShiftX
                    val y = baseY + colShiftY
                    if (containsPoint(x, y, localPts)) {
                        val worldPos = if (angleDeg == 0f) {
                            Vector2(x, y)
                        } else {
                            Vector2(
                                x * cosA - y * sinA,
                                x * sinA + y * cosA
                            )
                        }
                        result.add(
                            DestructibleBlock(
                                position = worldPos,
                                size = blockSize,
                                angleDeg = angleDeg,
                                maxHp = safeHp
                            )
                        )
                    }
                }
            }
            return result
        }

        private fun containsPoint(px: Float, py: Float, points: List<Vector2>): Boolean {
            val n = points.size
            if (n < 3) return false
            var inside = false
            var j = n - 1
            for (i in 0 until n) {
                val xi = points[i].x
                val yi = points[i].y
                val xj = points[j].x
                val yj = points[j].y
                val intersects = ((yi > py) != (yj > py)) &&
                    (px < (xj - xi) * (py - yi) / (yj - yi) + xi)
                if (intersects) {
                    inside = !inside
                }
                j = i
            }
            return inside
        }
    }
}
