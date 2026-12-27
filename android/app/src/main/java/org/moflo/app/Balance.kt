package org.moflo.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import org.moflo.core.Tilt
import org.moflo.gl.Room

/** Le téléphone penché, secoué, bercé. L'accéléromètre ne demande aucune permission ; sans lui, rien ne change. */
class Balance(context: Context, private val room: Room) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    @Suppress("DEPRECATION")
    private val display = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay
    private var tilt = Tilt()
    private var last = 0L

    fun set(on: Boolean) {
        val s = sensor ?: return
        if (on) { tilt = Tilt(); last = 0; manager?.registerListener(this, s, 40_000) } else { manager?.unregisterListener(this); room.lean = .0; room.rock = .0 }
    }

    override fun onSensorChanged(e: SensorEvent) {
        val dt = if (last == 0L) .0 else ((e.timestamp - last) / 1e9).coerceIn(.0, .2)
        last = e.timestamp
        val a = e.values[0].toDouble(); val b = e.values[1].toDouble()
        // Le capteur suit le téléphone, pas l'écran : on tourne avec lui.
        val (x, y) = when (display.rotation) { Surface.ROTATION_90 -> -b to a; Surface.ROTATION_180 -> -a to -b; Surface.ROTATION_270 -> b to -a; else -> a to b }
        if (tilt.feel(x, y, e.values[2].toDouble(), dt)) room.shaken = true
        room.lean = tilt.lean; room.rock = tilt.rock
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
}
