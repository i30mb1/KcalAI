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
    fun `наклонили — блик уезжает сразу и в ту сторону`() {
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

    /**
     * Телефон в руке не шевелят — блик стоит, и наклон не меняется: каждое новое значение — кадр на экране,
     * а датчик шумит постоянно. Дрожь датчика в сотые доли м/с² наклоном не считается.
     */
    @Test
    fun `неподвижный телефон с шумом датчика — наклон не меняется`() {
        val filter = TiltFilter()
        filter.hold(0.5f, 7.5f, 0, 3_000)

        val seen = mutableSetOf<Tilt>()
        var t = 3_016L
        repeat(300) { i ->
            val noise = if (i % 2 == 0) 0.03f else -0.03f
            seen += filter.onSample(0.5f + noise, 7.5f - noise, t)
            t += 16
        }

        assertEquals(1, seen.size, "$seen")
    }

    /** Медленно ведут телефон — блик едет плавно, мелкими шагами, а не прыгает. */
    @Test
    fun `плавный наклон — блик едет мелкими шагами`() {
        val filter = TiltFilter()
        filter.hold(0f, 7f, 0, 1_000)

        var t = 1_016L
        var last = Tilt.FLAT
        var steps = 0
        repeat(30) { i ->
            val next = filter.onSample(i * 0.05f, 7f, t)
            if (next != last) {
                assertTrue(abs(next.x - last.x) < 0.1f, "$last -> $next")
                steps++
            }
            last = next
            t += 16
        }

        assertTrue(steps >= 5, "блик едет: $steps")
    }

    /**
     * Датчик меряет в осях корпуса, а блик рисуется в осях экрана. Планшет лежит боком — без поправки
     * блик ехал бы назад или поперёк наклона.
     */
    @Test
    fun `наклон вправо по экрану — вправо и блик как бы ни повернули планшет`() {
        // Одно и то же в осях экрана: планшет держат почти вертикально и наклоняют вправо.
        fun tilted(turn: ScreenTurn, toDevice: (Float, Float) -> Pair<Float, Float>): Tilt {
            val filter = TiltFilter()
            var last = Tilt.FLAT
            var t = 0L
            while (t <= 1_200) {
                val (x, y) = toDevice(if (t <= 1_000) 0f else 2.5f, 7f)
                last = filter.onSample(x, y, t, turn)
                t += 16
            }
            return last
        }

        val upright = tilted(ScreenTurn.UPRIGHT) { x, y -> x to y }

        assertTrue(upright.x > 0.5f, "$upright")
        assertEquals(upright, tilted(ScreenTurn.UPSIDE_DOWN) { x, y -> -x to -y })
        assertEquals(upright, tilted(ScreenTurn.TOP_LEFT) { x, y -> y to -x })
        assertEquals(upright, tilted(ScreenTurn.TOP_RIGHT) { x, y -> -y to x })
    }
}
