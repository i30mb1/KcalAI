package n7.kcalai.feature.diary

import kotlin.test.Test
import kotlin.test.assertEquals

/** Карточки раскрытого блюда — в один ряд под плашкой; длинное ужимается, короткое остаётся целым. */
class CardRowsTest {

    @Test
    fun `влезают — каждая своей ширины`() {
        assertEquals(listOf(listOf(100, 80)), cardRows(listOf(100, 80), room = 300, gap = 6, min = 64))
    }

    @Test
    fun `не влезают — ужимается длинная, короткие целые`() {
        // 288 на троих: 60 и 80 целиком, длинной — остаток.
        assertEquals(listOf(listOf(148, 60, 80)), cardRows(listOf(250, 60, 80), room = 300, gap = 6, min = 64))
    }

    @Test
    fun `все длинные — поровну`() {
        assertEquals(listOf(listOf(96, 96, 96)), cardRows(listOf(200, 150, 180), room = 300, gap = 6, min = 64))
    }

    @Test
    fun `узкими не влезают — второй ряд, ряды поровну`() {
        // Не уже 64: в ряд — до четырёх; пять — это три и два.
        assertEquals(
            listOf(listOf(96, 96, 96), listOf(100, 100)),
            cardRows(List(5) { 100 }, room = 300, gap = 6, min = 64),
        )
    }

    /** Короткая уже порога и так: на неё порог не расходуется, и длинные соседи остаются в ряду. */
    @Test
    fun `короткая карточка не уводит соседей во второй ряд`() {
        // Три по порогу 64 — это 204 из 200, но «Кола» — 50: в ряд влезает 64 + 50 + 64 + 12, а длинным достаётся поровну остаток.
        assertEquals(listOf(listOf(69, 50, 69)), cardRows(listOf(300, 50, 200), room = 200, gap = 6, min = 64))
    }

    @Test
    fun `одна карточка шире места — по месту`() {
        assertEquals(listOf(listOf(300)), cardRows(listOf(420), room = 300, gap = 6, min = 64))
    }
}
