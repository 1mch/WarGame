package cdev.wargame.entities

import cdev.wargame.core.GameConfig
import cdev.wargame.core.Vector2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class BaseType(val maxUnits: Int, val radius: Float, val regenRateMs: Long) {
    SMALL(GameConfig.BASE_SMALL_MAX_UNITS, GameConfig.BASE_SMALL_RADIUS, GameConfig.BASE_SMALL_REGEN_MS),
    MEDIUM(GameConfig.BASE_MEDIUM_MAX_UNITS, GameConfig.BASE_MEDIUM_RADIUS, GameConfig.BASE_MEDIUM_REGEN_MS),
    LARGE(GameConfig.BASE_LARGE_MAX_UNITS, GameConfig.BASE_LARGE_RADIUS, GameConfig.BASE_LARGE_REGEN_MS);

    companion object {
        fun fromString(str: String?): BaseType {
            return when (str?.lowercase()) {
                "small" -> SMALL
                "large" -> LARGE
                else -> MEDIUM
            }
        }
    }
}

class Base(
    override val id: String,
    override var position: Vector2,
    override var ownerId: Int,
    var unitCount: Int,
    val type: BaseType = BaseType.MEDIUM,
    val region: List<Vector2> = emptyList()
) : Entity(id, position, type.radius, ownerId) {

    val maxUnits: Int = type.maxUnits

    private var regenTimer: Float = 0f
    private var spawnTimer: Float = 0f

    var targetBase: Base? = null
    var sendingUnitsCount: Int = 0

    // Visual pulse effect when selected or attacked
    var pulseTimer: Float = 0f

    // Pop-scale bounce animation played when the base changes owner
    private var captureAnimTimerMs: Float = -1f

    // Local hit-shake offset played when a unit enters this base
    var hitShakeOffsetX: Float = 0f
    var hitShakeOffsetY: Float = 0f
    private var hitShakeRemainingMs: Float = 0f
    private var hitShakeDurationMs: Float = 0f
    private var hitShakeIntensity: Float = 0f

    fun triggerCaptureAnimation() {
        captureAnimTimerMs = 0f
    }

    fun triggerHitShake(isHostile: Boolean) {
        if (!GameConfig.BASE_HIT_SHAKE_ENABLED) return
        val intensity = if (isHostile) {
            GameConfig.BASE_HIT_SHAKE_HOSTILE_INTENSITY
        } else {
            GameConfig.BASE_HIT_SHAKE_FRIENDLY_INTENSITY
        }
        val duration = GameConfig.BASE_HIT_SHAKE_DURATION_MS
        if (intensity <= 0f || duration <= 0f) return
        if (intensity >= hitShakeIntensity || hitShakeRemainingMs <= 0f) {
            hitShakeIntensity = intensity
        }
        hitShakeDurationMs = duration
        hitShakeRemainingMs = duration
    }

    /**
     * Returns a smooth elastic scale multiplier (1.0f at rest, peaks at 1 + BASE_CAPTURE_POP_SCALE).
     */
    fun getCaptureScale(): Float {
        val duration = GameConfig.BASE_CAPTURE_POP_DURATION_MS
        if (!GameConfig.BASE_CAPTURE_EFFECT_ENABLED || captureAnimTimerMs < 0f || duration <= 0f) {
            return 1f
        }
        val t = (captureAnimTimerMs / duration).coerceIn(0f, 1f)
        if (t >= 1f) return 1f
        // Fast pop-out peaking around t ~ 0.25, then damped elastic settle back to 1.0
        val envelope = (1f - t) * (1f - t)
        val wave = sin(t * Math.PI.toFloat() * 1.5f)
        return (1f + GameConfig.BASE_CAPTURE_POP_SCALE * wave * envelope).coerceAtLeast(0.85f)
    }

    fun update(dtMs: Float, onSpawnUnit: (Unit) -> kotlin.Unit) {
        pulseTimer += dtMs
        if (captureAnimTimerMs >= 0f) {
            captureAnimTimerMs += dtMs
            if (captureAnimTimerMs >= GameConfig.BASE_CAPTURE_POP_DURATION_MS) {
                captureAnimTimerMs = -1f
            }
        }
        if (hitShakeRemainingMs > 0f) {
            hitShakeRemainingMs = (hitShakeRemainingMs - dtMs).coerceAtLeast(0f)
            val progress = if (hitShakeDurationMs > 0f) (hitShakeRemainingMs / hitShakeDurationMs) else 0f
            val amp = hitShakeIntensity * progress * progress
            hitShakeOffsetX = (Random.nextFloat() * 2f - 1f) * amp
            hitShakeOffsetY = (Random.nextFloat() * 2f - 1f) * amp
        } else if (hitShakeOffsetX != 0f || hitShakeOffsetY != 0f) {
            hitShakeOffsetX = 0f
            hitShakeOffsetY = 0f
        }

        // Unit regeneration (owned bases only)
        if (ownerId != 0) {
            regenTimer += dtMs
            if (regenTimer >= type.regenRateMs) {
                regenTimer = 0f
                if (unitCount < maxUnits) {
                    unitCount++
                }
            }
        }

        // Unit dispatching logic
        targetBase?.let { target ->
            if (sendingUnitsCount > 0) {
                spawnTimer += dtMs
                if (spawnTimer >= GameConfig.SPAWN_INTERVAL_MS) {
                    spawnTimer = 0f
                    if (unitCount > 0) {
                        unitCount--
                        sendingUnitsCount--

                        // Angular spread +- 30 degrees (PI / 6 radians, total PI / 3)
                        val toTarget = target.position.sub(position).normalize()
                        val angle = (Random.nextFloat() - 0.5f) * (Math.PI.toFloat() / 3f)
                        val cosA = cos(angle)
                        val sinA = sin(angle)
                        val spreadDir = Vector2(
                            toTarget.x * cosA - toTarget.y * sinA,
                            toTarget.x * sinA + toTarget.y * cosA
                        )
                        val spawnPos = position.add(spreadDir.mul(radius * 0.7f))

                        val newUnit = Unit(
                            id = "u_${System.currentTimeMillis()}_${Random.nextInt(10000)}",
                            position = spawnPos,
                            ownerId = ownerId,
                            target = target,
                            sourceBase = this
                        )
                        onSpawnUnit(newUnit)
                    }
                    if (sendingUnitsCount <= 0 || unitCount <= 0) {
                        sendingUnitsCount = 0
                        targetBase = null
                    }
                }
            } else {
                targetBase = null
            }
        }
    }

    fun resetRegenTimer() {
        regenTimer = 0f
    }

    fun isSendingUnits(): Boolean = sendingUnitsCount > 0 && targetBase != null

    fun stopSendingUnits() {
        sendingUnitsCount = 0
        targetBase = null
    }

    /**
     * Checks whether [point] lies inside this base's polygon [region] using ray-casting.
     */
    fun containsPointInRegion(point: Vector2): Boolean {
        val n = region.size
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = region[i].x
            val yi = region[i].y
            val xj = region[j].x
            val yj = region[j].y

            val intersects = ((yi > point.y) != (yj > point.y)) &&
                (point.x < (xj - xi) * (point.y - yi) / (yj - yi) + xi)
            if (intersects) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    fun sendUnitsTo(target: Base, ratio: Float = 1.0f): Int {
        if (unitCount <= 0 || target === this) return 0
        val amount = (unitCount * ratio).toInt().coerceAtLeast(1)
        targetBase = target
        sendingUnitsCount += amount
        spawnTimer = GameConfig.SPAWN_INTERVAL_MS.toFloat() // First unit leaves immediately
        return amount
    }
}
