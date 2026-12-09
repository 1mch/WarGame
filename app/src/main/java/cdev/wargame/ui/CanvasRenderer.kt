package cdev.wargame.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import cdev.wargame.core.GameConfig
import cdev.wargame.core.GameEngine
import cdev.wargame.core.ScreenState
import cdev.wargame.core.UnitShape
import cdev.wargame.core.Vector2
import cdev.wargame.effects.FeedbackRingLayer
import cdev.wargame.effects.FeedbackRingStyle
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class CanvasRenderer {

    var width: Int = 1080
    var height: Int = 1920
    var baseScale: Float = 3f
    var scale: Float = 3f
    var centerX: Float = 540f
    var centerY: Float = 960f
    var cameraX: Float = 0f
    var cameraY: Float = 0f
    var s: Float = 3f
    var isPortrait: Boolean = true

    // Paints for 2D Battlefield Rendering
    private val bgPaint = Paint().apply {
        color = GameConfig.COLOR_BACKGROUND
        style = Paint.Style.FILL
    }

    private val dotGridPaint = Paint().apply {
        color = GameConfig.COLOR_BG_DOT
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.SQUARE
    }

    // Cached background dot-grid (grouped into far dots + per-(base, band) rings once per level load)
    private val dotTintBands = 5
    private var farDotLogical = FloatArray(0)
    private var farDotScreen = FloatArray(0)
    private var farDotCount: Int = 0
    private var baseBandLogical: Array<FloatArray> = emptyArray()
    private var baseBandScreen: Array<FloatArray> = emptyArray()
    private var baseBandCounts: IntArray = IntArray(0)
    private var cachedDotBaseCount: Int = 0
    private var cachedDotLevelGen: Int = -1
    private var cachedDotWidth: Int = -1
    private var cachedDotHeight: Int = -1
    private var cachedScreenCamX: Float = Float.NaN
    private var cachedScreenCamY: Float = Float.NaN
    private var cachedScreenScale: Float = Float.NaN

    // O(1) dot-grid visibility mask for base-capture dot shockwaves
    private var dotGridColsHalf: Int = 0
    private var dotGridRowsHalf: Int = 0
    private var dotGridCols: Int = 0
    private var dotGridRows: Int = 0
    private var dotGridSpacing: Float = GameConfig.BG_DOT_GRID_SPACING
    private var dotVisibleMask = BooleanArray(0)

    // Pool for subtle randomly pulsing background dots (zero per-frame allocations)
    private val pulseDotX = FloatArray(GameConfig.BG_DOT_PULSE_MAX_ACTIVE)
    private val pulseDotY = FloatArray(GameConfig.BG_DOT_PULSE_MAX_ACTIVE)
    private val pulseDotStartMs = LongArray(GameConfig.BG_DOT_PULSE_MAX_ACTIVE)
    private val pulseDotDurationMs = FloatArray(GameConfig.BG_DOT_PULSE_MAX_ACTIVE)
    private var nextDotPulseSpawnMs: Long = 0L
    private val dotPulseRandom = java.util.Random()

    private val baseFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val baseGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val baseGlowShaders = arrayOfNulls<RadialGradient>(8)
    private val baseGlowShaderAlphas = IntArray(8) { -1 }
    private val baseGlowMatrix = Matrix()
    private val baseRingBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val baseRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val baseSelectRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }
    private val baseSelectedFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val tetherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
        color = GameConfig.COLOR_TETHER_VALID
    }
    private val tetherArrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = GameConfig.COLOR_TETHER_VALID
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val unitBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = GameConfig.COLOR_UNIT_BORDER
    }
    private val unitTipPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val residualPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val feedbackRingPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rockFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = GameConfig.COLOR_OBSTACLE_FILL
    }
    private val rockStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = GameConfig.COLOR_OBSTACLE_RING
    }
    private val rockInnerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = GameConfig.COLOR_OBSTACLE_FILL
    }
    private val rockInnerStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
        color = GameConfig.COLOR_OBSTACLE_HATCH
    }
    private val rockArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = GameConfig.COLOR_OBSTACLE_ARCS
    }
    private val regionFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val regionStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val blockedHatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val destructibleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val destructibleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val debugBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(170, 9, 13, 22)
    }
    private val debugTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.LEFT
    }
    private val notifBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val notifBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val notifTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val captureArcTextPaint = Paint(
        Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
    ).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val captureArcBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val captureLetterWidths = FloatArray(32)

    private val arcRect = RectF()
    private val path = Path()
    private val factionUnitPaths = Array(8) { Path() }
    private val factionUnitUsed = BooleanArray(8)

    fun setTypeface(typeface: Typeface) {
        textPaint.typeface = typeface
        notifTextPaint.typeface = typeface
    }

    fun setCaptureArcTypeface(typeface: Typeface) {
        captureArcTextPaint.typeface = typeface
    }

    fun resize(w: Int, h: Int) {
        width = w
        height = h
        isPortrait = width < height
        baseScale = width / GameConfig.LOGICAL_WIDTH
        s = baseScale
        scale = s
        centerX = width / 2.0f
        centerY = height / 2.0f
    }

    fun toScreenX(x: Float): Float = centerX + (x - cameraX) * scale
    fun toScreenY(y: Float): Float = centerY + (y - cameraY) * scale
    fun toScreenRadius(r: Float): Float = r * scale
    fun toLogicalX(screenX: Float): Float = (screenX - centerX) / scale + cameraX
    fun toLogicalY(screenY: Float): Float = (screenY - centerY) / scale + cameraY

    fun render(canvas: Canvas, engine: GameEngine) {
        val now = System.currentTimeMillis()

        // Apply active 2D camera zoom & position (+ subtle screen-shake offset)
        val zoom = engine.cameraZoom.coerceAtLeast(0.1f)
        cameraX = engine.cameraX + engine.shakeOffsetX
        cameraY = engine.cameraY + engine.shakeOffsetY
        s = baseScale * zoom
        scale = s

        // 1. Dark Neutral Background
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // 2..8. Render Warped Dot-Grid Background + 2D Battlefield Elements
        synchronized(engine.stateLock) {
            renderBackgroundDots(canvas, engine, now)
            renderGameElements(canvas, engine, now)
        }

        // 9. Optional Debug FPS Badge (bottom-left so it never overlaps top HUD or notch)
        if (GameConfig.SHOW_DEBUG_FPS) {
            renderDebugFps(canvas, engine)
        }
    }

    /**
     * Renders small square dots (BG_DOT_COLUMNS across width), cut out around bases & obstacles.
     * Near bases, dots smoothly tint toward the owning faction color (when owned) and scale up
     * proportionally to the base's garrison count (0 units -> +0%, 100+ units -> up to +100% right next to the base).
     * Grouping into far dots + per-(base, band) rings happens once per level load; screen coordinates
     * are re-projected only when camera moves.
     */
    private fun renderBackgroundDots(canvas: Canvas, engine: GameEngine, now: Long) {
        if (cachedDotLevelGen != engine.levelGeneration || cachedDotWidth != width || cachedDotHeight != height) {
            rebuildWarpedDotGrid(engine)
        }

        val bases = engine.bases
        val baseCount = min(bases.size, cachedDotBaseCount)
        val totalBuckets = baseCount * dotTintBands

        if (cachedScreenCamX != cameraX || cachedScreenCamY != cameraY || cachedScreenScale != scale) {
            val cx = centerX
            val cy = centerY
            val camX = cameraX
            val camY = cameraY
            val sc = scale

            // Project far neutral dots
            val farLen = farDotCount * 2
            var p = 0
            while (p < farLen) {
                farDotScreen[p] = cx + (farDotLogical[p] - camX) * sc
                farDotScreen[p + 1] = cy + (farDotLogical[p + 1] - camY) * sc
                p += 2
            }

            // Project per-(base, band) dots
            for (k in 0 until totalBuckets) {
                val cnt = baseBandCounts[k]
                if (cnt <= 0) continue
                val src = baseBandLogical[k]
                val dst = baseBandScreen[k]
                val len = cnt * 2
                var i = 0
                while (i < len) {
                    dst[i] = cx + (src[i] - camX) * sc
                    dst[i + 1] = cy + (src[i + 1] - camY) * sc
                    i += 2
                }
            }

            cachedScreenCamX = camX
            cachedScreenCamY = camY
            cachedScreenScale = sc
        }

        val baseDotPx = (GameConfig.BG_DOT_SIZE * s).coerceAtLeast(1f)

        // 1. Draw far neutral dots in 1 GPU call
        if (farDotCount > 0) {
            dotGridPaint.color = GameConfig.COLOR_BG_DOT
            dotGridPaint.strokeWidth = baseDotPx
            canvas.drawPoints(farDotScreen, 0, farDotCount * 2, dotGridPaint)
        }

        // 2. Draw near-base dots per (base, intensity band): smooth tint (if owned) + unitCount-driven size
        val baseColor = GameConfig.COLOR_BG_DOT
        val baseR = Color.red(baseColor).toFloat()
        val baseG = Color.green(baseColor).toFloat()
        val baseB = Color.blue(baseColor).toFloat()
        val baseA = Color.alpha(baseColor).toFloat()
        val maxA = GameConfig.BG_DOT_BASE_TINT_MAX_ALPHA.toFloat()
        val maxUnitsForScale = GameConfig.BG_DOT_BASE_SCALE_MAX_UNITS.coerceAtLeast(1f)
        val maxScaleAdd = GameConfig.BG_DOT_BASE_SCALE_MAX_ADD

        for (b in 0 until baseCount) {
            val base = bases[b]
            val ownerId = base.ownerId
            val isOwned = ownerId > 0
            val unitRatio = (base.unitCount.toFloat() / maxUnitsForScale).coerceIn(0f, 1f)

            val facColor = if (isOwned) GameConfig.getFaction(ownerId).primaryColor else baseColor
            val facR = Color.red(facColor).toFloat()
            val facG = Color.green(facColor).toFloat()
            val facB = Color.blue(facColor).toFloat()

            val bucketBase = b * dotTintBands
            for (band in 0 until dotTintBands) {
                val bucketKey = bucketBase + band
                val count = baseBandCounts[bucketKey]
                if (count <= 0) continue

                val w = (band + 1).toFloat() / dotTintBands.toFloat()
                if (isOwned) {
                    val r = (baseR + (facR - baseR) * w).toInt().coerceIn(0, 255)
                    val g = (baseG + (facG - baseG) * w).toInt().coerceIn(0, 255)
                    val bl = (baseB + (facB - baseB) * w).toInt().coerceIn(0, 255)
                    val a = (baseA + (maxA - baseA) * w).toInt().coerceIn(0, 255)
                    dotGridPaint.color = Color.argb(a, r, g, bl)
                } else {
                    dotGridPaint.color = baseColor
                }

                val scaleMult = 1f + maxScaleAdd * unitRatio * w
                dotGridPaint.strokeWidth = (baseDotPx * scaleMult).coerceAtLeast(1f)
                canvas.drawPoints(baseBandScreen[bucketKey], 0, count * 2, dotGridPaint)
            }
        }

        // 3. Subtle random pulsing dots (grow smoothly and shrink back to normal)
        if (GameConfig.BG_DOT_PULSE_ENABLED && farDotCount > 0) {
            if (now >= nextDotPulseSpawnMs) {
                val interval = GameConfig.BG_DOT_PULSE_SPAWN_INTERVAL_MS.coerceAtLeast(30L)
                nextDotPulseSpawnMs = now + (interval * (0.6f + dotPulseRandom.nextFloat() * 0.8f)).toLong()
                // Find a free slot in the pool
                for (slot in pulseDotStartMs.indices) {
                    if (pulseDotStartMs[slot] == 0L) {
                        // Pick a random far dot that is currently visible on screen
                        for (attempt in 0 until 6) {
                            val idx = dotPulseRandom.nextInt(farDotCount)
                            val lx = farDotLogical[idx * 2]
                            val ly = farDotLogical[idx * 2 + 1]
                            val sx = toScreenX(lx)
                            val sy = toScreenY(ly)
                            if (sx in 0f..width.toFloat() && sy in 0f..height.toFloat()) {
                                pulseDotX[slot] = lx
                                pulseDotY[slot] = ly
                                pulseDotStartMs[slot] = now
                                pulseDotDurationMs[slot] =
                                    GameConfig.BG_DOT_PULSE_DURATION_MS * (0.8f + dotPulseRandom.nextFloat() * 0.4f)
                                break
                            }
                        }
                        break
                    }
                }
            }

            val baseRed = Color.red(baseColor)
            val baseGreen = Color.green(baseColor)
            val baseBlue = Color.blue(baseColor)
            val baseAlphaInt = Color.alpha(baseColor)
            val alphaBoost = GameConfig.BG_DOT_PULSE_ALPHA_BOOST
            val pulseScaleAdd = GameConfig.BG_DOT_PULSE_SCALE_ADD

            for (slot in pulseDotStartMs.indices) {
                val startMs = pulseDotStartMs[slot]
                if (startMs == 0L) continue
                val dur = pulseDotDurationMs[slot].coerceAtLeast(1f)
                val t = (now - startMs).toFloat() / dur
                if (t >= 1f || t < 0f) {
                    pulseDotStartMs[slot] = 0L
                    continue
                }
                val wave = sin(t * Math.PI).toFloat()
                val sx = toScreenX(pulseDotX[slot])
                val sy = toScreenY(pulseDotY[slot])
                val a = (baseAlphaInt + alphaBoost * wave).toInt().coerceIn(0, 255)
                dotGridPaint.color = Color.argb(a, baseRed, baseGreen, baseBlue)
                dotGridPaint.strokeWidth = (baseDotPx * (1f + pulseScaleAdd * wave)).coerceAtLeast(1f)
                canvas.drawPoint(sx, sy, dotGridPaint)
            }
        }

        // 4. Dot Shockwave: expanding circular ripple through background dots on base capture
        if (GameConfig.BG_DOT_SHOCKWAVE_ENABLED && dotGridCols > 0) {
            val dur = GameConfig.BG_DOT_SHOCKWAVE_DURATION_MS.coerceAtLeast(100f)
            val maxR = GameConfig.BG_DOT_SHOCKWAVE_MAX_RADIUS
            val band = GameConfig.BG_DOT_SHOCKWAVE_BAND.coerceAtLeast(4f)
            val invBand = 1f / band
            val maxAlpha = GameConfig.BG_DOT_SHOCKWAVE_ALPHA.toFloat()
            val scaleAdd = GameConfig.BG_DOT_SHOCKWAVE_SCALE_ADD
            val sp = dotGridSpacing
            val invSp = 1f / sp

            for (wIdx in engine.dotShockwaveStartMs.indices) {
                val startMs = engine.dotShockwaveStartMs[wIdx]
                if (startMs == 0L) continue
                val age = (now - startMs).toFloat()
                if (age < 0f || age >= dur) {
                    engine.dotShockwaveStartMs[wIdx] = 0L
                    continue
                }
                val t = age / dur
                val ease = 1f - (1f - t) * (1f - t)
                val curR = engine.dotShockwaveStartR[wIdx] + (maxR - engine.dotShockwaveStartR[wIdx]) * ease
                val fadeOut = (1f - t) * (1f - t)
                val cxW = engine.dotShockwaveX[wIdx]
                val cyW = engine.dotShockwaveY[wIdx]
                val col = engine.dotShockwaveColor[wIdx]
                val cR = Color.red(col)
                val cG = Color.green(col)
                val cB = Color.blue(col)

                val reach = curR + band
                val minCol = (((cxW - reach) * invSp).toInt() + dotGridColsHalf).coerceIn(0, dotGridCols - 1)
                val maxCol = (((cxW + reach) * invSp).toInt() + dotGridColsHalf + 1).coerceIn(0, dotGridCols - 1)
                val minRow = (((cyW - reach) * invSp).toInt() + dotGridRowsHalf).coerceIn(0, dotGridRows - 1)
                val maxRow = (((cyW + reach) * invSp).toInt() + dotGridRowsHalf + 1).coerceIn(0, dotGridRows - 1)

                val minRInner = (curR - band).coerceAtLeast(0f)
                val minRInnerSq = minRInner * minRInner
                val maxROuterSq = reach * reach

                for (rIdx in minRow..maxRow) {
                    val ly = (rIdx - dotGridRowsHalf) * sp
                    val dy = ly - cyW
                    val dySq = dy * dy
                    val rowOff = rIdx * dotGridCols
                    for (cIdx in minCol..maxCol) {
                        if (!dotVisibleMask[rowOff + cIdx]) continue
                        val lx = (cIdx - dotGridColsHalf) * sp
                        val dx = lx - cxW
                        val dSq = dx * dx + dySq
                        if (dSq < minRInnerSq || dSq > maxROuterSq) continue
                        val dist = sqrt(dSq)
                        val ringW = 1f - abs(dist - curR) * invBand
                        if (ringW > 0f) {
                            val intensity = ringW * fadeOut
                            val a = (maxAlpha * intensity).toInt().coerceIn(0, 255)
                            if (a > 0) {
                                dotGridPaint.color = Color.argb(a, cR, cG, cB)
                                dotGridPaint.strokeWidth = (baseDotPx * (1f + scaleAdd * intensity)).coerceAtLeast(1f)
                                canvas.drawPoint(toScreenX(lx), toScreenY(ly), dotGridPaint)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun rebuildWarpedDotGrid(engine: GameEngine) {
        cachedDotLevelGen = engine.levelGeneration
        cachedDotWidth = width
        cachedDotHeight = height
        cachedScreenCamX = Float.NaN
        cachedScreenCamY = Float.NaN
        cachedScreenScale = Float.NaN
        for (i in pulseDotStartMs.indices) {
            pulseDotStartMs[i] = 0L
        }

        val spacing = GameConfig.BG_DOT_GRID_SPACING.coerceAtLeast(2f)
        val minZoom = min(
            GameConfig.CAMERA_START_ZOOM,
            min(GameConfig.CAMERA_PLAY_ZOOM, GameConfig.CAMERA_END_ZOOM)
        ).coerceAtLeast(0.5f)
        val safeScale = (baseScale * minZoom).coerceAtLeast(0.1f)

        val halfLogicalW = (width * 0.5f) / safeScale + spacing * 2f
        val halfLogicalH = (height * 0.5f) / safeScale + spacing * 2f
        val colsHalf = ceil(halfLogicalW / spacing).toInt()
        val rowsHalf = ceil(halfLogicalH / spacing).toInt()
        val cols = colsHalf * 2 + 1
        val rows = rowsHalf * 2 + 1
        val total = cols * rows

        dotGridColsHalf = colsHalf
        dotGridRowsHalf = rowsHalf
        dotGridCols = cols
        dotGridRows = rows
        dotGridSpacing = spacing

        if (dotVisibleMask.size < total) {
            dotVisibleMask = BooleanArray(total)
        } else {
            dotVisibleMask.fill(false, 0, total)
        }

        if (farDotLogical.size < total * 2) {
            farDotLogical = FloatArray(total * 2)
            farDotScreen = FloatArray(total * 2)
        }

        val bases = engine.bases
        val baseCount = bases.size
        cachedDotBaseCount = baseCount
        val totalBuckets = baseCount * dotTintBands

        if (baseBandCounts.size < totalBuckets) {
            baseBandLogical = Array(totalBuckets) { FloatArray(64) }
            baseBandScreen = Array(totalBuckets) { FloatArray(64) }
            baseBandCounts = IntArray(totalBuckets)
        } else {
            for (k in 0 until totalBuckets) {
                baseBandCounts[k] = 0
            }
        }

        val obstacles = engine.obstacles
        val obsCount = obstacles.size
        val blockedRegions = engine.blockedRegions
        val blockedCount = blockedRegions.size
        val destructibleRegions = engine.destructibleRegionPolygons
        val destructibleCount = destructibleRegions.size
        val baseMargin = GameConfig.BG_DOT_BASE_CLEAR_MARGIN
        val obsMargin = GameConfig.BG_DOT_OBSTACLE_CLEAR_MARGIN
        val blockedMargin = GameConfig.BG_DOT_BLOCKED_CLEAR_MARGIN
        val destructibleMargin = GameConfig.BG_DOT_DESTRUCTIBLE_CLEAR_MARGIN
        val tintRange = GameConfig.BG_DOT_BASE_TINT_RANGE.coerceAtLeast(1f)

        farDotCount = 0
        for (ry in -rowsHalf..rowsHalf) {
            val ly = ry * spacing
            for (rx in -colsHalf..colsHalf) {
                val lx = rx * spacing
                var hidden = false
                var bestBaseIdx = -1
                var bestStrength = 0f

                for (b in 0 until baseCount) {
                    val base = bases[b]
                    val dx = lx - base.position.x
                    val dy = ly - base.position.y
                    val clearR = base.radius + baseMargin
                    val dSq = dx * dx + dy * dy
                    if (dSq <= clearR * clearR) {
                        hidden = true
                        break
                    }
                    val outerR = clearR + tintRange
                    if (dSq < outerR * outerR) {
                        val dist = sqrt(dSq)
                        val rawT = (1f - (dist - clearR) / tintRange).coerceIn(0f, 1f)
                        val strength = rawT * rawT
                        if (strength > bestStrength) {
                            bestStrength = strength
                            bestBaseIdx = b
                        }
                    }
                }
                if (hidden) continue

                for (o in 0 until obsCount) {
                    val obs = obstacles[o]
                    val dx = lx - obs.position.x
                    val dy = ly - obs.position.y
                    val clearR = obs.radius + obsMargin
                    if (dx * dx + dy * dy <= clearR * clearR) {
                        hidden = true
                        break
                    }
                }
                if (hidden) continue

                if (blockedCount > 0 || destructibleCount > 0) {
                    val pt = Vector2(lx, ly)
                    for (r in 0 until blockedCount) {
                        val region = blockedRegions[r]
                        if (region.containsPoint(pt) ||
                            (blockedMargin > 0f && region.closestPointOnBoundary(pt).second <= blockedMargin)
                        ) {
                            hidden = true
                            break
                        }
                    }
                    if (hidden) continue

                    for (r in 0 until destructibleCount) {
                        val region = destructibleRegions[r]
                        if (region.containsPoint(pt) ||
                            (destructibleMargin > 0f && region.closestPointOnBoundary(pt).second <= destructibleMargin)
                        ) {
                            hidden = true
                            break
                        }
                    }
                    if (hidden) continue
                }

                dotVisibleMask[(ry + rowsHalf) * cols + (rx + colsHalf)] = true

                if (bestBaseIdx >= 0) {
                    val band = ((bestStrength * dotTintBands).toInt()).coerceIn(0, dotTintBands - 1)
                    val bucketKey = bestBaseIdx * dotTintBands + band
                    var arr = baseBandLogical[bucketKey]
                    val pos = baseBandCounts[bucketKey] * 2
                    if (pos + 2 > arr.size) {
                        val nextSize = (arr.size * 2).coerceAtLeast(64)
                        arr = arr.copyOf(nextSize)
                        baseBandLogical[bucketKey] = arr
                        baseBandScreen[bucketKey] = FloatArray(nextSize)
                    }
                    arr[pos] = lx
                    arr[pos + 1] = ly
                    baseBandCounts[bucketKey]++
                } else {
                    val pos = farDotCount * 2
                    farDotLogical[pos] = lx
                    farDotLogical[pos + 1] = ly
                    farDotCount++
                }
            }
        }
    }

    private fun renderDebugFps(canvas: Canvas, engine: GameEngine) {
        val fps = engine.debugFps
        val avgFps1s = engine.debugAvgFps1s
        val frameMs = engine.debugFrameTimeMs
        val label = String.format(java.util.Locale.US, "%d FPS | 1s: %d | %.1fms", fps, avgFps1s, frameMs)

        debugTextPaint.textSize = 10.5f * baseScale
        debugTextPaint.color = when {
            fps >= 55 -> Color.parseColor("#34D399") // Green
            fps >= 35 -> GameConfig.COLOR_GOLD       // Gold
            else -> Color.parseColor("#FB7185")      // Red
        }

        val padX = 7f * baseScale
        val padY = 4.5f * baseScale
        val textW = debugTextPaint.measureText(label)
        val fm = debugTextPaint.fontMetrics
        val textH = fm.descent - fm.ascent

        val left = 10f * baseScale
        val bottom = height - 14f * baseScale
        val top = bottom - textH - padY * 2f
        val right = left + textW + padX * 2f

        arcRect.set(left, top, right, bottom)
        canvas.drawRoundRect(arcRect, 6f * baseScale, 6f * baseScale, debugBgPaint)
        canvas.drawText(label, left + padX, top + padY - fm.ascent, debugTextPaint)
    }

    private fun renderGameElements(canvas: Canvas, engine: GameEngine, now: Long) {
        // 2.4 Subtle Ambient Radial Gradient Glow behind owned (non-neutral) bases
        if (GameConfig.BASE_GLOW_ENABLED && GameConfig.BASE_GLOW_ALPHA > 0) {
            val glowAlpha = GameConfig.BASE_GLOW_ALPHA.coerceIn(0, 255)
            val glowMult = GameConfig.BASE_GLOW_RADIUS_MULT
            for (base in engine.bases) {
                if (base.ownerId == 0) continue
                val slot = base.ownerId.coerceIn(1, baseGlowShaders.lastIndex)
                var shader = baseGlowShaders[slot]
                if (shader == null || baseGlowShaderAlphas[slot] != glowAlpha) {
                    val col = GameConfig.getFaction(base.ownerId).primaryColor
                    val r = Color.red(col)
                    val g = Color.green(col)
                    val b = Color.blue(col)
                    shader = RadialGradient(
                        0f, 0f, 1f,
                        intArrayOf(
                            Color.argb(glowAlpha, r, g, b),
                            Color.argb((glowAlpha * 0.62f).toInt(), r, g, b),
                            Color.argb((glowAlpha * 0.28f).toInt(), r, g, b),
                            Color.argb((glowAlpha * 0.08f).toInt(), r, g, b),
                            Color.argb(0, r, g, b)
                        ),
                        floatArrayOf(0f, 0.35f, 0.60f, 0.82f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    baseGlowShaders[slot] = shader
                    baseGlowShaderAlphas[slot] = glowAlpha
                }
                val bx = toScreenX(base.position.x + base.hitShakeOffsetX)
                val by = toScreenY(base.position.y + base.hitShakeOffsetY)
                val glowR = toScreenRadius(base.radius * base.getCaptureScale() * glowMult)
                if (glowR > 0.5f) {
                    baseGlowPaint.shader = shader
                    canvas.save()
                    canvas.translate(bx, by)
                    canvas.scale(glowR, glowR)
                    canvas.drawCircle(0f, 0f, 1f, baseGlowPaint)
                    canvas.restore()
                }
            }
        }

        // 2.5 Base Territory Regions (visual n-gon colored by base owner faction)
        regionStrokePaint.strokeWidth = GameConfig.REGION_STROKE_WIDTH * s
        for (base in engine.bases) {
            val reg = base.region
            if (reg.size >= 3) {
                val faction = GameConfig.getFaction(base.ownerId)
                path.reset()
                path.moveTo(toScreenX(reg[0].x), toScreenY(reg[0].y))
                for (i in 1 until reg.size) {
                    path.lineTo(toScreenX(reg[i].x), toScreenY(reg[i].y))
                }
                path.close()

                regionFillPaint.color = faction.primaryColor
                regionFillPaint.alpha = if (base.ownerId == 0) {
                    GameConfig.REGION_NEUTRAL_FILL_ALPHA
                } else {
                    GameConfig.REGION_OWNED_FILL_ALPHA
                }
                canvas.drawPath(path, regionFillPaint)

                regionStrokePaint.color = faction.primaryColor
                regionStrokePaint.alpha = if (base.ownerId == 0) {
                    GameConfig.REGION_NEUTRAL_STROKE_ALPHA
                } else {
                    GameConfig.REGION_OWNED_STROKE_ALPHA
                }
                canvas.drawPath(path, regionStrokePaint)
            }
        }

        // 2.6 Impassable Blocked Regions (thin diagonal hatch lines, no border by default)
        blockedHatchPaint.color = GameConfig.COLOR_BLOCKED_REGION
        blockedHatchPaint.alpha = GameConfig.BLOCKED_REGION_HATCH_ALPHA
        blockedHatchPaint.strokeWidth = GameConfig.BLOCKED_REGION_HATCH_STROKE_WIDTH * s
        val hatchStep = (GameConfig.BLOCKED_REGION_HATCH_SPACING * 1.41421356f).coerceAtLeast(2f)
        val hatchOffset = if (GameConfig.BLOCKED_REGION_HATCH_ANIM_ENABLED) {
            engine.blockedHatchPhase * hatchStep
        } else {
            0f
        }

        for (blocked in engine.blockedRegions) {
            val pts = blocked.points
            if (pts.size >= 3) {
                var minX = pts[0].x
                var maxX = pts[0].x
                var minY = pts[0].y
                var maxY = pts[0].y

                path.reset()
                path.moveTo(toScreenX(pts[0].x), toScreenY(pts[0].y))
                for (i in 1 until pts.size) {
                    val p = pts[i]
                    if (p.x < minX) minX = p.x
                    if (p.x > maxX) maxX = p.x
                    if (p.y < minY) minY = p.y
                    if (p.y > maxY) maxY = p.y
                    path.lineTo(toScreenX(p.x), toScreenY(p.y))
                }
                path.close()

                if (GameConfig.BLOCKED_REGION_FILL_ALPHA > 0) {
                    regionFillPaint.color = GameConfig.COLOR_BLOCKED_REGION
                    regionFillPaint.alpha = GameConfig.BLOCKED_REGION_FILL_ALPHA
                    canvas.drawPath(path, regionFillPaint)
                }

                // Draw world-aligned 45° diagonal hatch lines clipped inside the polygon
                canvas.save()
                canvas.clipPath(path)
                val cMin = minX + minY
                val cMax = maxX + maxY
                var c = floor((cMin - hatchOffset) / hatchStep) * hatchStep + hatchOffset
                val yTopScreen = toScreenY(minY)
                val yBotScreen = toScreenY(maxY)
                while (c <= cMax) {
                    canvas.drawLine(
                        toScreenX(c - minY),
                        yTopScreen,
                        toScreenX(c - maxY),
                        yBotScreen,
                        blockedHatchPaint
                    )
                    c += hatchStep
                }
                canvas.restore()

                if (GameConfig.BLOCKED_REGION_SHOW_BORDER) {
                    regionStrokePaint.strokeWidth = GameConfig.BLOCKED_REGION_STROKE_WIDTH * s
                    regionStrokePaint.color = GameConfig.COLOR_BLOCKED_REGION
                    regionStrokePaint.alpha = GameConfig.BLOCKED_REGION_STROKE_ALPHA
                    canvas.drawPath(path, regionStrokePaint)
                }
            }
        }

        // 2.7 Persistent Unit Clash Residuals (small colored squares settled on the battlefield floor, no save/restore)
        if (GameConfig.RESIDUALS_ENABLED && engine.residuals.pieces.isNotEmpty()) {
            val baseAlpha = GameConfig.RESIDUAL_ALPHA.coerceIn(0, 255)
            val degToRad = (Math.PI / 180.0).toFloat()
            for (piece in engine.residuals.pieces) {
                val alpha = (baseAlpha * piece.alphaFraction).toInt().coerceIn(0, 255)
                if (alpha <= 0) continue
                val rx = toScreenX(piece.position.x)
                val ry = toScreenY(piece.position.y)
                val hs = toScreenRadius(piece.size * 0.5f)
                val rad = piece.angleDeg * degToRad
                val c = cos(rad) * hs
                val sn = sin(rad) * hs
                // Rotated square corners: (±hs, ±hs) rotated by rad
                val dx1 = c - sn
                val dy1 = sn + c
                val dx2 = c + sn
                val dy2 = sn - c

                path.reset()
                path.moveTo(rx - dx1, ry - dy1)
                path.lineTo(rx + dx2, ry + dy2)
                path.lineTo(rx + dx1, ry + dy1)
                path.lineTo(rx - dx2, ry - dy2)
                path.close()

                residualPaint.color = piece.color
                residualPaint.alpha = alpha
                canvas.drawPath(path, residualPaint)
            }
        }

        // 2.8 Feedback Rings (UNDER_BASES layer)
        renderFeedbackRings(canvas, engine, FeedbackRingLayer.UNDER_BASES)

        // 5. Obstacles (dark circular background + clipped animated concentric rings with smooth edge/center alpha fade:
        //    red expanding outward = repulsor, green shrinking inward = attractor)
        if (engine.obstacles.isNotEmpty()) {
            rockFillPaint.color = GameConfig.COLOR_OBSTACLE_FILL
            val ringStrokePx = GameConfig.OBSTACLE_RING_STROKE_WIDTH * s
            rockInnerStrokePaint.strokeWidth = ringStrokePx
            val ringSpacingPx = (GameConfig.OBSTACLE_RING_SPACING * s).coerceAtLeast(3f)
            val maxAlpha = GameConfig.OBSTACLE_RING_ALPHA.coerceIn(0, 255)
            val edgeFadeBand = ringSpacingPx
            val centerFadeBand = ringSpacingPx * 0.6f

            for (obs in engine.obstacles) {
                val ox = toScreenX(obs.position.x)
                val oy = toScreenY(obs.position.y)
                val r = toScreenRadius(obs.radius)
                val clipR = (r * GameConfig.OBSTACLE_INNER_CLIP_RATIO).coerceAtLeast(1f)
                val maxDrawR = clipR + ringStrokePx * 0.5f

                // 1. Deep dark circular background
                canvas.drawCircle(ox, oy, r, rockFillPaint)

                // 2. Clipped concentric rings with smooth alpha fade near center & outer edge
                rockInnerStrokePaint.color = if (obs.isAttractor) {
                    GameConfig.COLOR_OBSTACLE_ATTRACTOR
                } else {
                    GameConfig.COLOR_OBSTACLE_HATCH
                }

                path.reset()
                path.addCircle(ox, oy, clipR, Path.Direction.CW)
                canvas.save()
                canvas.clipPath(path)

                val phase = if (obs.isAttractor) (1f - obs.ringPhase) else obs.ringPhase
                var ringR = phase * ringSpacingPx
                while (ringR <= maxDrawR) {
                    if (ringR > 0.5f) {
                        val edgeFactor = ((maxDrawR - ringR) / edgeFadeBand).coerceIn(0f, 1f)
                        val centerFactor = (ringR / centerFadeBand).coerceIn(0f, 1f)
                        val alpha = (maxAlpha * edgeFactor * centerFactor).toInt().coerceIn(0, 255)
                        if (alpha > 0) {
                            rockInnerStrokePaint.alpha = alpha
                            canvas.drawCircle(ox, oy, ringR, rockInnerStrokePaint)
                        }
                    }
                    ringR += ringSpacingPx
                }

                canvas.restore()
            }
        }

        // 5.5 Destructible Square Blocks (batched into 1 single GPU drawPath call; zero save/restore overhead)
        if (engine.destructibleBlocks.isNotEmpty()) {
            destructibleFillPaint.color = GameConfig.COLOR_DESTRUCTIBLE_BLOCK_FILL
            destructibleFillPaint.alpha = GameConfig.DESTRUCTIBLE_BLOCK_FILL_ALPHA
            val baseCornerR = GameConfig.DESTRUCTIBLE_BLOCK_CORNER_RADIUS * s
            val degToRad = (Math.PI / 180.0).toFloat()

            path.reset()
            var hasAnyBlock = false
            val blocks = engine.destructibleBlocks
            for (i in 0 until blocks.size) {
                val block = blocks[i]
                if (block.isDestroyed) continue
                val hs = toScreenRadius(block.renderHalfSize)
                if (hs <= 0.1f) continue
                hasAnyBlock = true
                val bx = toScreenX(block.position.x)
                val by = toScreenY(block.position.y)

                if (block.angleDeg != 0f) {
                    val rad = block.angleDeg * degToRad
                    val c = cos(rad) * hs
                    val sn = sin(rad) * hs
                    val dx1 = c - sn
                    val dy1 = sn + c
                    val dx2 = c + sn
                    val dy2 = sn - c
                    path.moveTo(bx - dx1, by - dy1)
                    path.lineTo(bx + dx2, by + dy2)
                    path.lineTo(bx + dx1, by + dy1)
                    path.lineTo(bx - dx2, by - dy2)
                    path.close()
                } else if (baseCornerR > 0f) {
                    val cr = baseCornerR * block.renderScale
                    arcRect.set(bx - hs, by - hs, bx + hs, by + hs)
                    path.addRoundRect(arcRect, cr, cr, Path.Direction.CW)
                } else {
                    path.addRect(bx - hs, by - hs, bx + hs, by + hs, Path.Direction.CW)
                }
            }
            if (hasAnyBlock) {
                canvas.drawPath(path, destructibleFillPaint)
            }
        }

        // 6.5 Particles (rotating squares rendered UNDER units so trails stay cleanly behind units)
        if (engine.particleSystem.particles.isNotEmpty()) {
            val degToRad = (Math.PI / 180.0).toFloat()
            for (particle in engine.particleSystem.particles) {
                val alpha = (particle.alphaFraction * 255).toInt().coerceIn(0, 255)
                if (alpha <= 0) continue
                val px = toScreenX(particle.position.x)
                val py = toScreenY(particle.position.y)
                val hs = toScreenRadius(particle.size * 0.5f) * particle.alphaFraction
                if (hs <= 0.1f) continue

                val rad = particle.angleDeg * degToRad
                val c = cos(rad) * hs
                val sn = sin(rad) * hs
                val dx1 = c - sn
                val dy1 = sn + c
                val dx2 = c + sn
                val dy2 = sn - c

                path.reset()
                path.moveTo(px - dx1, py - dy1)
                path.lineTo(px + dx2, py + dy2)
                path.lineTo(px + dx1, py + dy1)
                path.lineTo(px - dx2, py - dy2)
                path.close()

                particlePaint.color = particle.color
                particlePaint.alpha = alpha
                canvas.drawPath(path, particlePaint)
            }
        }

        val capRingStrokeW = GameConfig.BASE_CAP_RING_BG_STROKE_WIDTH * s

        // 7. Selected Base Highlight (pulsing semi-transparent filled circle rendered first, under capacity arcs, units & bases)
        if (engine.dragState.startBases.isNotEmpty()) {
            val pulseWave = sin(now / GameConfig.BASE_SELECTED_HIGHLIGHT_PULSE_SPEED_MS).toFloat()
            val selectAlpha = (GameConfig.BASE_SELECTED_HIGHLIGHT_ALPHA +
                pulseWave * GameConfig.BASE_SELECTED_HIGHLIGHT_PULSE_ALPHA_AMP).toInt().coerceIn(0, 255)
            val radiusMult = (GameConfig.BASE_SELECTED_HIGHLIGHT_RADIUS_MULT +
                pulseWave * GameConfig.BASE_SELECTED_HIGHLIGHT_PULSE_RADIUS_AMP).coerceAtLeast(0f)
            if (selectAlpha > 0 && radiusMult > 0f) {
                for (base in engine.dragState.startBases) {
                    val bx = toScreenX(base.position.x + base.hitShakeOffsetX)
                    val by = toScreenY(base.position.y + base.hitShakeOffsetY)
                    val br = toScreenRadius(base.radius * base.getCaptureScale())
                    baseSelectedFillPaint.color = GameConfig.getFaction(base.ownerId).primaryColor
                    baseSelectedFillPaint.alpha = selectAlpha
                    canvas.drawCircle(bx, by, br * radiusMult, baseSelectedFillPaint)
                }
            }
        }

        // 7.5 Base Capacity Ring & Unit-Count Arc (rendered above selected highlight, under units & base body)
        baseRingBgPaint.strokeWidth = capRingStrokeW
        baseRingBgPaint.color = GameConfig.COLOR_BASE_CAP_RING_BG
        baseRingBgPaint.alpha = GameConfig.BASE_CAP_RING_BG_ALPHA.coerceIn(0, 255)
        baseRingPaint.strokeWidth = GameConfig.BASE_CAP_RING_STROKE_WIDTH * s

        for (base in engine.bases) {
            val bx = toScreenX(base.position.x + base.hitShakeOffsetX)
            val by = toScreenY(base.position.y + base.hitShakeOffsetY)
            val br = toScreenRadius(base.radius * base.getCaptureScale())
            val faction = GameConfig.getFaction(base.ownerId)

            val ringRadius = (br + capRingStrokeW * 1.5f).coerceAtLeast(1f)
            if (baseRingBgPaint.alpha > 0) {
                canvas.drawCircle(bx, by, ringRadius, baseRingBgPaint)
            }

            val capFraction = (base.unitCount.toFloat() / base.maxUnits.toFloat()).coerceIn(0f, 1f)
            val sweepAngle = capFraction * 360f
            if (sweepAngle > 0f) {
                baseRingPaint.color = faction.primaryColor
                arcRect.set(bx - ringRadius, by - ringRadius, bx + ringRadius, by + ringRadius)
                canvas.drawArc(arcRect, -90f, sweepAngle, false, baseRingPaint)
            }
        }

        // 8. Units (rendered above selected highlight & capacity arcs, under base body)
        val unitBaseR = toScreenRadius(GameConfig.UNIT_RADIUS * GameConfig.UNIT_SHAPE_SIZE_MULTIPLIER)
        val unitList = engine.units
        if (unitList.isNotEmpty()) {
            val drawBorder = GameConfig.UNIT_BORDER_WIDTH > 0f
            if (drawBorder) {
                // Draw per-unit (outer border then fill) so overlapping units cast their outer
                // shadow/border onto units underneath while keeping their own interior clean.
                unitBorderPaint.color = GameConfig.COLOR_UNIT_BORDER
                unitBorderPaint.strokeWidth = GameConfig.UNIT_BORDER_WIDTH * 2f * s
                for (i in 0 until unitList.size) {
                    val unit = unitList[i]
                    if (unit.isDead) continue
                    val ux = toScreenX(unit.position.x)
                    val uy = toScreenY(unit.position.y)
                    val shape = GameConfig.getUnitShape(unit.ownerId)
                    val angle = atan2(unit.velocity.y, unit.velocity.x)
                    path.reset()
                    appendUnitShapeToPath(path, ux, uy, unitBaseR, angle, shape)
                    canvas.drawPath(path, unitBorderPaint)
                    unitPaint.color = GameConfig.getFaction(unit.ownerId).primaryColor
                    canvas.drawPath(path, unitPaint)
                }
            } else {
                // Batched per faction into 1 GPU drawPath call per faction when border is disabled
                for (k in factionUnitUsed.indices) {
                    if (factionUnitUsed[k]) {
                        factionUnitPaths[k].reset()
                        factionUnitUsed[k] = false
                    }
                }
                for (i in 0 until unitList.size) {
                    val unit = unitList[i]
                    if (unit.isDead) continue
                    val ux = toScreenX(unit.position.x)
                    val uy = toScreenY(unit.position.y)
                    val shape = GameConfig.getUnitShape(unit.ownerId)
                    val angle = atan2(unit.velocity.y, unit.velocity.x)
                    val slot = unit.ownerId.coerceIn(0, factionUnitPaths.lastIndex)
                    factionUnitUsed[slot] = true
                    appendUnitShapeToPath(factionUnitPaths[slot], ux, uy, unitBaseR, angle, shape)
                }
                for (slot in factionUnitUsed.indices) {
                    if (factionUnitUsed[slot]) {
                        unitPaint.color = GameConfig.getFaction(slot).primaryColor
                        canvas.drawPath(factionUnitPaths[slot], unitPaint)
                    }
                }
            }
        }

        // 8.5 Feedback Rings (OVERLAY layer)
        renderFeedbackRings(canvas, engine, FeedbackRingLayer.OVERLAY)

        // 9. Solid Thick Drag Tethers (rendered above everything except base bodies)
        if (engine.screenState == ScreenState.PLAYING && engine.dragState.active && engine.dragState.startBases.isNotEmpty()) {
            val hoverBase = engine.dragState.hoverBase
            val targetLogical = hoverBase?.position ?: Vector2(engine.dragState.pointerX, engine.dragState.pointerY)
            val targetScreenX = if (hoverBase != null) {
                toScreenX(hoverBase.position.x + hoverBase.hitShakeOffsetX)
            } else {
                toScreenX(targetLogical.x)
            }
            val targetScreenY = if (hoverBase != null) {
                toScreenY(hoverBase.position.y + hoverBase.hitShakeOffsetY)
            } else {
                toScreenY(targetLogical.y)
            }

            // Outer radius of target base's capacity bg ring (so tether lines terminate cleanly on its outer edge)
            val targetOuterR = if (hoverBase != null) {
                val hoverBr = toScreenRadius(hoverBase.radius * hoverBase.getCaptureScale())
                val hoverRingRadius = (hoverBr + capRingStrokeW * 1.5f).coerceAtLeast(1f)
                hoverRingRadius + capRingStrokeW * 0.5f
            } else {
                0f
            }

            tetherPaint.strokeWidth = GameConfig.TETHER_STROKE_WIDTH * s
            tetherPaint.pathEffect = null
            val arrowSize = 10f * s
            val arrowBackOffset = -cos(2.5f) * arrowSize // Exact distance from arrowhead center to its flat back edge

            val tetherAlpha = GameConfig.TETHER_ALPHA.coerceIn(0, 255)
            for (startBase in engine.dragState.startBases) {
                if (hoverBase != null && startBase === hoverBase) continue

                val isBlocked = if (hoverBase != null) {
                    engine.isBaseConnectionBlocked(startBase, hoverBase)
                } else {
                    engine.isPathBlocked(startBase.position, targetLogical)
                }
                val tetherColor = if (isBlocked) GameConfig.COLOR_TETHER_BLOCKED else GameConfig.COLOR_TETHER_VALID
                tetherPaint.color = tetherColor
                tetherPaint.alpha = tetherAlpha
                tetherArrowPaint.color = tetherColor
                tetherArrowPaint.alpha = tetherAlpha

                val startX = toScreenX(startBase.position.x + startBase.hitShakeOffsetX)
                val startY = toScreenY(startBase.position.y + startBase.hitShakeOffsetY)
                val dx = targetScreenX - startX
                val dy = targetScreenY - startY
                val dist = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()

                if (hoverBase != null) {
                    if (dist > targetOuterR) {
                        val angle = atan2(dy, dx)
                        val cosA = cos(angle)
                        val sinA = sin(angle)
                        if (dist > targetOuterR + arrowSize) {
                            val arrowDist = dist - targetOuterR - arrowSize
                            val lineEndDist = (arrowDist - arrowBackOffset).coerceAtLeast(0f)
                            if (lineEndDist > 0f) {
                                canvas.drawLine(
                                    startX,
                                    startY,
                                    startX + cosA * lineEndDist,
                                    startY + sinA * lineEndDist,
                                    tetherPaint
                                )
                            }
                            drawArrowhead(canvas, startX + cosA * arrowDist, startY + sinA * arrowDist, angle)
                        } else {
                            val lineEndDist = (dist - targetOuterR).coerceAtLeast(0f)
                            if (lineEndDist > 0f) {
                                canvas.drawLine(
                                    startX,
                                    startY,
                                    startX + cosA * lineEndDist,
                                    startY + sinA * lineEndDist,
                                    tetherPaint
                                )
                            }
                        }
                    }
                } else {
                    if (dist > 25f * s) {
                        val angle = atan2(dy, dx)
                        val cosA = cos(angle)
                        val sinA = sin(angle)
                        val lineEndDist = (dist - arrowBackOffset).coerceAtLeast(0f)
                        if (lineEndDist > 0f) {
                            canvas.drawLine(
                                startX,
                                startY,
                                startX + cosA * lineEndDist,
                                startY + sinA * lineEndDist,
                                tetherPaint
                            )
                        }
                        drawArrowhead(canvas, targetScreenX, targetScreenY, angle)
                    } else {
                        canvas.drawLine(startX, startY, targetScreenX, targetScreenY, tetherPaint)
                    }
                }
            }
        }

        // 10. Base Bodies & Labels (rendered on top of highlight, capacity arcs, units & drag tethers)
        for (base in engine.bases) {
            val bx = toScreenX(base.position.x + base.hitShakeOffsetX)
            val by = toScreenY(base.position.y + base.hitShakeOffsetY)
            val br = toScreenRadius(base.radius * base.getCaptureScale())
            val faction = GameConfig.getFaction(base.ownerId)

            baseFillPaint.color = faction.primaryColor
            canvas.drawCircle(bx, by, br, baseFillPaint)

            if (engine.dragState.hoverBase == base) {
                val pulse = (sin(now / 80.0) * 3f).toFloat() * s
                baseSelectRingPaint.strokeWidth = 3f * s
                baseSelectRingPaint.color = Color.parseColor("#FFD700")
                canvas.drawCircle(bx, by, br + 8f * s + pulse, baseSelectRingPaint)
                baseSelectRingPaint.color = Color.WHITE
            }

            textPaint.textSize = 11f * s
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = Color.WHITE
            textPaint.setShadowLayer(2f * s, 0f, 1f * s, Color.argb(180, 0, 0, 0))
            val textY = by - (textPaint.descent() + textPaint.ascent()) / 2
            canvas.drawText("${base.unitCount}", bx, textY, textPaint)
            textPaint.clearShadowLayer()
        }

        // 10.5 Capture Perimeter Arc Text (letters sliding from right -> 12 o'clock -> wrapping CCW to 9 o'clock)
        renderCaptureArcTexts(canvas, engine)

        // 11. Floating In-Game Notifications (rendered above everything including bases)
        renderNotifications(canvas, engine)
    }

    private fun renderCaptureArcTexts(canvas: Canvas, engine: GameEngine) {
        if (!GameConfig.CAPTURE_ARC_TEXT_ENABLED || engine.captureArcTexts.items.isEmpty()) return
        val exitSpanRad = (GameConfig.CAPTURE_ARC_TEXT_SPAN_DEG * Math.PI / 180.0).toFloat()
        val driftMaxRad = (GameConfig.CAPTURE_ARC_TEXT_HOLD_DRIFT_DEG * Math.PI / 180.0).toFloat()
        val entryDist = GameConfig.CAPTURE_ARC_TEXT_ENTRY_DIST
        val exitDist = GameConfig.CAPTURE_ARC_TEXT_EXIT_DIST
        val letterSpacing = GameConfig.CAPTURE_ARC_TEXT_LETTER_SPACING
        val overshootC1 = GameConfig.CAPTURE_ARC_TEXT_OVERSHOOT.coerceAtLeast(0f)
        val overshootC3 = overshootC1 + 1f
        val radToDeg = (180.0 / Math.PI).toFloat()
        val bgMaxAlpha = GameConfig.CAPTURE_ARC_TEXT_BG_ALPHA.coerceIn(0, 255)

        val textSizePx = (GameConfig.CAPTURE_ARC_TEXT_SIZE * s).coerceAtLeast(1f)
        val refMeasureSize = 100f
        val logicalPerRefPx = GameConfig.CAPTURE_ARC_TEXT_SIZE / refMeasureSize

        for (item in engine.captureArcTexts.items) {
            val n = min(item.letterCount, captureLetterWidths.size)
            if (n <= 0) continue

            val base = item.base
            val bx = base.position.x
            val by = base.position.y
            val radius = (base.radius + GameConfig.CAPTURE_ARC_TEXT_RADIUS_OFFSET).coerceAtLeast(1f)
            val exitArcLen = exitSpanRad * radius

            // 1. Measure zoom-invariant logical glyph widths at fixed reference size (prevents pixel-hinting jitter during camera zoom)
            captureArcTextPaint.textSize = refMeasureSize
            var totalWordLen = 0f
            for (i in 0 until n) {
                val w = captureArcTextPaint.measureText(item.text, i, i + 1) * logicalPerRefPx
                captureLetterWidths[i] = w
                totalWordLen += w
                if (i < n - 1) totalWordLen += letterSpacing
            }

            // Switch to actual zoomed screen size with subpixel linear rendering
            captureArcTextPaint.textSize = textSizePx
            captureArcTextPaint.setShadowLayer(2.2f * s, 0f, 1.0f * s, Color.argb(210, 0, 0, 0))
            val fm = captureArcTextPaint.fontMetrics
            val baselineOffset = -(fm.descent + fm.ascent) * 0.5f

            // Center word along the 9..12 o'clock arc (shifted slightly so drift finishes cleanly inside the arc)
            val driftArcTotal = driftMaxRad * radius
            val wordCenterS = (exitArcLen * 0.5f - driftArcTotal * 0.35f).coerceAtLeast(totalWordLen * 0.5f)
            val driftOffsetS = item.getHoldDriftFraction() * driftArcTotal
            val glintPos = item.getGlintProgress()

            val rCol = Color.red(item.color)
            val gCol = Color.green(item.color)
            val bCol = Color.blue(item.color)

            // 2. Track active arc range on the circle for the subtle dark backing strip (readability over units)
            var minOnCircleTheta = Float.MAX_VALUE
            var maxOnCircleTheta = -Float.MAX_VALUE
            var maxVisibleAlpha = 0f

            // Pre-pass or compute letter positions? Compute backing arc bounds from letters currently on circle
            var accumBefore = 0f
            for (i in 0 until n) {
                val w = captureLetterWidths[i]
                val sRest = wordCenterS + totalWordLen * 0.5f - (accumBefore + w * 0.5f)
                accumBefore += w + letterSpacing

                val letterEnterElapsed = item.elapsedMs - i * item.enterStaggerMs
                if (letterEnterElapsed <= 0f) continue
                val letterExitStart = item.exitBaseStartMs + i * item.exitStaggerMs
                val sPos: Float
                val alphaFrac: Float
                if (item.elapsedMs < letterExitStart) {
                    val t = (letterEnterElapsed / item.enterTravelMs).coerceIn(0f, 1f)
                    val u = t - 1f
                    val ease = 1f + overshootC3 * u * u * u + overshootC1 * u * u
                    sPos = -entryDist + (sRest + entryDist) * ease + driftOffsetS
                    alphaFrac = (t / 0.22f).coerceIn(0f, 1f)
                } else {
                    val p = ((item.elapsedMs - letterExitStart) / item.exitDurationMs).coerceIn(0f, 1f)
                    val easeExit = p * p * p
                    val sExitStart = sRest + driftArcTotal
                    val sExitEnd = exitArcLen + exitDist
                    sPos = sExitStart + (sExitEnd - sExitStart) * easeExit
                    alphaFrac = if (p <= 0.30f) 1f else (1f - ((p - 0.30f) / 0.70f)).coerceIn(0f, 1f)
                }

                if (alphaFrac > 0.01f && sPos > 0f && sPos < exitArcLen) {
                    val theta = sPos / radius
                    if (theta < minOnCircleTheta) minOnCircleTheta = theta
                    if (theta > maxOnCircleTheta) maxOnCircleTheta = theta
                    if (alphaFrac > maxVisibleAlpha) maxVisibleAlpha = alphaFrac
                }
            }

            if (bgMaxAlpha > 0 && maxVisibleAlpha > 0.01f && maxOnCircleTheta > minOnCircleTheta) {
                val padRad = (GameConfig.CAPTURE_ARC_TEXT_SIZE * 0.55f) / radius
                val startTheta = (minOnCircleTheta - padRad).coerceAtLeast(0f)
                val endTheta = (maxOnCircleTheta + padRad).coerceAtMost(exitSpanRad)
                val sweepDeg = (endTheta - startTheta) * radToDeg
                if (sweepDeg > 1f) {
                    val rPx = toScreenRadius(radius)
                    val sx = toScreenX(bx)
                    val sy = toScreenY(by)
                    arcRect.set(sx - rPx, sy - rPx, sx + rPx, sy + rPx)
                    captureArcBgPaint.color = GameConfig.COLOR_CAPTURE_ARC_TEXT_BG
                    captureArcBgPaint.alpha = (bgMaxAlpha * maxVisibleAlpha).toInt().coerceIn(0, 255)
                    captureArcBgPaint.strokeWidth = (GameConfig.CAPTURE_ARC_TEXT_SIZE * 1.28f * s).coerceAtLeast(2f)
                    val startAngleDeg = -90f - endTheta * radToDeg
                    canvas.drawArc(arcRect, startAngleDeg, sweepDeg, false, captureArcBgPaint)
                }
            }

            // 3. Draw every letter along the 3-segment C1-continuous ribbon:
            //    right tangent (s <= 0) -> CCW perimeter arc (0 < s <= exitArcLen) -> left down tangent (s > exitArcLen)
            accumBefore = 0f
            for (i in 0 until n) {
                val w = captureLetterWidths[i]
                val sRest = wordCenterS + totalWordLen * 0.5f - (accumBefore + w * 0.5f)
                accumBefore += w + letterSpacing

                val letterEnterElapsed = item.elapsedMs - i * item.enterStaggerMs
                if (letterEnterElapsed <= 0f) continue

                val letterExitStart = item.exitBaseStartMs + i * item.exitStaggerMs
                val sPos: Float
                val alphaFrac: Float
                if (item.elapsedMs < letterExitStart) {
                    val t = (letterEnterElapsed / item.enterTravelMs).coerceIn(0f, 1f)
                    val u = t - 1f
                    val ease = 1f + overshootC3 * u * u * u + overshootC1 * u * u
                    sPos = -entryDist + (sRest + entryDist) * ease + driftOffsetS
                    alphaFrac = (t / 0.22f).coerceIn(0f, 1f)
                } else {
                    val p = ((item.elapsedMs - letterExitStart) / item.exitDurationMs).coerceIn(0f, 1f)
                    val easeExit = p * p * p
                    val sExitStart = sRest + driftArcTotal
                    val sExitEnd = exitArcLen + exitDist
                    sPos = sExitStart + (sExitEnd - sExitStart) * easeExit
                    alphaFrac = if (p <= 0.30f) 1f else (1f - ((p - 0.30f) / 0.70f)).coerceIn(0f, 1f)
                }

                val alpha = (255f * alphaFrac).toInt().coerceIn(0, 255)
                if (alpha <= 0) continue

                val lx: Float
                val ly: Float
                val rotDeg: Float
                when {
                    sPos <= 0f -> {
                        // Incoming horizontal tangent from right to 12 o'clock
                        lx = bx - sPos
                        ly = by - radius
                        rotDeg = 0f
                    }
                    sPos <= exitArcLen -> {
                        // Wrapping counter-clockwise from 12 o'clock (-90°) to 9 o'clock (-180°)
                        val theta = sPos / radius
                        lx = bx - sin(theta) * radius
                        ly = by - cos(theta) * radius
                        rotDeg = -(theta * radToDeg)
                    }
                    else -> {
                        // Outgoing vertical tangent sliding straight down from 9 o'clock
                        val d = sPos - exitArcLen
                        lx = bx - radius
                        ly = by + d
                        rotDeg = -90f
                    }
                }

                // White glint sweep highlight across letters right after completion
                var glintBlend = 0f
                if (glintPos >= 0f) {
                    val normIdx = if (n > 1) i.toFloat() / (n - 1f) else 0.5f
                    val dist = abs(normIdx - glintPos)
                    val band = 0.28f
                    if (dist < band) {
                        val g = 1f - dist / band
                        glintBlend = g * g
                    }
                }
                val cr = (rCol + (255 - rCol) * glintBlend).toInt().coerceIn(0, 255)
                val cg = (gCol + (255 - gCol) * glintBlend).toInt().coerceIn(0, 255)
                val cb = (bCol + (255 - bCol) * glintBlend).toInt().coerceIn(0, 255)

                captureArcTextPaint.color = Color.argb(alpha, cr, cg, cb)
                canvas.save()
                canvas.translate(toScreenX(lx), toScreenY(ly))
                if (rotDeg != 0f) {
                    canvas.rotate(rotDeg)
                }
                canvas.drawText(item.text, i, i + 1, 0f, baselineOffset, captureArcTextPaint)
                canvas.restore()
            }
        }
        captureArcTextPaint.clearShadowLayer()
    }

    private fun renderNotifications(canvas: Canvas, engine: GameEngine) {
        if (!GameConfig.NOTIFICATIONS_ENABLED || engine.notifications.notifications.isEmpty()) return
        for (notif in engine.notifications.notifications) {
            if (!notif.isVisible) continue
            val alphaFrac = notif.currentAlphaFraction
            if (alphaFrac <= 0f) continue

            val scaleMul = notif.currentScale
            val nx = toScreenX(notif.position.x)
            val ny = toScreenY(notif.position.y)

            notifTextPaint.textSize = (notif.textSize * s * scaleMul).coerceAtLeast(1f)
            notifTextPaint.isFakeBoldText = notif.bold
            val textW = notifTextPaint.measureText(notif.text)
            val fm = notifTextPaint.fontMetrics
            val textH = fm.descent - fm.ascent

            val padX = notif.paddingX * s * scaleMul
            val padY = notif.paddingY * s * scaleMul
            val halfW = textW * 0.5f + padX
            val halfH = textH * 0.5f + padY
            arcRect.set(nx - halfW, ny - halfH, nx + halfW, ny + halfH)

            val bgAlpha = (255f * notif.backgroundAlpha.coerceIn(0f, 1f) * alphaFrac).toInt().coerceIn(0, 255)
            val textAlpha = (255f * alphaFrac).toInt().coerceIn(0, 255)
            val cr = if (notif.roundedCorners) notif.cornerRadius * s * scaleMul else 0f

            if (bgAlpha > 0) {
                notifBgPaint.color = notif.backgroundColor
                notifBgPaint.alpha = bgAlpha
                if (cr > 0f) {
                    canvas.drawRoundRect(arcRect, cr, cr, notifBgPaint)
                } else {
                    canvas.drawRect(arcRect, notifBgPaint)
                }
            }

            val bColor = notif.borderColor
            if (bColor != null && notif.borderWidth > 0f && textAlpha > 0) {
                notifBorderPaint.color = bColor
                notifBorderPaint.alpha = textAlpha
                notifBorderPaint.strokeWidth = notif.borderWidth * s * scaleMul
                if (cr > 0f) {
                    canvas.drawRoundRect(arcRect, cr, cr, notifBorderPaint)
                } else {
                    canvas.drawRect(arcRect, notifBorderPaint)
                }
            }

            if (textAlpha > 0) {
                notifTextPaint.color = notif.textColor
                notifTextPaint.alpha = textAlpha
                val textY = ny - (fm.descent + fm.ascent) * 0.5f
                canvas.drawText(notif.text, nx, textY, notifTextPaint)
            }
        }
    }

    private fun renderFeedbackRings(
        canvas: Canvas,
        engine: GameEngine,
        layer: FeedbackRingLayer
    ) {
        if (!GameConfig.FEEDBACK_RINGS_ENABLED || engine.feedbackRings.rings.isEmpty()) return
        for (ring in engine.feedbackRings.rings) {
            if (ring.layer != layer || !ring.isVisible) continue
            val alpha = ring.currentAlpha
            if (alpha <= 0) continue
            val radius = toScreenRadius(ring.currentRadius)
            if (radius <= 0f) continue

            val rx = toScreenX(ring.position.x)
            val ry = toScreenY(ring.position.y)
            feedbackRingPaint.color = ring.currentColor
            feedbackRingPaint.alpha = alpha
            if (ring.style == FeedbackRingStyle.FILL) {
                feedbackRingPaint.style = Paint.Style.FILL
            } else {
                val sw = ring.currentStrokeWidth * s
                if (sw <= 0f) continue
                feedbackRingPaint.style = Paint.Style.STROKE
                feedbackRingPaint.strokeWidth = sw
            }
            canvas.drawCircle(rx, ry, radius, feedbackRingPaint)
        }
    }

    private fun appendUnitShapeToPath(
        targetPath: Path,
        cx: Float,
        cy: Float,
        r: Float,
        angle: Float,
        shape: UnitShape
    ) {
        if (shape == UnitShape.CIRCLE) {
            targetPath.addCircle(cx, cy, r * 0.88f, Path.Direction.CW)
            return
        }

        // Forward vector (fx, fy) and Right perpendicular vector (rx, ry)
        val fx = cos(angle)
        val fy = sin(angle)
        val rx = -fy
        val ry = fx

        fun addPt(forward: Float, right: Float, isFirst: Boolean = false) {
            val px = cx + fx * forward + rx * right
            val py = cy + fy * forward + ry * right
            if (isFirst) targetPath.moveTo(px, py) else targetPath.lineTo(px, py)
        }

        when (shape) {
            UnitShape.SQUARE -> {
                addPt(r, 0f, isFirst = true)
                addPt(0f, r)
                addPt(-r, 0f)
                addPt(0f, -r)
            }
            UnitShape.TRIANGLE -> {
                addPt(r * 1.18f, 0f, isFirst = true)
                addPt(-r * 0.85f, r * 0.95f)
                addPt(-r * 0.85f, -r * 0.95f)
            }
            UnitShape.RHOMBUS -> {
                val len = r * GameConfig.UNIT_RHOMBUS_LENGTH_RATIO
                val wid = r * GameConfig.UNIT_RHOMBUS_WIDTH_RATIO
                addPt(len, 0f, isFirst = true)
                addPt(0f, wid)
                addPt(-len, 0f)
                addPt(0f, -wid)
            }
            UnitShape.RECTANGLE -> {
                val len = r * GameConfig.UNIT_RECT_LENGTH_RATIO
                val wid = r * GameConfig.UNIT_RECT_WIDTH_RATIO
                addPt(len, -wid, isFirst = true)
                addPt(len, wid)
                addPt(-len, wid)
                addPt(-len, -wid)
            }
            UnitShape.ARROW -> {
                // 4-vertex dart with 1 concave back vertex
                val tip = r * GameConfig.UNIT_ARROW_TIP_RATIO
                val wingBack = -r * GameConfig.UNIT_ARROW_WING_BACK_RATIO
                val wingSpan = r * GameConfig.UNIT_ARROW_WING_SPAN_RATIO
                val concaveBack = -r * GameConfig.UNIT_ARROW_CONCAVE_RATIO
                addPt(tip, 0f, isFirst = true)
                addPt(wingBack, wingSpan)
                addPt(concaveBack, 0f)
                addPt(wingBack, -wingSpan)
            }
            UnitShape.CROSS -> {
                val a = r * GameConfig.UNIT_CROSS_ARM_RATIO
                val t = r * GameConfig.UNIT_CROSS_THICKNESS_RATIO
                addPt(a, -t, isFirst = true)
                addPt(a, t)
                addPt(t, t)
                addPt(t, a)
                addPt(-t, a)
                addPt(-t, t)
                addPt(-a, t)
                addPt(-a, -t)
                addPt(-t, -t)
                addPt(-t, -a)
                addPt(t, -a)
                addPt(t, -t)
            }
            UnitShape.CIRCLE -> Unit
        }
        targetPath.close()
    }

    private fun drawArrowhead(canvas: Canvas, x: Float, y: Float, angle: Float) {
        val arrowSize = 10f * s
        val backAngle1 = angle + 2.5f
        val backAngle2 = angle - 2.5f
        path.reset()
        path.moveTo(x + cos(angle) * arrowSize, y + sin(angle) * arrowSize)
        path.lineTo(x + cos(backAngle1) * arrowSize, y + sin(backAngle1) * arrowSize)
        path.lineTo(x + cos(backAngle2) * arrowSize, y + sin(backAngle2) * arrowSize)
        path.close()
        canvas.drawPath(path, tetherArrowPaint)
    }
}
