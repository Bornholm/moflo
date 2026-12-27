package org.moflo.app

import android.service.wallpaper.WallpaperService
import android.view.MotionEvent
import android.view.SurfaceHolder
import org.moflo.gl.Loop
import org.moflo.gl.Room
import org.moflo.gl.Touch

/** La même chambre, derrière les icônes. Arrêtée dès que l'écran d'accueil est caché. */
class Wallpaper : WallpaperService() {
    override fun onCreateEngine(): Engine = Behind()

    private inner class Behind : Engine() {
        private val room = Room(Home.of(this@Wallpaper), inApp = false)
        private var small = false
        private lateinit var loop: Loop

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            loop = Loop(this@Wallpaper, room) { slow() }
            loop.visible(false)
            setTouchEventsEnabled(true)
        }

        private var full = 0 to 0
        private fun slow() {
            if (small) return
            small = true
            android.os.Handler(mainLooper).post { surfaceHolder.setFixedSize(full.first * 2 / 3, full.second * 2 / 3) }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            if (!small) full = width to height
            loop.surface(holder.surface, width, height)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) { loop.release(); super.onSurfaceDestroyed(holder) }

        override fun onVisibilityChanged(visible: Boolean) {
            loop.visible(visible)
            if (!visible) Home.of(this@Wallpaper).save()
        }

        override fun onTouchEvent(e: MotionEvent) {
            val what = when (e.actionMasked) { MotionEvent.ACTION_DOWN -> Touch.DOWN; MotionEvent.ACTION_MOVE -> Touch.MOVE; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Touch.UP; else -> return }
            val x = e.x.toDouble() / full.first; val y = e.y.toDouble() / full.second
            loop.post { room.touch(what, x, y) }
        }

        override fun onDestroy() { loop.quit(); super.onDestroy() }
    }
}
