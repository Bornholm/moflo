package org.moflo.gl

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Ce que la boucle anime et dessine. Appelé sur le fil du rendu. */
interface Show {
    fun start(gl: Gl)
    fun resize(gl: Gl, w: Int, h: Int)
    fun frame(gl: Gl, dt: Double)
    /** Images par seconde souhaitées en ce moment. */
    val rate: Int
    fun stop()
}

/** Un contexte EGL et sa surface. */
private class Egl(private val alpha: Int = 0) {
    val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val config: EGLConfig
    private val context: EGLContext
    var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        private set

    init {
        val v = IntArray(2)
        check(EGL14.eglInitialize(display, v, 0, v, 1)) { "EGL indisponible" }
        config = pick(4) ?: pick(0) ?: error("aucune configuration EGL")
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "pas de contexte OpenGL ES 2" }
    }

    private fun pick(samples: Int): EGLConfig? {
        val a = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, alpha, EGL14.EGL_DEPTH_SIZE, 16,
            EGL14.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0, EGL14.EGL_SAMPLES, samples, EGL14.EGL_NONE,
        )
        val out = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        return if (EGL14.eglChooseConfig(display, a, 0, out, 0, 1, n, 0) && n[0] > 0) out[0] else null
    }

    fun window(s: Surface) = use(EGL14.eglCreateWindowSurface(display, config, s, intArrayOf(EGL14.EGL_NONE), 0))
    fun offscreen(w: Int, h: Int) = use(EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, w, EGL14.EGL_HEIGHT, h, EGL14.EGL_NONE), 0))

    private fun use(s: EGLSurface?): Boolean {
        drop()
        if (s == null || s == EGL14.EGL_NO_SURFACE) return false
        surface = s
        return EGL14.eglMakeCurrent(display, s, s, context)
    }

    fun drop() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        surface = EGL14.EGL_NO_SURFACE
    }

    /** La taille réelle, seule fiable : l'annonce du système arrive parfois avant ou après le vrai changement. */
    fun size(): Pair<Int, Int> {
        val v = IntArray(2)
        EGL14.eglQuerySurface(display, surface, EGL14.EGL_WIDTH, v, 0); EGL14.eglQuerySurface(display, surface, EGL14.EGL_HEIGHT, v, 1)
        return v[0] to v[1]
    }

    fun swap() = EGL14.eglSwapBuffers(display, surface)

    // Pas d'eglTerminate : l'affichage est partagé avec le reste de l'application (fond d'écran, widget, Compose).
    fun free() { drop(); EGL14.eglDestroyContext(display, context); EGL14.eglReleaseThread() }
}

/** Assez de mémoire pour des dessins fins ? */
fun textureSize(c: Context): Int {
    val m = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    return if (m.isLowRamDevice || m.memoryClass < 160) 512 else 1024
}

/**
 * La boucle de rendu, sur son propre fil, pour n'importe quelle surface :
 * l'écran de l'application ou le fond d'écran. Cachée, elle s'arrête net.
 */
class Loop(context: Context, private val show: Show, private val onSlow: () -> Unit = {}, private val onSized: () -> Unit = {}) : Choreographer.FrameCallback {
    private val detail = textureSize(context)
    private val thread = HandlerThread("moflo-gl", Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val handler = Handler(thread.looper)
    private var egl: Egl? = null
    private var gl: Gl? = null
    private var ready = false
    private var visible = true
    private var ticking = false
    private var last = 0L
    private var cost = .0
    private var frames = 0

    /** Durée moyenne d'une image, en millisecondes. */
    @Volatile var milliseconds = .0
        private set

    fun post(run: () -> Unit) { handler.post(run) }

    private var target: Surface? = null
    private var size = 0 to 0
    private var failures = 0

    fun surface(s: Surface) = post { target = s; failures = 0; open() }

    private fun open() {
        val s = target?.takeIf { it.isValid } ?: return
        try {
            val e = egl ?: Egl().also { egl = it }
            if (!e.window(s)) return
            val g = gl ?: Gl(detail).also { gl = it; show.start(it) }
            size = 0 to 0
            ready = true; frames = 0; cost = .0
            // La première image tout de suite : pas d'écran noir.
            draw(g, .0); tick()
        } catch (x: RuntimeException) { Log.e("moflo", "rendu impossible", x) }
    }

    /** Rend la surface au système : à attendre avant qu'il la détruise. */
    fun release() {
        val done = java.util.concurrent.CountDownLatch(1)
        handler.post { ready = false; target = null; egl?.drop(); done.countDown() }
        done.await(800, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    fun visible(v: Boolean) = post { visible = v; if (v) { last = 0; tick() } }

    fun quit() {
        handler.post { ready = false; show.stop(); egl?.free(); egl = null; gl = null; thread.quitSafely() }
    }

    private fun tick() { if (ready && visible && !ticking) { ticking = true; Choreographer.getInstance().postFrameCallback(this) } }

    override fun doFrame(now: Long) {
        ticking = false
        if (!ready || !visible) return
        val elapsed = (now - last) / 1e9
        if (last == 0L || elapsed >= .9 / show.rate) {
            last = now
            gl?.let { draw(it, if (elapsed > 1) .0 else elapsed.coerceAtMost(.1)) }
        }
        if (!ready || ticking) return
        ticking = true
        // Entre deux images, on dort au lieu de se réveiller à chaque rafraîchissement.
        val wait = (1000.0 / show.rate - (System.nanoTime() - now) / 1e6 - 12).toLong()
        if (wait > 4) Choreographer.getInstance().postFrameCallbackDelayed(this, wait) else Choreographer.getInstance().postFrameCallback(this)
    }

    private fun draw(g: Gl, dt: Double) {
        val e = egl ?: return
        val t = System.nanoTime()
        val now = e.size()
        val sized = now != size && now.first > 0
        if (sized) { size = now; g.size(now.first, now.second); show.resize(g, now.first, now.second) }
        show.frame(g, dt)
        if (!e.swap()) {
            // La surface a changé sous nos pieds : on la rouvre, sans s'acharner.
            ready = false
            if (++failures < 5) handler.postDelayed({ if (!ready) open() }, 60)
            return
        }
        failures = 0
        if (sized) onSized()
        frames++
        cost += (System.nanoTime() - t) / 1e6
        if (frames == 60) {
            milliseconds = cost / frames
            if (milliseconds > 34) onSlow()
            frames = 0; cost = .0
        }
    }

    companion object {
        /** Une seule image, hors écran : le widget. */
        fun picture(context: Context, w: Int, h: Int, show: Show): Bitmap? {
            var egl: Egl? = null
            return try {
                egl = Egl(alpha = 8)
                if (!egl.offscreen(w, h)) return null
                val g = Gl(512)
                show.start(g); g.size(w, h); show.resize(g, w, h)
                show.frame(g, .0)
                val px = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
                GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, px)
                show.stop()
                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.copyPixelsFromBuffer(px)
                Bitmap.createBitmap(b, 0, 0, w, h, android.graphics.Matrix().apply { setScale(1f, -1f) }, false)
            } catch (x: RuntimeException) { Log.e("moflo", "image impossible", x); null } finally { egl?.free() }
        }
    }
}
