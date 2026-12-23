package n7.kcalai.ios

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import n7.kcalai.model.ScreenTurn
import n7.kcalai.model.Tilt
import n7.kcalai.model.TiltFilter
import platform.CoreMotion.CMMotionManager
import platform.Foundation.NSOperationQueue
import kotlin.math.roundToLong
import platform.UIKit.UIApplication
import platform.UIKit.UIInterfaceOrientationLandscapeLeft
import platform.UIKit.UIInterfaceOrientationLandscapeRight
import platform.UIKit.UIInterfaceOrientationPortraitUpsideDown

/**
 * Наклон телефона — потоком, пока его собирают: для блика на плёнке блюда.
 *
 * Слушается только пока есть подписчик, то есть пока на экране плашка блюда. Что из показаний наклон,
 * решает общий [TiltFilter] — тот же, что на Android. Без датчика поток пуст.
 */
@OptIn(ExperimentalForeignApi::class)
fun phoneTilt(): Flow<Tilt> = callbackFlow {
    val manager = CMMotionManager()
    if (!manager.deviceMotionAvailable) {
        close()
        return@callbackFlow
    }

    val filter = TiltFilter()
    manager.deviceMotionUpdateInterval = UPDATE_INTERVAL_SECONDS
    manager.startDeviceMotionUpdatesToQueue(NSOperationQueue.mainQueue) { motion, _ ->
        val gravity = motion?.gravity ?: return@startDeviceMotionUpdatesToQueue
        // CoreMotion меряет в g и направляет силу тяжести к земле, Android — в м/с² и от земли:
        // знак обратный, иначе блик ехал бы не в ту сторону.
        val tilt = gravity.useContents {
            filter.onSample(
                deviceX = (-x * GRAVITY).toFloat(),
                deviceY = (-y * GRAVITY).toFloat(),
                atMs = (motion.timestamp * MILLIS_PER_SECOND).roundToLong(),
                turn = screenTurn(),
            )
        }
        trySend(tilt)
    }
    awaitClose { manager.stopDeviceMotionUpdates() }
}

/** Как повёрнут экран: iPad держат и лёжа, а датчик меряет в осях корпуса. */
private fun screenTurn(): ScreenTurn =
    when (UIApplication.sharedApplication.keyWindow?.windowScene?.effectiveGeometry?.interfaceOrientation) {
        UIInterfaceOrientationPortraitUpsideDown -> ScreenTurn.UPSIDE_DOWN
        // Кнопка «домой» справа — верх корпуса смотрит влево.
        UIInterfaceOrientationLandscapeRight -> ScreenTurn.TOP_LEFT
        UIInterfaceOrientationLandscapeLeft -> ScreenTurn.TOP_RIGHT
        else -> ScreenTurn.UPRIGHT
    }

/** То же, что `SENSOR_DELAY_UI` на Android. */
private const val UPDATE_INTERVAL_SECONDS = 1.0 / 60
private const val MILLIS_PER_SECOND = 1_000.0
private const val GRAVITY = 9.81
