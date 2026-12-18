package n7.kcalai.feature.diary

import kotlin.test.Test
import kotlin.test.assertEquals

/** Ряд подсказок живёт вместе с клавиатурой: выезжает с ней и складывается, пока она уезжает, а не после. */
class KeyboardShownTest {

    private fun steps(vararg heights: Int): List<Boolean> = KeyboardShown().let { keyboard -> heights.map(keyboard::step) }

    @Test
    fun `клавиатура поехала вверх — она уже есть`() {
        assertEquals(listOf(false, true, true, true), steps(0, 20, 400, 900))
    }

    @Test
    fun `клавиатура уезжает — её уже нет задолго до последнего кадра`() {
        assertEquals(listOf(true, true, false, false, false), steps(900, 800, 500, 100, 0))
    }

    @Test
    fun `панель смайликов ниже букв — клавиатура на месте`() {
        assertEquals(listOf(true, true, true), steps(900, 760, 900))
    }

    @Test
    fun `передумал закрывать и клавиатура вернулась`() {
        assertEquals(listOf(true, false, true, true), steps(900, 400, 450, 900))
    }

    @Test
    fun `после закрытия новая клавиатура меряется заново`() {
        assertEquals(listOf(true, false, true, true), steps(900, 0, 100, 300))
    }
}
