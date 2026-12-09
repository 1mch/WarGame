package cdev.wargame.ui

import android.content.Context
import android.graphics.PixelFormat
import android.util.AttributeSet
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import cdev.wargame.core.GameConfig
import cdev.wargame.core.GameEngine
import cdev.wargame.core.ScreenState
import kotlin.math.min
import kotlin.math.roundToInt

class GameSurfaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : SurfaceView(context, attrs), SurfaceHolder.Callback, Runnable {

    private var gameThread: Thread? = null
    @Volatile private var isRunning = false

    val engine = GameEngine()
    val renderer = CanvasRenderer()

    init {
        holder.addCallback(this)
        holder.setFormat(PixelFormat.RGBA_8888)
        renderer.setTypeface(AppFonts.bold(context))
        renderer.setCaptureArcTypeface(AppFonts.black(context))
        setOnTouchListener(GameInputHandler(engine, renderer))
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        applyPreferredSurfaceFrameRate(holder)
        startLoop()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        applyPreferredSurfaceFrameRate(holder)
        renderer.resize(width, height)
        engine.setupScreenBounds(width, height)
    }

    private fun applyPreferredSurfaceFrameRate(holder: SurfaceHolder) {
        try {
            holder.surface.setFrameRate(
                GameConfig.TARGET_MAX_FPS,
                Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                Surface.CHANGE_FRAME_RATE_ALWAYS
            )
        } catch (_: Exception) {
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        stopLoop()
    }

    fun startLoop() {
        if (!isRunning) {
            isRunning = true
            gameThread = Thread(this, "GameLoopThread").apply { start() }
        }
    }

    fun stopLoop() {
        isRunning = false
        try {
            gameThread?.join(500)
        } catch (_: InterruptedException) {
        }
        gameThread = null
    }

    override fun run() {
        var lastTime = System.nanoTime()
        var fpsFrames = 0
        var fpsElapsedMs = 0f
        val frameTimestampsNs = ArrayDeque<Long>(160)
        val avgWindowNs = GameConfig.DEBUG_FPS_AVG_WINDOW_MS * 1_000_000L

        while (isRunning) {
            if (GameConfig.PAUSE_SURFACE_RENDER_IN_MENU && engine.screenState != ScreenState.PLAYING) {
                if (frameTimestampsNs.isNotEmpty()) {
                    frameTimestampsNs.clear()
                }
                fpsFrames = 0
                fpsElapsedMs = 0f
                try {
                    Thread.sleep(GameConfig.SURFACE_MENU_IDLE_SLEEP_MS)
                } catch (_: InterruptedException) {
                }
                lastTime = System.nanoTime()
                continue
            }

            val now = System.nanoTime()
            val rawDtMs = (now - lastTime) / 1_000_000f
            lastTime = now

            // Clamp max dtMs to avoid huge teleport steps on pause/resume
            val dtMs = min(rawDtMs, GameConfig.MAX_DELTA_TIME_MS)

            if (!engine.isPaused) {
                engine.update(dtMs)
            }

            val canvas = try {
                if (GameConfig.USE_HARDWARE_CANVAS) {
                    holder.lockHardwareCanvas()
                } else {
                    holder.lockCanvas()
                }
            } catch (_: Exception) {
                null
            }

            if (canvas != null) {
                try {
                    renderer.render(canvas, engine)
                } finally {
                    try {
                        holder.unlockCanvasAndPost(canvas)
                    } catch (_: Exception) {
                    }
                }

                // Track rendered FPS and average frame time over DEBUG_FPS_UPDATE_INTERVAL_MS
                fpsFrames++
                fpsElapsedMs += rawDtMs
                if (fpsElapsedMs >= GameConfig.DEBUG_FPS_UPDATE_INTERVAL_MS) {
                    val avgFrameMs = fpsElapsedMs / fpsFrames
                    engine.debugFps = if (avgFrameMs > 0f) (1000f / avgFrameMs).roundToInt() else 0
                    engine.debugFrameTimeMs = avgFrameMs
                    fpsFrames = 0
                    fpsElapsedMs = 0f
                }

                // Track rolling average FPS over the last 1 second (DEBUG_FPS_AVG_WINDOW_MS)
                val frameEndNs = System.nanoTime()
                frameTimestampsNs.addLast(frameEndNs)
                val cutoffNs = frameEndNs - avgWindowNs
                while (frameTimestampsNs.isNotEmpty() && frameTimestampsNs.first() < cutoffNs) {
                    frameTimestampsNs.removeFirst()
                }
                engine.debugAvgFps1s = frameTimestampsNs.size
            } else {
                // Surface not ready yet — brief sleep to avoid busy-spin
                try {
                    Thread.sleep(4)
                } catch (_: InterruptedException) {
                }
            }
        }
    }
}
