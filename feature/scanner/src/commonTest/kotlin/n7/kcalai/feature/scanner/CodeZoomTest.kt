package n7.kcalai.feature.scanner

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Приближение на шаге кода: пачку подносят, пока код не займёт рамку, и там камера обязана видеть резко. */
class CodeZoomTest {

    /** Сколько миллиметров поля помещается по ширине экрана на расстоянии [distance]. */
    private fun seen(lens: CloseFocus, distance: Float, zoom: Float, width: Float, height: Float): Float =
        distance * lens.view * minOf(1f, width / height) / zoom

    @Test
    fun `айфон Про не видит вблизи - код занимает половину экрана там где уже резко`() {
        val lens = CloseFocus(nearestMm = 240f, view = 1.48f)

        val zoom = codeZoom(lens, codeWindow = 354.dp, width = 402.dp, height = 874.dp)

        assertTrue(zoom in 2f..2.6f, "приближение $zoom")
        val share = 37f / seen(lens, distance = 240f, zoom = zoom, width = 402f, height = 874f)
        assertTrue(share in 0.45f..0.6f, "код занимает $share экрана")
    }

    @Test
    fun `камера видит вблизи - картинка почти не приближается`() {
        val zoom = codeZoom(CloseFocus(nearestMm = 100f, view = 1.48f), 354.dp, 402.dp, 874.dp)

        assertEquals(1f, zoom)
    }

    @Test
    fun `на планшете рамка уже экрана - приближать незачем`() {
        val lens = CloseFocus(nearestMm = 120f, view = 1.3f)

        assertEquals(1f, codeZoom(lens, CODE_WINDOW_MAX, 810.dp, 1080.dp))
    }

    @Test
    fun `камера о резкости не знает - приближения нет`() {
        assertEquals(1f, codeZoom(null, 354.dp, 402.dp, 874.dp))
    }

    @Test
    fun `странные числа камеры не уводят картинку в лупу`() {
        assertEquals(3f, codeZoom(CloseFocus(nearestMm = 2_000f, view = 1.48f), 354.dp, 402.dp, 874.dp))
    }

    @Test
    fun `нулевое поле зрения и неизвестное расстояние - объектива нет`() {
        assertEquals(null, closeFocus(nearestMm = -1f, view = 1.48f))
        assertEquals(null, closeFocus(nearestMm = 0f, view = 1.48f))
        assertEquals(null, closeFocus(nearestMm = 240f, view = 0f))
        assertEquals(null, closeFocus(nearestMm = 240f, view = Float.NaN))
        assertEquals(240f, closeFocus(nearestMm = 240f, view = 1.48f)?.nearestMm)
    }
}
