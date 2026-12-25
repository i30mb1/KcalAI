package n7.kcalai.ui

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SkiaGraphicsContext
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.platform.registerSkikoComposeImplementation
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jetbrains.skia.PictureRecorder
import org.jetbrains.skia.Rect

/**
 * Рассыпание сообщения по-настоящему, на Skia: на iOS каждый `drawImage` копирует снимок целиком, и снимок,
 * нарисованный кусками, съедал сотни мегабайт за секунду — iPad закрывал приложение.
 */
@OptIn(InternalComposeUiApi::class)
class DustFrameTest {

    @Test
    fun `нетронутое рисуется одной командой а не по куску на строку`() = runTest {
        registerSkikoComposeImplementation()
        val density = Density(2f)
        val layer = SkiaGraphicsContext().createGraphicsLayer()
        layer.record(density, LayoutDirection.Ltr, IntSize(WIDTH, HEIGHT)) { drawRect(Color.Red) }
        val dust = Dust(layer)
        // Часы стоят: волна ещё не тронулась, и в кадре один снимок.
        val scatter = launch(BroadcastFrameClock()) { dust.scatter(4) }
        runCurrent()
        assertTrue(dust.crumbs != null, "сообщение начало рассыпаться")

        val recorder = PictureRecorder()
        val canvas = recorder.beginRecording(Rect.makeWH(WIDTH.toFloat(), HEIGHT.toFloat())).asComposeCanvas()
        CanvasDrawScope().draw(density, LayoutDirection.Ltr, canvas, Size(WIDTH.toFloat(), HEIGHT.toFloat())) { drawDust(dust) }
        val commands = recorder.finishRecordingAsPicture().approximateOpCount
        scatter.cancel()

        assertTrue(commands < 20, "команд рисования $commands на ${dust.rows.size} строк")
    }

    private companion object {
        const val WIDTH = 900
        const val HEIGHT = 180
    }
}
