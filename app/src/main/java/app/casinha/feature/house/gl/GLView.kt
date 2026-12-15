package app.casinha.feature.house.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.util.Log
import android.view.TextureView
import java.util.concurrent.ConcurrentLinkedQueue

/** O que desenha dentro de um [GLView]. Todos os métodos rodam na thread de GL. */
interface GLScene {
    fun onCreate()
    fun onResize(width: Int, height: Int)
    fun onDraw(nanos: Long)
    fun onDestroy()
}

/**
 * TextureView com uma thread de OpenGL ES 3 própria. TextureView (e não SurfaceView) para
 * respeitar o recorte arredondado do card e rolar junto com a lista.
 */
class GLView(context: Context, private val scene: GLScene) : TextureView(context), TextureView.SurfaceTextureListener {
    @Volatile var paused = false
    private var thread: RenderThread? = null
    private val queue = ConcurrentLinkedQueue<Runnable>()

    init { surfaceTextureListener = this }

    /** Executa [block] na thread de GL antes do próximo quadro. */
    fun queueOnGl(block: Runnable) { queue.add(block) }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        thread = RenderThread(st, width, height).also { it.start() }
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        thread?.resize(width, height)
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        thread?.finish()
        thread = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    private inner class RenderThread(private val st: SurfaceTexture, @Volatile var w: Int, @Volatile var h: Int) : Thread("casinha-gl") {
        @Volatile private var running = true
        @Volatile private var sizeChanged = true

        fun resize(width: Int, height: Int) { w = width; h = height; sizeChanged = true }

        fun finish() {
            running = false
            interrupt()
            runCatching { join(1500) }
        }

        override fun run() {
            val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val ver = IntArray(2)
            EGL14.eglInitialize(display, ver, 0, ver, 1)
            val attribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, 0x40 /* EGL_OPENGL_ES3_BIT_KHR */, EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val num = IntArray(1)
            EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, num, 0)
            if (num[0] == 0) { Log.e("CasinhaGL", "sem config ES3"); return }
            val ctx: EGLContext = EGL14.eglCreateContext(
                display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
            )
            val surface: EGLSurface = EGL14.eglCreateWindowSurface(display, configs[0], st, intArrayOf(EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(display, surface, surface, ctx)
            EGL14.eglSwapInterval(display, 1)

            scene.onCreate()
            try {
                while (running) {
                    val start = System.nanoTime()
                    while (true) (queue.poll() ?: break).run()
                    if (sizeChanged) { sizeChanged = false; scene.onResize(w, h) }
                    if (paused) { sleep(60); continue }
                    scene.onDraw(start)
                    EGL14.eglSwapBuffers(display, surface)
                    // ~60 fps: TextureView nem sempre bloqueia na troca de buffer
                    val spent = (System.nanoTime() - start) / 1_000_000
                    if (spent < 16) sleep(16 - spent)
                }
            } catch (_: InterruptedException) {
            } finally {
                scene.onDestroy()
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                EGL14.eglDestroySurface(display, surface)
                EGL14.eglDestroyContext(display, ctx)
            }
        }
    }
}
