package n7.kcalai.feature.scanner

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.awaitCancellation

/**
 * Превью камеры и разбор её кадров.
 *
 * Официальный `CameraXViewfinder` вместо `PreviewView`, завёрнутого в `AndroidView`.
 * Разница не в опрятности: у вью, случайно попавшей в композицию, собственные
 * правила жизни surface, и согласовывать их с правилами композиции приходится
 * руками — а расплата за несогласованность выглядит как рывок картинки в момент,
 * когда человек наводит камеру.
 *
 * Кадр в анализ приходит уже повёрнутым: [ImageAnalysis.Builder.setOutputImageRotationEnabled]
 * просит об этом саму камеру. Прошлый путь через `CameraController` такого
 * не умел, и разворачивать кадр приходилось своим `Canvas` — лишняя копия
 * на пять мегабайт на каждом кадре.
 *
 * Зум здесь — не свойство вьюфайндера, а команда камере: `CameraXViewfinder`
 * только рисует поверхность, приближение делает `CameraControl`, и жест
 * щипка вешается на превью самим. Кадр в анализ уходит уже приближенным —
 * сенсор отдаёт те же 960×1280 с меньшего поля, и текст в них крупнее.
 *
 * @param zoom во сколько раз приблизить. Обрезается до предела камеры.
 * @param onPinch щипок по превью: во сколько раз человек развёл пальцы
 *        с прошлого события. `null` — превью зум жестом не меняет.
 * @param alignment и [contentScale] — как превью ложится на экран
 * @param onLens камера открылась: где она начинает видеть резко
 * @param analysis собрать анализ кадров. Зовётся один раз за сессию: внутри
 *        живут нативные модели и потоки, и пересоздавать их на перерисовке нельзя.
 */
@Composable
internal fun CameraFrames(
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
    onPinch: ((Float) -> Unit)? = null,
    alignment: Alignment = Alignment.TopCenter,
    contentScale: ContentScale = ContentScale.FillWidth,
    onLens: (CloseFocus?) -> Unit = {},
    analysis: () -> FrameAnalysis,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val frames = remember { analysis() }
    DisposableEffect(frames) { onDispose { frames.close() } }

    var request by remember { mutableStateOf<SurfaceRequest?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    // Жест ставится один раз, а обработчик щипка меняется: зовётся всегда свежий.
    val pinch by rememberUpdatedState(onPinch)

    LaunchedEffect(lifecycleOwner, frames) {
        val provider = ProcessCameraProvider.awaitInstance(context)
        val preview = Preview.Builder().build().apply {
            setSurfaceProvider { incoming -> request = incoming }
        }
        try {
            camera = provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                frames.useCase,
            ).also { onLens(it.cameraInfo.closeFocus()) }
            // Сессия живёт, пока жив экран. Отвязка — в finally, чтобы камера
            // отпускалась и при обычном закрытии, и при отмене корутины.
            awaitCancellation()
        } finally {
            camera = null
            provider.unbindAll()
        }
    }

    // Отдельно от привязки: зум меняется щипком посреди съёмки, а камера
    // при этом не перепривязывается.
    LaunchedEffect(camera, zoom) {
        val bound = camera ?: return@LaunchedEffect
        val range = bound.cameraInfo.zoomState.value
        val allowed = zoom.coerceIn(range?.minZoomRatio ?: 1f, range?.maxZoomRatio ?: 1f)
        bound.cameraControl.setZoomRatio(allowed)
    }

    request?.let { surface ->
        // По умолчанию кадр показывается целиком, по ширине и от верхнего края,
        // а не обрезанным по центру: то, что видит человек, и то, что уходит
        // в разбор этикетки, — одна и та же картинка. Что ниже кадра, закрывает
        // панель полей. Экрану без панели нужна обрезка — см. параметры.
        CameraXViewfinder(
            surfaceRequest = surface,
            alignment = alignment,
            contentScale = contentScale,
            modifier = modifier
                .fillMaxSize()
                .then(
                    if (onPinch != null) {
                        Modifier.pointerInput(Unit) {
                            detectTransformGestures { _, _, factor, _ -> pinch?.invoke(factor) }
                        }
                    } else {
                        Modifier
                    }
                ),
        )
    }
}

/**
 * Анализ кадров вместе со всем, что закрывается вместе с ним.
 *
 * Анализатор снимается первым, а уже потом освобождаются нативные сессии:
 * иначе кадр, стоящий в очереди, придёт в закрытый движок.
 */
internal class FrameAnalysis(
    val useCase: ImageAnalysis,
    private val onClose: () -> Unit,
) {
    fun close() {
        useCase.clearAnalyzer()
        onClose()
    }
}

/**
 * Где камера начинает видеть резко, по её паспорту: расстояние там в диоптриях.
 *
 * Не откалиброванная камера пишет в него число без единиц — такому верить нельзя. Ноль — резкость не
 * наводится вовсе.
 */
@OptIn(ExperimentalCamera2Interop::class)
private fun CameraInfo.closeFocus(): CloseFocus? {
    val passport = Camera2CameraInfo.from(this)
    val calibration = passport.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_FOCUS_DISTANCE_CALIBRATION)
    if (calibration == null || calibration == CameraMetadata.LENS_INFO_FOCUS_DISTANCE_CALIBRATION_UNCALIBRATED) return null
    val diopters = passport.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: return null
    val sensor = passport.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
    val focal = passport.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return null
    if (diopters <= 0f || focal <= 0f) return null
    return closeFocus(nearestMm = MM_PER_METER / diopters, view = maxOf(sensor.width, sensor.height) / focal)
}

private const val MM_PER_METER = 1_000f
