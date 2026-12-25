package n7.kcalai.feature.scanner

import kotlin.math.PI
import kotlin.math.tan
import kotlinx.cinterop.ExperimentalForeignApi
import n7.kcalai.model.Log
import n7.kcalai.repositories.BarcodeValidator
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureDevicePositionBack
import platform.AVFoundation.AVCaptureDeviceType
import platform.AVFoundation.AVCaptureDeviceTypeBuiltInDualWideCamera
import platform.AVFoundation.AVCaptureDeviceTypeBuiltInWideAngleCamera
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCapturePrimaryConstituentDeviceRestrictedSwitchingBehaviorConditionNone
import platform.AVFoundation.AVCapturePrimaryConstituentDeviceSwitchingBehaviorRestricted
import platform.AVFoundation.AVCapturePrimaryConstituentDeviceSwitchingBehaviorUnsupported
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPresetHigh
import platform.AVFoundation.AVCaptureSessionPresetPhoto
import platform.AVFoundation.AVCaptureVideoDataOutput
import platform.AVFoundation.AVCaptureVideoDataOutputSampleBufferDelegateProtocol
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.defaultDeviceWithDeviceType
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeEAN13Code
import platform.AVFoundation.AVMetadataObjectTypeEAN8Code
import platform.AVFoundation.AVMetadataObjectTypeUPCECode
import platform.AVFoundation.activePrimaryConstituentDevice
import platform.AVFoundation.deviceType
import platform.AVFoundation.minimumFocusDistance
import platform.AVFoundation.primaryConstituentDeviceSwitchingBehavior
import platform.AVFoundation.setPrimaryConstituentDeviceSwitchingBehavior
import platform.AVFoundation.videoZoomFactor
import platform.AVFoundation.virtualDeviceSwitchOverVideoZoomFactors
import platform.CoreMedia.CMSampleBufferGetImageBuffer
import platform.CoreMedia.CMSampleBufferRef
import platform.CoreVideo.CVPixelBufferGetHeight
import platform.CoreVideo.CVPixelBufferGetWidth
import platform.Foundation.NSNumber
import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPad
import platform.darwin.NSObject
import platform.darwin.dispatch_queue_create

/**
 * Камера: превью, штрих-код и кадры этикетки из одной сессии.
 *
 * Сессия одна на всё окно, как и на Android: шаг кода и шаг этикетки сменяют
 * друг друга, а камера при этом не гаснет и не запускается заново.
 *
 * Кадры этикетки и метаданные кода идут разными выходами: штрих-код читает сама
 * система, и своего распознавателя для него не нужно.
 */
@OptIn(ExperimentalForeignApi::class)
internal class CameraSession(
    private val onBarcode: (String) -> Unit,
    /** `step` — через сколько точек мерить резкость, см. [FrameSharpness.step]. */
    private val onFrame: (frame: platform.CoreVideo.CVPixelBufferRef, width: Int, height: Int, step: Int) -> Unit,
) {
    val session = AVCaptureSession()

    /** Свой поток: разбор кадра нельзя делать на главном — встанет вся вёрстка. */
    private val queue = dispatch_queue_create("n7.kcalai.camera", null)

    private var device: AVCaptureDevice? = null

    /** Приближение камеры, при котором картинка обычная, 1×: двойная камера считает от широкоугольной. */
    private var normal = 1.0

    /** Приближение просят и до запуска — тогда оно ждёт камеру. */
    private var zoom = 1f

    private val codes = object : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
        override fun captureOutput(
            output: AVCaptureOutput,
            didOutputMetadataObjects: List<*>,
            fromConnection: AVCaptureConnection,
        ) {
            didOutputMetadataObjects
                .filterIsInstance<AVMetadataMachineReadableCodeObject>()
                .forEach { code ->
                    // Приведение к EAN-13 и контрольная цифра — общим кодом: не прошедший
                    // её не должен покидать сканер, на пачке рядом бывает и не GTIN.
                    code.stringValue?.let { raw -> BarcodeValidator.normalize(raw)?.let(onBarcode) }
                }
        }
    }

    private val frames = object : NSObject(), AVCaptureVideoDataOutputSampleBufferDelegateProtocol {
        override fun captureOutput(
            output: AVCaptureOutput,
            didOutputSampleBuffer: CMSampleBufferRef?,
            fromConnection: AVCaptureConnection,
        ) {
            val pixels = didOutputSampleBuffer?.let(::CMSampleBufferGetImageBuffer) ?: return
            val step = device?.let {
                // Основная камера в двойной приближает от своего 1×, а не от широкоугольного.
                val main = it.activePrimaryConstituentDevice?.deviceType == AVCaptureDeviceTypeBuiltInWideAngleCamera
                FrameSharpness.step(it.videoZoomFactor / if (main) normal else 1.0, it.activeFormat.videoZoomFactorUpscaleThreshold)
            } ?: 1
            onFrame(pixels, CVPixelBufferGetWidth(pixels).toInt(), CVPixelBufferGetHeight(pixels).toInt(), step)
        }
    }

    /** @return удалось ли открыть камеру. `false` — остаётся ручной ввод, а не тупик. */
    fun start(): Boolean {
        // Камера спрашивается по типу, а не перебором `devicesWithMediaType`: тот список
        // с iOS 10 неполный — составные камеры новых айфонов в него не попадают вовсе,
        // и на телефоне он возвращал пустоту там, где в симуляторе всё находилось.
        val wide = backCamera(AVCaptureDeviceTypeBuiltInWideAngleCamera) ?: return false
        // У айфонов Про основная камера вблизи не видит, а широкоугольная рядом — видит. Код читает она,
        // этикетку с приближением — основная, см. [zoom].
        val macro = backCamera(AVCaptureDeviceTypeBuiltInDualWideCamera)
            ?.takeIf { it.minimumFocusDistance in 1 until wide.minimumFocusDistance }
        val camera = macro ?: wide
        device = camera
        normal = (macro?.virtualDeviceSwitchOverVideoZoomFactors?.firstOrNull() as? NSNumber)?.doubleValue ?: 1.0

        val input = AVCaptureDeviceInput.deviceInputWithDevice(camera, null) ?: return false
        session.beginConfiguration()
        // На планшете этикетку читают без приближения, и мелкой строке нужен весь кадр матрицы, а не 1080p.
        val whole = UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad
        session.sessionPreset = if (whole) AVCaptureSessionPresetPhoto else AVCaptureSessionPresetHigh
        if (!session.canAddInput(input)) {
            session.commitConfiguration()
            return false
        }
        session.addInput(input)

        val metadata = AVCaptureMetadataOutput()
        if (session.canAddOutput(metadata)) {
            session.addOutput(metadata)
            metadata.setMetadataObjectsDelegate(codes, queue)
            // Только линейные коды товаров: QR на пачке — это не её штрих-код.
            metadata.metadataObjectTypes = listOf(
                AVMetadataObjectTypeEAN13Code,
                AVMetadataObjectTypeEAN8Code,
                AVMetadataObjectTypeUPCECode,
            )
        }

        val video = AVCaptureVideoDataOutput()
        if (session.canAddOutput(video)) {
            // Пока считается кадр, следующие отбрасываются: инференс идёт десятки
            // миллисекунд, а кадры приходят каждые тридцать — копить их нельзя,
            // очередь растёт быстрее, чем расходится, и превью встаёт.
            video.alwaysDiscardsLateVideoFrames = true
            video.setSampleBufferDelegate(frames, queue)
            session.addOutput(video)
            if (whole) {
                // Иначе система ужимает кадр до размера экрана. Сначала снять автоматику: без этого — исключение.
                video.automaticallyConfiguresOutputBufferDimensions = false
                video.deliversPreviewSizedOutputBuffers = false
            }
        }
        session.commitConfiguration()

        if (macro != null) holdLens(macro)
        // До запуска: иначе первый кадр двойной камеры — широкоугольный.
        zoom(zoom)
        session.startRunning()
        return true
    }

    /** Где камера видит резко — после [start]: поле зрения зависит от выбранного кадра. */
    val closeFocus: CloseFocus?
        get() = device?.let {
            closeFocus(
                nearestMm = it.minimumFocusDistance.toFloat(),
                view = 2 * tan(it.activeFormat.videoFieldOfView * PI.toFloat() / 360) / normal.toFloat(),
            )
        }

    /**
     * Сама система меняет камеры, как только предмет чуть ближе или дальше, и картинка прыгает. Здесь камера
     * меняется только вслед за приближением: один раз, на переходе от кода к этикетке.
     */
    private fun holdLens(camera: AVCaptureDevice) {
        if (camera.primaryConstituentDeviceSwitchingBehavior == AVCapturePrimaryConstituentDeviceSwitchingBehaviorUnsupported) return
        if (!camera.lockForConfiguration(null)) return
        camera.setPrimaryConstituentDeviceSwitchingBehavior(
            AVCapturePrimaryConstituentDeviceSwitchingBehaviorRestricted,
            restrictedSwitchingBehaviorConditions = AVCapturePrimaryConstituentDeviceRestrictedSwitchingBehaviorConditionNone,
        )
        camera.unlockForConfiguration()
    }

    /**
     * Приближение: та же шкала, что у кнопки на Android.
     *
     * У двойной камеры 1× — чуть ниже порога, с которого доступна основная: на коде остаётся широкоугольная,
     * она видит и вблизи, и вдали.
     */
    fun zoom(factor: Float) {
        zoom = factor
        val camera = device ?: return
        runCatching {
            camera.lockForConfiguration(null)
            camera.videoZoomFactor = (factor * normal * if (normal > 1.0) BELOW_SWITCH else 1.0).coerceIn(1.0, camera.activeFormat.videoMaxZoomFactor)
            camera.unlockForConfiguration()
        }.onFailure { Log.w(TAG, "не удалось приблизить: $it") }
    }

    fun stop() {
        if (session.running) session.stopRunning()
    }

    private fun backCamera(type: AVCaptureDeviceType): AVCaptureDevice? =
        AVCaptureDevice.defaultDeviceWithDeviceType(type, AVMediaTypeVideo, AVCaptureDevicePositionBack)

    private companion object {
        const val TAG = "CameraSession"

        /** На глаз не видно, а порог не перейдён. */
        const val BELOW_SWITCH = 0.99
    }
}
