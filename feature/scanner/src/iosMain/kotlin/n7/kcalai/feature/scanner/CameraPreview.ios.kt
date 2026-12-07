package n7.kcalai.feature.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readValue
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.CoreGraphics.CGRectZero
import platform.QuartzCore.CATransaction
import platform.UIKit.UIView

/**
 * Живая картинка с камеры.
 *
 * Слой превью лежит в обычной `UIView`, а не рисуется Compose: кадры с камеры
 * система отдаёт прямо в слой, и путь через Skia добавил бы копию кадра
 * и задержку на каждом.
 *
 * Сессия приходит снаружи и переживает смену шага: окно одно — от штрих-кода
 * до карточки, — и гаснуть камере между ними незачем.
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
internal fun CameraPreview(session: CameraSession, modifier: Modifier = Modifier) {
    val layer = remember(session) {
        AVCaptureVideoPreviewLayer(session = session.session).apply {
            // Кадр закрывает экран целиком, обрезая края: пустых полос по бокам
            // у камеры не бывает.
            videoGravity = AVLayerVideoGravityResizeAspectFill
        }
    }

    DisposableEffect(session) {
        onDispose { session.stop() }
    }

    UIKitView(factory = { PreviewView(layer) }, modifier = modifier)
}

/**
 * Вид под слой превью: держит его в своих границах.
 *
 * Сам вид Compose растягивает связями автолэйаута, а слои за видом не тянутся —
 * у `CALayer` на iOS нет ни автолэйаута, ни авторазмера. Без этого слой остаётся
 * в том прямоугольнике, какой был при создании, — нулевом, — и на экране чёрное
 * поле вместо камеры: сессия идёт, кадры приходят, показывать их негде.
 *
 * Размер ставится в `layoutSubviews`, а не обработчиком Compose: `onResize`
 * у старого `UIKitView` ничего не делает с 1.12, только печатает предупреждение.
 */
@OptIn(BetaInteropApi::class, ExperimentalForeignApi::class)
private class PreviewView(
    private val preview: AVCaptureVideoPreviewLayer,
) : UIView(frame = CGRectZero.readValue()) {

    init {
        layer.addSublayer(preview)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        // Без отключённых действий слой переезжает своей анимацией в четверть секунды:
        // окно съёмки само меняет рамку под этикетку, и картинка отставала бы от неё.
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        preview.setFrame(bounds)
        CATransaction.commit()
    }
}
