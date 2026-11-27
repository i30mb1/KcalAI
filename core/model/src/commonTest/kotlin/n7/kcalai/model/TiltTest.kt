package n7.kcalai.model

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Наклон для блика на плёнке блюда: от того, как телефон держат обычно, а не от «лежит ровно». */
class TiltTest {

    /** Показания каждые 16 мс, как у датчика с частотой экрана. */
    private fun TiltFilter.hold(x: Float, y: Float, fromMs: Long, forMs: Long): Tilt {
        var last = Tilt.FLAT
        var t = fromMs
        while (t <= fromMs + forMs) {
            last = onSample(x, y, t)
            t += 16
        }
        return last
    }

    @Test
    fun `как держат телефон — это ноль`() {
        val filter = TiltFilter()
        // Телефон в руке почти вертикально: сила тяжести в основном по y.
        assertEquals(Tilt.FLAT, filter.onSample(0.5f, 7.5f, 0))
        val still = filter.hold(0.5f, 7.5f, 16, 2_000)
        assertTrue(abs(still.x) < 0.01f && abs(still.y) < 0.01f, "$still")
    }

    @Test
    fun `наклонили — блик уезжает сразу, и в ту сторону`() {
        val filter = TiltFilter()
        filter.hold(0f, 7f, 0, 1_000)

        val tilted = filter.hold(2.5f, 7f, 1_016, 200)

        assertTrue(tilted.x > 0.5f, "$tilted")
        assertTrue(abs(tilted.y) < 0.05f, "$tilted")
        val back = filter.hold(-2.5f, 7f, 1_232, 300)
        assertTrue(back.x < -0.5f, "$back")
    }

    @Test
    fun `сильный наклон упирается в край`() {
        val filter = TiltFilter()
        filter.hold(0f, 7f, 0, 500)

        val far = filter.hold(9f, 7f, 516, 150)

        assertEquals(1f, far.x)
    }

    /** Держат по-новому — через пару секунд это и есть новое «ровно», и блик возвращается на место. */
    @Test
    fun `новое положение со временем становится нулём`() {
        val filter = TiltFilter()
        filter.hold(0f, 7f, 0, 500)

        val settled = filter.hold(2.5f, 7f, 516, 10_000)

        assertTrue(abs(settled.x) < 0.05f, "$settled")
    }
}
