package cdev.wargame.core

import android.content.Context
import cdev.wargame.ai.AiAgent
import cdev.wargame.ai.AiTactic
import cdev.wargame.audio.SoundManager
import cdev.wargame.effects.CaptureArcTextSystem
import cdev.wargame.effects.FeedbackRingSystem
import cdev.wargame.effects.NotificationSystem
import cdev.wargame.effects.ParticleSystem
import cdev.wargame.effects.Residuals
import cdev.wargame.entities.Base
import cdev.wargame.entities.BlockedRegion
import cdev.wargame.entities.DestructibleBlock
import cdev.wargame.entities.Obstacle
import cdev.wargame.entities.Unit
import cdev.wargame.levels.LevelData
import cdev.wargame.levels.LevelLoader
import cdev.wargame.physics.CollisionSystem
import cdev.wargame.physics.SpatialGrid
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class GameStatus {
    RUNNING,
    VICTORY,
    DEFEAT
}

enum class ScreenState {
    MAIN_MENU,
    LEVEL_SELECT,
    PLAYING
}

class DragState {
    var active: Boolean = false
    val startBases: MutableList<Base> = mutableListOf()
    var hoverBase: Base? = null
    var pointerX: Float = 0f
    var pointerY: Float = 0f

    fun reset() {
        active = false
        startBases.clear()
        hoverBase = null
    }
}

class GameEngine(
    val soundManager: SoundManager = SoundManager(),
    val particleSystem: ParticleSystem = ParticleSystem(),
    val residuals: Residuals = Residuals(),
    val feedbackRings: FeedbackRingSystem = FeedbackRingSystem(),
    val notifications: NotificationSystem = NotificationSystem(),
    val captureArcTexts: CaptureArcTextSystem = CaptureArcTextSystem()
) {
    val stateLock = Any()
    val collisionSystem = CollisionSystem(
        particleSystem = particleSystem,
        soundManager = soundManager,
        residuals = residuals,
        feedbackRings = feedbackRings,
        onBaseCaptured = { capturedBase, prevOwnerId, newOwnerId ->
            // Immediately deselect if a currently selected player base is captured by an enemy
            if (newOwnerId != 1 && dragState.active) {
                if (dragState.startBases.remove(capturedBase) && dragState.startBases.isEmpty()) {
                    dragState.reset()
                }
            }
            if (GameConfig.BG_DOT_SHOCKWAVE_ENABLED) {
                enqueueDotShockwave(
                    x = capturedBase.position.x,
                    y = capturedBase.position.y,
                    startRadius = capturedBase.radius,
                    color = GameConfig.getFaction(newOwnerId).primaryColor
                )
            }
            if (GameConfig.BASE_CAPTURE_EFFECT_ENABLED && GameConfig.BASE_CAPTURE_SHAKE_ENABLED) {
                val playerInvolved = (prevOwnerId == 1 || newOwnerId == 1)
                val mult = if (playerInvolved) 1.0f else 0.55f
                triggerCameraShake(
                    intensity = GameConfig.BASE_CAPTURE_SHAKE_INTENSITY * mult,
                    durationMs = GameConfig.BASE_CAPTURE_SHAKE_DURATION_MS
                )
            }
            if (GameConfig.CAPTURE_ARC_TEXT_ENABLED) {
                if (newOwnerId == 1 && (!GameConfig.CAPTURE_ARC_TEXT_ONLY_ENEMY || prevOwnerId > 1)) {
                    captureArcTexts.spawn(
                        base = capturedBase,
                        text = GameConfig.CAPTURE_ARC_TEXT_LABEL,
                        color = GameConfig.COLOR_CAPTURE_ARC_TEXT
                    )
                } else if (GameConfig.CAPTURE_ARC_TEXT_LOST_ENABLED && prevOwnerId == 1 && newOwnerId != 1) {
                    val lostColor = if (GameConfig.CAPTURE_ARC_TEXT_LOST_USE_ENEMY_COLOR) {
                        GameConfig.getFaction(newOwnerId).primaryColor
                    } else {
                        GameConfig.COLOR_CAPTURE_ARC_TEXT_LOST
                    }
                    captureArcTexts.spawn(
                        base = capturedBase,
                        text = GameConfig.CAPTURE_ARC_TEXT_LOST_LABEL,
                        color = lostColor
                    )
                }
            }
        }
    )
    private val unitGrid = SpatialGrid<Unit>(cellSize = 20f)
    private val blockGrid = SpatialGrid<DestructibleBlock>(cellSize = 20f)
    private var blockGridDirty: Boolean = true
    private var destructibleIntroActive: Boolean = false

    @Volatile var screenState: ScreenState = ScreenState.MAIN_MENU
    var activeMenuTab: Int = 2 // 0 = TECH, 1 = SHOP, 2 = HOME, 3 = PROFILE, 4 = ARMORY
    var isSettingsModalOpen: Boolean = false
    var campaignManager: CampaignManager? = null

    val bases = mutableListOf<Base>()
    val units = mutableListOf<Unit>()
    val obstacles = mutableListOf<Obstacle>()
    val blockedRegions = mutableListOf<BlockedRegion>()
    @Volatile var blockedHatchPhase: Float = 0f
    val destructibleBlocks = mutableListOf<DestructibleBlock>()
    val destructibleRegionPolygons = mutableListOf<BlockedRegion>() // World-space polygons kept for 1x background dot masking
    private var nextDestructibleIdleAnimMs: Float = 600f
    val aiAgents = mutableListOf<AiAgent>()

    // Precomputed base-to-base visibility/reachability affected by static blockedRegions (computed once per level load)
    private var baseBlockedMatrix: Array<BooleanArray> = emptyArray()
    private val baseIndexById = HashMap<String, Int>()
    val reachableBasesById = HashMap<String, List<Base>>()

    val dragState = DragState()

    @Volatile var status: GameStatus = GameStatus.RUNNING
    @Volatile var isPaused: Boolean = false
    @Volatile var currentLevelIndex: Int = 1
    @Volatile var levelGeneration: Int = 0
    @Volatile var levelName: String = "Operation"
    @Volatile var levelElapsedMs: Long = 0L
    @Volatile var lastRunWasNewRecord: Boolean = false
    @Volatile var levelMovesCount: Int = 0
    @Volatile var lastRunWasMovesRecord: Boolean = false
    @Volatile var currentStarTime2Sec: Float = GameConfig.DEFAULT_STAR_TIME_2_SEC
    @Volatile var currentStarTime3Sec: Float = GameConfig.DEFAULT_STAR_TIME_3_SEC
    @Volatile var currentShieldMoves1: Int = GameConfig.DEFAULT_SHIELD_MOVES_1
    @Volatile var currentShieldMoves2: Int = GameConfig.DEFAULT_SHIELD_MOVES_2
    @Volatile var currentShieldMoves3: Int = GameConfig.DEFAULT_SHIELD_MOVES_3
    @Volatile var lastEarnedStars: Int = 0
    @Volatile var lastEarnedShields: Int = 0
    private var levelElapsedFloatMs: Float = 0f
    @Volatile var debugFps: Int = 0
    @Volatile var debugAvgFps1s: Int = 0
    @Volatile var debugFrameTimeMs: Float = 0f

    // Fixed-size ring buffer of base-capture dot shockwaves consumed by CanvasRenderer
    val dotShockwaveX = FloatArray(8)
    val dotShockwaveY = FloatArray(8)
    val dotShockwaveStartR = FloatArray(8)
    val dotShockwaveColor = IntArray(8)
    val dotShockwaveStartMs = LongArray(8)
    private var dotShockwaveCursor: Int = 0

    fun enqueueDotShockwave(x: Float, y: Float, startRadius: Float, color: Int) {
        val idx = dotShockwaveCursor
        dotShockwaveCursor = (dotShockwaveCursor + 1) % dotShockwaveX.size
        dotShockwaveX[idx] = x
        dotShockwaveY[idx] = y
        dotShockwaveStartR[idx] = startRadius
        dotShockwaveColor[idx] = color
        dotShockwaveStartMs[idx] = System.currentTimeMillis()
    }

    // 2D Camera state (zoom & logical center offset)
    @Volatile var cameraZoom: Float = GameConfig.CAMERA_PLAY_ZOOM
    @Volatile var cameraX: Float = 0f
    @Volatile var cameraY: Float = 0f
    @Volatile var shakeOffsetX: Float = 0f
    @Volatile var shakeOffsetY: Float = 0f
    private var shakeRemainingMs: Float = 0f
    private var shakeDurationMs: Float = 0f
    private var shakeIntensity: Float = 0f
    private var levelIntroTimerMs: Float = 0f
    private var levelOutroTimerMs: Float = 0f
    private var outroStartZoom: Float = GameConfig.CAMERA_PLAY_ZOOM

    var screenWidth: Int = 1080
    var screenHeight: Int = 1920
    var aspect: Float = 9f / 16f
    var isPortrait: Boolean = true

    var onLevelCompleted: ((Int) -> kotlin.Unit)? = null

    fun setupScreenBounds(width: Int, height: Int) {
        synchronized(stateLock) {
            screenWidth = width
            screenHeight = height
            aspect = width.toFloat() / height.toFloat().coerceAtLeast(1f)
            isPortrait = width < height
        }
    }

    fun loadLevel(levelIndex: Int, context: Context, startPlaying: Boolean = true) {
        val levelData: LevelData = LevelLoader.loadLevel(context, levelIndex)
        loadLevelData(levelData, levelIndex, startPlaying)
    }

    fun loadLevelData(levelData: LevelData, levelIndex: Int = 1, startPlaying: Boolean = true) {
        synchronized(stateLock) {
            currentLevelIndex = levelIndex
            levelGeneration++
            levelName = levelData.name
            currentStarTime2Sec = levelData.starTime2Sec
            currentStarTime3Sec = levelData.starTime3Sec
            currentShieldMoves1 = levelData.shieldMoves1
            currentShieldMoves2 = levelData.shieldMoves2
            currentShieldMoves3 = levelData.shieldMoves3
            lastEarnedStars = 0
            lastEarnedShields = 0

            bases.clear()
            units.clear()
            obstacles.clear()
            blockedRegions.clear()
            destructibleBlocks.clear()
            destructibleRegionPolygons.clear()
            blockGrid.clear()
            blockGridDirty = true
            aiAgents.clear()
            particleSystem.clear()
            residuals.clear()
            feedbackRings.clear()
            notifications.clear()
            captureArcTexts.clear()
            for (i in dotShockwaveStartMs.indices) {
                dotShockwaveStartMs[i] = 0L
            }
            dragState.reset()
            status = GameStatus.RUNNING
            isPaused = false
            isSettingsModalOpen = false
            levelElapsedFloatMs = 0f
            levelElapsedMs = 0L
            lastRunWasNewRecord = false
            levelMovesCount = 0
            lastRunWasMovesRecord = false

            if (startPlaying) {
                screenState = ScreenState.PLAYING
                cameraZoom = GameConfig.CAMERA_START_ZOOM
            } else {
                cameraZoom = GameConfig.CAMERA_PLAY_ZOOM
            }
            cameraX = 0f
            cameraY = 0f
            shakeOffsetX = 0f
            shakeOffsetY = 0f
            shakeRemainingMs = 0f
            levelIntroTimerMs = 0f
            levelOutroTimerMs = 0f
            outroStartZoom = cameraZoom

            // Instantiate bases
            for (b in levelData.bases) {
                val type = cdev.wargame.entities.BaseType.fromString(b.type)
                bases.add(
                    Base(
                        id = b.id,
                        position = Vector2(b.x, b.y),
                        ownerId = b.ownerId,
                        unitCount = b.initialUnits,
                        type = type,
                        region = b.region
                    )
                )
            }

            // Instantiate obstacles
            for (o in levelData.obstacles) {
                obstacles.add(
                    Obstacle(
                        id = o.id,
                        position = Vector2(o.x, o.y),
                        radius = o.radius,
                        type = o.type
                    )
                )
            }

            // Instantiate impassable blocked regions
            for (br in levelData.blockedRegions) {
                if (br.points.size >= 3) {
                    blockedRegions.add(BlockedRegion(id = br.id, points = br.points))
                }
            }

            // Precompute all valid/blocked base-to-base connections once for this level
            precomputeBaseConnections()

            // Spawn destructible square blocks inside destructible regions (regions themselves are not rendered)
            for (dr in levelData.destructibleRegions) {
                if (dr.points.size >= 3) {
                    val worldPts = dr.points.map { Vector2(dr.x + it.x, dr.y + it.y) }
                    destructibleRegionPolygons.add(BlockedRegion(id = dr.id, points = worldPts))
                    destructibleBlocks.addAll(
                        DestructibleBlock.spawnInPolygon(
                            relativePoints = dr.points,
                            logicalCenter = Vector2(dr.x, dr.y),
                            blockSize = dr.blockSize ?: GameConfig.DESTRUCTIBLE_BLOCK_SIZE,
                            gap = dr.gap ?: GameConfig.DESTRUCTIBLE_BLOCK_GAP,
                            hp = dr.hp,
                            angleDeg = dr.angle,
                            alignX = dr.alignX,
                            alignY = dr.alignY,
                            originMode = dr.originMode,
                            staggerAxis = dr.staggerAxis,
                            staggerParity = dr.staggerParity
                        )
                    )
                }
            }
            setupDestructibleBlockIntro()

            // Instantiate AI agents for all enemy factions present with distinct random tactics
            val enemyOwnerIds = bases.map { it.ownerId }.filter { it > 1 }.distinct()
            val shuffledTactics = AiTactic.entries.shuffled()
            for ((idx, ownerId) in enemyOwnerIds.withIndex()) {
                val tactic = if (GameConfig.AI_TACTICS_ENABLED) {
                    shuffledTactics[idx % shuffledTactics.size]
                } else {
                    AiTactic.CLASSIC
                }
                aiAgents.add(AiAgent(ownerId, tactic))
            }
        }
    }

    fun restartLevel(context: Context) {
        loadLevel(currentLevelIndex, context, startPlaying = true)
    }

    fun loadRandomLevel(context: Context, startPlaying: Boolean = true): Int {
        val randomLvl = LevelLoader.pickRandomLevelIndex(context, excludeIndex = currentLevelIndex)
        campaignManager?.currentLevel = randomLvl
        loadLevel(randomLvl, context, startPlaying = startPlaying)
        return randomLvl
    }

    fun startCampaign(context: Context) {
        loadRandomLevel(context, startPlaying = true)
    }

    fun update(dtMs: Float) {
        var completedLvl: Int? = null

        synchronized(stateLock) {
            if (isPaused) return

            val dtSec = dtMs / 1000f

            // When in Main Menu or Level Select, background is handled by LivingBackgroundView
            if (screenState == ScreenState.MAIN_MENU || screenState == ScreenState.LEVEL_SELECT) {
                for (base in bases) {
                    base.pulseTimer += dtMs
                }
                particleSystem.update(dtMs)
                return
            }

            // 1. Update level elapsed timer (only while actively playing and running)
            if (status == GameStatus.RUNNING) {
                levelElapsedFloatMs += dtMs
                levelElapsedMs = levelElapsedFloatMs.toLong()
            }

            // 1. Update bases (regeneration & unit dispatching)
            val spawnedUnits = mutableListOf<Unit>()
            for (base in bases) {
                base.update(dtMs) { newUnit ->
                    spawnedUnits += newUnit
                }
            }
            if (spawnedUnits.isNotEmpty()) {
                units.addAll(spawnedUnits)
            }

            // 2. Update AI agents
            if (status == GameStatus.RUNNING) {
                for (ai in aiAgents) {
                    ai.update(dtMs, bases, units, reachableBasesById, destructibleBlocks)
                }
            }

            // 3. Rebuild O(N) spatial grids & update units steering and positions
            unitGrid.clear()
            for (i in 0 until units.size) {
                val u = units[i]
                if (!u.isDead) {
                    unitGrid.insert(u, u.position.x, u.position.y)
                }
            }
            if (blockGridDirty) {
                blockGrid.clear()
                for (i in 0 until destructibleBlocks.size) {
                    val b = destructibleBlocks[i]
                    if (!b.isDestroyed) {
                        blockGrid.insert(b, b.position.x, b.position.y)
                    }
                }
                blockGridDirty = false
            }

            for (i in 0 until units.size) {
                val unit = units[i]
                if (!unit.isDead) {
                    SteeringBehavior.applySteering(unit, units, bases, obstacles, blockedRegions, dtSec, unitGrid, feedbackRings)
                    unit.updatePosition(dtSec)
                }
            }

            // 4. Handle collisions & arrivals (O(N) via spatial grids)
            val blocksDestroyed = collisionSystem.handleCollisions(units, bases, destructibleBlocks, unitGrid, blockGrid)
            if (blocksDestroyed) {
                blockGridDirty = true
            }

            // 5. Update particle effects, residuals, feedback rings, notifications & rotating obstacles
            particleSystem.update(dtMs)
            residuals.update(dtMs)
            feedbackRings.update(dtMs)
            notifications.update(dtMs)
            captureArcTexts.update(dtMs)
            for (i in 0 until obstacles.size) {
                obstacles[i].update(dtSec)
            }
            if (GameConfig.BLOCKED_REGION_HATCH_ANIM_ENABLED && blockedRegions.isNotEmpty()) {
                var nextPhase = (blockedHatchPhase + GameConfig.BLOCKED_REGION_HATCH_SCROLL_SPEED * dtSec) % 1f
                if (nextPhase < 0f) nextPhase += 1f
                blockedHatchPhase = nextPhase
            }
            if (destructibleIntroActive) {
                var allDone = true
                for (i in 0 until destructibleBlocks.size) {
                    if (!destructibleBlocks[i].updateIntro(dtMs)) {
                        allDone = false
                    }
                }
                if (allDone) {
                    destructibleIntroActive = false
                }
            }
            if (GameConfig.DESTRUCTIBLE_IDLE_ANIM_ENABLED && destructibleBlocks.isNotEmpty()) {
                for (i in 0 until destructibleBlocks.size) {
                    val blk = destructibleBlocks[i]
                    if (blk.isIdleAnimating) {
                        blk.updateIdleAnim(dtMs)
                    }
                }
                if (!destructibleIntroActive) {
                    nextDestructibleIdleAnimMs -= dtMs
                    if (nextDestructibleIdleAnimMs <= 0f) {
                        val minMs = GameConfig.DESTRUCTIBLE_IDLE_ANIM_INTERVAL_MIN_MS.coerceAtLeast(50f)
                        val maxMs = GameConfig.DESTRUCTIBLE_IDLE_ANIM_INTERVAL_MAX_MS.coerceAtLeast(minMs)
                        nextDestructibleIdleAnimMs = minMs + kotlin.random.Random.nextFloat() * (maxMs - minMs)
                        val count = destructibleBlocks.size
                        for (attempt in 0 until 6) {
                            val candidate = destructibleBlocks[kotlin.random.Random.nextInt(count)]
                            if (!candidate.isDestroyed && candidate.introDone && !candidate.isIdleAnimating) {
                                candidate.startShrinkPulse()
                                break
                            }
                        }
                    }
                }
            }

            // Update subtle camera shake
            if (shakeRemainingMs > 0f) {
                shakeRemainingMs = (shakeRemainingMs - dtMs).coerceAtLeast(0f)
                val progress = if (shakeDurationMs > 0f) (shakeRemainingMs / shakeDurationMs) else 0f
                val currentAmp = shakeIntensity * progress * progress
                shakeOffsetX = (Random.nextFloat() * 2f - 1f) * currentAmp
                shakeOffsetY = (Random.nextFloat() * 2f - 1f) * currentAmp
            } else if (shakeOffsetX != 0f || shakeOffsetY != 0f) {
                shakeOffsetX = 0f
                shakeOffsetY = 0f
            }

            // 5.5 Update Camera (Intro zoom-in while RUNNING, Outro zoom-out on VICTORY / DEFEAT)
            if (status == GameStatus.RUNNING) {
                if (levelIntroTimerMs < GameConfig.CAMERA_INTRO_DURATION_MS) {
                    levelIntroTimerMs = (levelIntroTimerMs + dtMs).coerceAtMost(GameConfig.CAMERA_INTRO_DURATION_MS)
                    val t = (levelIntroTimerMs / GameConfig.CAMERA_INTRO_DURATION_MS).coerceIn(0f, 1f)
                    val inv = 1f - t
                    val easeOutCubic = 1f - inv * inv * inv
                    cameraZoom = GameConfig.CAMERA_START_ZOOM +
                        (GameConfig.CAMERA_PLAY_ZOOM - GameConfig.CAMERA_START_ZOOM) * easeOutCubic
                } else {
                    cameraZoom = GameConfig.CAMERA_PLAY_ZOOM
                }
            } else {
                if (levelOutroTimerMs < GameConfig.CAMERA_OUTRO_DURATION_MS) {
                    levelOutroTimerMs = (levelOutroTimerMs + dtMs).coerceAtMost(GameConfig.CAMERA_OUTRO_DURATION_MS)
                    val t = (levelOutroTimerMs / GameConfig.CAMERA_OUTRO_DURATION_MS).coerceIn(0f, 1f)
                    val easeInOut = t * t * (3f - 2f * t)
                    cameraZoom = outroStartZoom +
                        (GameConfig.CAMERA_END_ZOOM - outroStartZoom) * easeInOut
                }
            }

            // 6. Check Win/Loss conditions
            if (status == GameStatus.RUNNING) {
                val playerBases = bases.count { it.ownerId == 1 }
                val playerUnits = units.count { it.ownerId == 1 }
                val enemyBases = bases.count { it.ownerId > 1 }
                val enemyUnits = units.count { it.ownerId > 1 }

                if (playerBases == 0 && playerUnits == 0) {
                    status = GameStatus.DEFEAT
                    outroStartZoom = cameraZoom
                    levelOutroTimerMs = 0f
                    dragState.reset()
                    soundManager.playDefeat()
                    campaignManager?.recordDefeat(currentLevelIndex)
                } else if (enemyBases == 0 && enemyUnits == 0 && playerBases > 0) {
                    status = GameStatus.VICTORY
                    outroStartZoom = cameraZoom
                    levelOutroTimerMs = 0f
                    dragState.reset()
                    soundManager.playVictory()
                    completedLvl = currentLevelIndex
                }
            }
        }

        completedLvl?.let { lvl ->
            onLevelCompleted?.invoke(lvl)
        }
    }

    fun triggerCameraShake(intensity: Float, durationMs: Float) {
        if (intensity <= 0f || durationMs <= 0f) return
        if (intensity >= shakeIntensity || shakeRemainingMs <= 0f) {
            shakeIntensity = intensity
        }
        shakeDurationMs = durationMs.coerceAtLeast(shakeRemainingMs)
        shakeRemainingMs = shakeDurationMs
    }

    /**
     * Assigns level-start reveal delays to all [destructibleBlocks] either randomly
     * or as a directional wave sweeping from a random angle.
     */
    private fun setupDestructibleBlockIntro() {
        val count = destructibleBlocks.size
        if (!GameConfig.DESTRUCTIBLE_INTRO_ENABLED || count == 0) {
            destructibleIntroActive = false
            for (i in 0 until count) {
                destructibleBlocks[i].introDone = true
            }
            return
        }

        val startDelay = GameConfig.DESTRUCTIBLE_INTRO_START_DELAY_MS.coerceAtLeast(0f)
        val spread = GameConfig.DESTRUCTIBLE_INTRO_SPREAD_MS.coerceAtLeast(0f)
        val minBlockDelay = GameConfig.DESTRUCTIBLE_INTRO_BLOCK_DELAY_MIN_MS.coerceAtLeast(0f)
        val maxBlockDelay = GameConfig.DESTRUCTIBLE_INTRO_BLOCK_DELAY_MAX_MS.coerceAtLeast(minBlockDelay)
        val blockDelaySpan = maxBlockDelay - minBlockDelay
        val minPopDur = GameConfig.DESTRUCTIBLE_INTRO_POP_DURATION_MIN_MS.coerceAtLeast(1f)
        val maxPopDur = GameConfig.DESTRUCTIBLE_INTRO_POP_DURATION_MAX_MS.coerceAtLeast(minPopDur)
        val popDurSpan = maxPopDur - minPopDur
        val useWave = when (GameConfig.DESTRUCTIBLE_INTRO_MODE.lowercase()) {
            "wave" -> true
            "random" -> false
            else -> Random.nextBoolean()
        }

        if (!useWave) {
            for (i in 0 until count) {
                val b = destructibleBlocks[i]
                val extraBlockDelay = minBlockDelay + Random.nextFloat() * blockDelaySpan
                b.introDelayMs = startDelay + Random.nextFloat() * spread + extraBlockDelay
                b.introPopDurationMs = minPopDur + Random.nextFloat() * popDurSpan
                b.introDone = false
            }
        } else {
            val angle = Random.nextFloat() * (Math.PI.toFloat() * 2f)
            val dirX = cos(angle)
            val dirY = sin(angle)
            var minProj = Float.MAX_VALUE
            var maxProj = -Float.MAX_VALUE
            for (i in 0 until count) {
                val pos = destructibleBlocks[i].position
                val proj = pos.x * dirX + pos.y * dirY
                if (proj < minProj) minProj = proj
                if (proj > maxProj) maxProj = proj
            }
            val span = (maxProj - minProj).coerceAtLeast(1f)
            for (i in 0 until count) {
                val b = destructibleBlocks[i]
                val proj = b.position.x * dirX + b.position.y * dirY
                val norm = ((proj - minProj) / span).coerceIn(0f, 1f)
                val extraBlockDelay = minBlockDelay + Random.nextFloat() * blockDelaySpan
                b.introDelayMs = startDelay + norm * spread + extraBlockDelay
                b.introPopDurationMs = minPopDur + Random.nextFloat() * popDurSpan
                b.introDone = false
            }
        }
        destructibleIntroActive = true
    }

    /**
     * Precomputes all base-to-base connections blocked by static [blockedRegions] once per level load.
     */
    private fun precomputeBaseConnections() {
        val count = bases.size
        baseIndexById.clear()
        reachableBasesById.clear()
        baseBlockedMatrix = Array(count) { BooleanArray(count) }

        for (i in 0 until count) {
            baseIndexById[bases[i].id] = i
        }

        if (blockedRegions.isNotEmpty()) {
            for (i in 0 until count) {
                val posA = bases[i].position
                for (j in i + 1 until count) {
                    val blocked = isPathBlocked(posA, bases[j].position)
                    baseBlockedMatrix[i][j] = blocked
                    baseBlockedMatrix[j][i] = blocked
                }
            }
        }

        for (i in 0 until count) {
            val reachable = ArrayList<Base>(count)
            val row = baseBlockedMatrix[i]
            for (j in 0 until count) {
                if (i != j && !row[j]) {
                    reachable.add(bases[j])
                }
            }
            reachableBasesById[bases[i].id] = reachable
        }
    }

    /**
     * O(1) lookup whether the straight path between two bases is blocked by any [blockedRegions].
     */
    fun isBaseConnectionBlocked(from: Base, to: Base): Boolean {
        if (from === to) return false
        val i = baseIndexById[from.id]
        val j = baseIndexById[to.id]
        if (i != null && j != null && i < baseBlockedMatrix.size && j < baseBlockedMatrix.size) {
            return baseBlockedMatrix[i][j]
        }
        return isPathBlocked(from.position, to.position)
    }

    /**
     * Returns true if the straight path between [start] and [end] crosses any impassable blocked region.
     */
    fun isPathBlocked(start: Vector2, end: Vector2): Boolean {
        for (region in blockedRegions) {
            if (region.intersectsSegment(start, end)) {
                return true
            }
        }
        return false
    }

    // Get distribution of power (units in bases + units in air) by faction
    fun getFactionPowerCounts(): Map<Int, Int> {
        synchronized(stateLock) {
            val counts = mutableMapOf<Int, Int>()
            for (b in bases) {
                counts[b.ownerId] = (counts[b.ownerId] ?: 0) + b.unitCount
            }
            for (u in units) {
                if (!u.isDead) {
                    counts[u.ownerId] = (counts[u.ownerId] ?: 0) + 1
                }
            }
            return counts
        }
    }
}
