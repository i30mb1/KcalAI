package n7.kcalai.shake

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import n7.kcalai.model.Tilt
import n7.kcalai.model.TiltFilter

/**
 * Наклон телефона — потоком, пока его собирают: для блика на плёнке блюда.
 *
 * Датчик силы тяжести, а где его нет — акселерометр. Слушается только пока есть подписчик, то есть пока
 * на экране плашка блюда. Что из показаний наклон, решает общий [TiltFilter]. Без датчиков поток пуст.
 */
fun phoneTilt(context: Context): Flow<Tilt> = callbackFlow {
    val manager = context.getSystemService(SensorManager::class.java)
    val sensor = manager?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    if (manager == null || sensor == null) {
        close()
        return@callbackFlow
    }

    val filter = TiltFilter()
    val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            trySend(filter.onSample(event.values[0], event.values[1], event.timestamp / NANOS_PER_MS))
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }
    manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
    awaitClose { manager.unregisterListener(listener) }
}

private const val NANOS_PER_MS = 1_000_000L
