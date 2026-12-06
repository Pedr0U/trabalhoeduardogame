package com.pedro.miniplatformadventure

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity

class GameActivity : AppCompatActivity(), SensorEventListener {

    private lateinit var gameView: GameView
    private var sensorManager: SensorManager? = null
    private var accelerometer: Sensor? = null
    private var tiltEnabled: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val startPhase = intent.getIntExtra(MainActivity.EXTRA_PHASE, 1).coerceIn(1, 3)
        tiltEnabled = intent.getBooleanExtra(MainActivity.EXTRA_TILT, false)
        val soundEnabled = intent.getBooleanExtra(MainActivity.EXTRA_SOUND, true)

        gameView = GameView(this, startPhase, tiltEnabled, soundEnabled)
        setContentView(gameView)

        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    }

    override fun onResume() {
        super.onResume()
        gameView.resume()
        if (tiltEnabled && accelerometer != null) {
            sensorManager?.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    override fun onPause() {
        if (tiltEnabled) {
            sensorManager?.unregisterListener(this)
        }
        gameView.pause()
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (!tiltEnabled || event == null) return
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        // In landscape, the Y axis gives left/right tilt. Negative = left, positive = right.
        val tilt = event.values[1]
        gameView.setTiltInput(tilt)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        // Not used.
    }
}
