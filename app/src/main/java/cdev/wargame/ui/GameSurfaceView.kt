package cdev.wargame.ui

import android.content.Context
import android.graphics.PixelFormat
import android.util.AttributeSet
import android.view.SurfaceHolder
import android.view.SurfaceView
import cdev.wargame.core.GameConfig
import cdev.wargame.core.GameEngine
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
        setOnTouchListener(GameInputHandler(engine, renderer))
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        startLoop()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        renderer.resize(width, height)
        engine.setupScreenBounds(width, height)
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

        while (isRunning) {
            val now = System.nanoTime()
            val rawDtMs = (now - lastTime) / 1_000_000f
            lastTime = now

            // Clamp max dtMs to avoid huge teleport steps on pause/resume
            val dtMs = min(rawDtMs, 50f)

            if (!engine.isPaused) {
                engine.update(dtMs)
            }

            val canvas = holder.lockCanvas()
            if (canvas != null) {
                try {
                    renderer.render(canvas, engine)
                } finally {
                    holder.unlockCanvasAndPost(canvas)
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

            // Small yield to prevent busy-spin on unlocked surfaces
            try {
                Thread.sleep(2)
            } catch (_: InterruptedException) {
            }
        }
    }
}
