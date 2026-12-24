package n7.kcalai.feature.scanner

import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import n7.kcalai.model.Log
import n7.kcalai.model.ProductDraft
import n7.kcalai.repositories.LabelReading
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureSessionInterruptionEndedNotification
import platform.AVFoundation.AVCaptureSessionInterruptionReasonKey
import platform.AVFoundation.AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableWithMultipleForegroundApps
import platform.AVFoundation.AVCaptureSessionWasInterruptedNotification
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSNumber
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIInterfaceOrientation
import platform.UIKit.UIInterfaceOrientationPortrait
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

/**
 * Камера на iOS: AVFoundation, штрих-код читает сама система, этикетку — Vision.
 * Окно вокруг неё общее, см. [ScannerDialog].
 *
 * Опт-ин — из-за буферов кадров: они приходят указателями, а указатели
 * в cinterop ещё помечены экспериментальными.
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun rememberScanCamera(
    reading: () -> Boolean,
    onBarcode: (String) -> Unit,
    onFrame: (LabelFrame) -> Unit,
    outcome: () -> String?,
): ScanCamera {
    val camera = remember { IosScanCamera() }
    val currentReading by rememberUpdatedState(reading)
    val currentBarcode by rememberUpdatedState(onBarcode)
    val currentFrame by rememberUpdatedState(onFrame)

    LaunchedEffect(Unit) {
        if (!camera.granted) {
            camera.granted = requestCamera()
            camera.answered = true
        }
    }

    val scope = rememberCoroutineScope()
    val session = remember(camera.granted) {
        if (!camera.granted) {
            null
        } else {
            val analyzer = LabelAnalyzer(
                scope = scope,
                reading = { currentReading() },
                screen = { camera.screen },
                onFrame = { frame -> currentFrame(frame) },
            )
            CameraSession(
                // Метаданные приходят на очереди камеры, а окно меняет своё состояние
                // только на главном потоке — как на Android.
                onBarcode = { code -> dispatch_async(dispatch_get_main_queue()) { currentBarcode(code) } },
                onFrame = analyzer::analyze,
            )
        }
    }
    DisposableEffect(session) {
        // Слушаем до старта: рядом с другим приложением камеру отбирают сразу.
        val watch = session?.let { watchPauses(it) { paused -> camera.paused = paused } }
        if (session != null && !session.start()) {
            Log.w(TAG, "камера не открылась — остаётся ручной ввод")
        }
        camera.closeFocus = session?.closeFocus
        onDispose {
            watch?.invoke()
            camera.paused = false
            session?.stop()
        }
    }
    camera.session = session
    return camera
}

private class IosScanCamera : ScanCamera {

    override var granted by mutableStateOf(cameraAuthorized())

    // Пока не спросили, показывать «доступа нет» рано: человек ещё не отвечал.
    override var answered by mutableStateOf(granted)

    var session: CameraSession? by mutableStateOf(null)

    override var paused by mutableStateOf(false)

    override var closeFocus: CloseFocus? by mutableStateOf(null)

    // Превью закрывает окно целиком, см. [CameraPreview].
    override val fillsWindow: Boolean = true

    // Vision получает кадр как есть, см. [recognizeLabel].
    override val readsSmall: Boolean = true

    /** Как повёрнут экран — для кадра этикетки. Пишет превью, читает разбор, оба на главном потоке. */
    var screen: UIInterfaceOrientation = UIInterfaceOrientationPortrait

    /**
     * iOS спрашивает о камере один раз за установку — дальше только настройки.
     * Разрешение, данное там, перезапускает приложение: проверять по возвращении нечего.
     */
    override fun request() {
        val settings = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
        UIApplication.sharedApplication.openURL(settings, options = emptyMap<Any?, Any>(), completionHandler = null)
    }

    /** Читателя этикеток по кадру на iOS пока нет: карточка ждёт камеру и человека. */
    override val secondOpinion: (suspend () -> ProductDraft?)? = null

    @Composable
    override fun Preview(modifier: Modifier, zoom: Float, onPinch: ((Float) -> Unit)?, fit: Float) {
        val current = session ?: return
        LaunchedEffect(current, zoom) { current.zoom(zoom) }
        val pinch by rememberUpdatedState(onPinch)
        CameraPreview(
            session = current,
            modifier = modifier.fillMaxSize().then(
                if (onPinch != null) {
                    Modifier.pointerInput(Unit) { detectTransformGestures { _, _, factor, _ -> pinch?.invoke(factor) } }
                } else {
                    Modifier
                }
            ),
            onTurn = { screen = it },
        )
    }
}

/**
 * Отладка разбора этикетки — инструмент под Android: там он показывает, что
 * прочёл свой движок и где разошлись кадры. Здесь читает Vision, своего движка нет,
 * и показывать нечего.
 */
@Composable
actual fun LabelDebugDialog(onRead: (LabelReading) -> Unit, onDismiss: () -> Unit) {
    LaunchedEffect(Unit) { onDismiss() }
}

/**
 * Камеру забрали или вернули. Причин у системы много — звонок, перегрев, — но сказать человеку
 * есть что только про соседнее приложение: это он может исправить сам.
 *
 * @return перестать слушать
 */
private fun watchPauses(session: CameraSession, onPaused: (Boolean) -> Unit): () -> Unit {
    val center = NSNotificationCenter.defaultCenter
    val interrupted = center.addObserverForName(AVCaptureSessionWasInterruptedNotification, session.session, NSOperationQueue.mainQueue) { note ->
        val reason = (note?.userInfo?.get(AVCaptureSessionInterruptionReasonKey) as? NSNumber)?.longValue
        Log.i(TAG, "камеру забрали, причина $reason")
        if (reason == AVCaptureSessionInterruptionReasonVideoDeviceNotAvailableWithMultipleForegroundApps) onPaused(true)
    }
    val ended = center.addObserverForName(AVCaptureSessionInterruptionEndedNotification, session.session, NSOperationQueue.mainQueue) { _ ->
        onPaused(false)
    }
    return {
        center.removeObserver(interrupted)
        center.removeObserver(ended)
    }
}

private fun cameraAuthorized(): Boolean =
    AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) == AVAuthorizationStatusAuthorized

private suspend fun requestCamera(): Boolean = suspendCancellableCoroutine { continuation ->
    AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { granted ->
        continuation.resume(granted)
    }
}

private const val TAG = "ScanCamera"
