package org.moflo.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import org.moflo.core.Speech
import org.moflo.gl.Frame
import org.moflo.gl.Loop
import org.moflo.gl.Room
import kotlin.concurrent.thread

/** Un coup d'œil sur l'écran d'accueil : une seule image, refaite toutes les demi-heures et quand on quitte l'application ou l'écran de veille. */
class Widget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val done = goAsync()
        thread { try { draw(context, manager, ids) } finally { done.finish() } }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = onUpdate(context, manager, intArrayOf(id))

    companion object {
        @Volatile private var drawnAt = 0L

        /** [apart] : laisser au moins tant de minutes entre deux images. */
        fun refresh(c: Context, apart: Int = 0) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (drawnAt > 0 && now - drawnAt < apart * 60_000L) return
            val context = c.applicationContext
            val m = AppWidgetManager.getInstance(context) ?: return
            val ids = m.getAppWidgetIds(ComponentName(context, Widget::class.java))
            if (ids.isNotEmpty()) thread { draw(context, m, ids) }
        }

        private fun draw(context: Context, m: AppWidgetManager, ids: IntArray) {
            drawnAt = android.os.SystemClock.elapsedRealtime()
            val home = Home.of(context)
            val speech = Speech(Home.lang(context))
            for (id in ids) {
                val o = m.getAppWidgetOptions(id)
                // En portrait, le lanceur donne la plus petite largeur et la plus grande hauteur.
                val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceIn(110, 500); val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 120).coerceIn(80, 500)
                val v = RemoteViews(context.packageName, if (Frame.tall(w, h)) R.layout.widget_tall else R.layout.widget)
                v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                val now = home.ask { advance(System.currentTimeMillis()); life.called to speech.doing(life.activity) }
                if (now == null) { v.setTextViewText(R.id.name, context.getString(R.string.app_name)); v.setTextViewText(R.id.doing, context.getString(R.string.egg_title)) } else {
                    // Une image trop lourde ne passe pas vers le lanceur : 2 pixels par dp suffisent.
                    Loop.picture(context, w * 2, h * 2, Room(home, inApp = false, onCard = true))?.let { v.setImageViewBitmap(R.id.picture, it) }
                    v.setTextViewText(R.id.name, now.first); v.setTextViewText(R.id.doing, now.second)
                }
                m.updateAppWidget(id, v)
            }
        }
    }
}
