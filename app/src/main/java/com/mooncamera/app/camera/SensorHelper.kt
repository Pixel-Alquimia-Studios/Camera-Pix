package com.mooncamera.app.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.atan2
import kotlin.math.sqrt

data class DeviceMotionState(
    val rollDegrees: Float = 0f,
    val gyroMagnitude: Float = 0f,
    val isSteady: Boolean = true
)

@Composable
fun rememberDeviceMotionState(): DeviceMotionState {
    val context = LocalContext.current
    var rollDegrees by remember { mutableFloatStateOf(0f) }
    var gyroMagnitude by remember { mutableFloatStateOf(0f) }
    var isSteady by remember { mutableStateOf(true) }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val accel = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val gyro = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ACCELEROMETER -> {
                        val ax = event.values[0]
                        val ay = event.values[1]
                        val angle = Math.toDegrees(atan2(ax.toDouble(), ay.toDouble())).toFloat()
                        rollDegrees = rollDegrees * 0.8f + angle * 0.2f
                    }
                    Sensor.TYPE_GYROSCOPE -> {
                        val gx = event.values[0]
                        val gy = event.values[1]
                        val gz = event.values[2]
                        val mag = sqrt(gx * gx + gy * gy + gz * gz)
                        gyroMagnitude = gyroMagnitude * 0.6f + mag * 0.4f
                        isSteady = gyroMagnitude < 0.045f
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        accel?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        gyro?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }

        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    return DeviceMotionState(
        rollDegrees = rollDegrees,
        gyroMagnitude = gyroMagnitude,
        isSteady = isSteady
    )
}
