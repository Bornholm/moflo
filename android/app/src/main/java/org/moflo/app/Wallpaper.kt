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
        private lateinit var loop: Loop

        override fun onCreate(holder: SurfaceHolder) {
            super.onCreate(holder)
            // Le système interdit à un fond d'écran de changer de taille : trop lent, il bouge moins souvent.
            room.slow = Home.of(this@Wallpaper).modest
            loop = Loop(this@Wallpaper, room, { room.slow = true })
            loop.visible(false)
            setTouchEventsEnabled(true)
        }

        private var full = 1 to 1

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            full = width to height
            loop.surface(holder.surface)
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) { loop.release(); super.onSurfaceDestroyed(holder) }

        override fun onVisibilityChanged(visible: Boolean) {
            if (visible) room.glanced = true
            loop.visible(visible)
            if (visible) room.saver = getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode == true
            if (!visible) { Home.of(this@Wallpaper).save(); Widget.refresh(this@Wallpaper, 5) }
        }

        override fun onTouchEvent(e: MotionEvent) {
            val what = when (e.actionMasked) { MotionEvent.ACTION_DOWN -> Touch.DOWN; MotionEvent.ACTION_MOVE -> Touch.MOVE; MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Touch.UP; else -> return }
            val x = e.x.toDouble() / full.first; val y = e.y.toDouble() / full.second
            loop.post { room.touch(what, x, y) }
        }

        override fun onDestroy() { loop.quit(); super.onDestroy() }
    }
}
