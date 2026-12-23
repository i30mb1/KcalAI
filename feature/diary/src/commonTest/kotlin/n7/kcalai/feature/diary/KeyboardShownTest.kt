package n7.kcalai.feature.diary

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

    /** Сколько раз снят курсор, пока клавиатура приехала и уехала. */
    private suspend fun cursorDrops(physical: Boolean): Int {
        var drops = 0
        watchKeyboard(flowOf(0, 400, 900, 300, 0), { physical }, onShown = {}, onDismissed = { drops++ })
        return drops
    }

    @Test
    fun `клавиатуру убрали — курсор уходит с ней`() = runTest {
        assertEquals(1, cursorDrops(physical = false))
    }

    /** iPad прячет экранную клавиатуру с первой буквой на физической: курсор уходил, и слово обрывалось на середине. */
    @Test
    fun `экранная ушла а печатают на физической — курсор на месте`() = runTest {
        assertEquals(0, cursorDrops(physical = true))
    }

    @Test
    fun `записывать нечего — ✓ прячет экранную клавиатуру`() {
        assertTrue(submitHidesKeyboard(recorded = false, physical = false))
        assertFalse(submitHidesKeyboard(recorded = true, physical = false), "следующее блюдо набирают сразу")
    }

    /** Вместе с экранной отобрали бы и ввод: курсор мигает, а буквы с физической не идут. */
    @Test
    fun `Enter на физической клавиатуре ввод не отбирает`() {
        assertFalse(submitHidesKeyboard(recorded = false, physical = true))
    }
}
