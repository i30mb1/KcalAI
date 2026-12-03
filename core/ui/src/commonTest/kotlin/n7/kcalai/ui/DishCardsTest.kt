package n7.kcalai.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** Карточки раскрытого блюда: целиком влезают — рядом, нет — столбиком, и название не режется до пары букв. */
class DishCardsTest {

    @Test
    fun `влезают целиком — в ряд, каждая своей ширины`() {
        assertEquals(DishCards(inRow = true, widths = listOf(100, 80)), dishCards(listOf(100, 80), room = 300, gap = 6, indent = 28))
    }

    @Test
    fun `не влезают — столбиком, каждая своей ширины, а не ужатые`() {
        assertEquals(
            DishCards(inRow = false, widths = listOf(200, 150, 180)),
            dishCards(listOf(200, 150, 180), room = 300, gap = 6, indent = 28),
        )
    }

    @Test
    fun `в столбике шире места — по месту за отступом веточки`() {
        assertEquals(
            DishCards(inRow = false, widths = listOf(272, 60)),
            dishCards(listOf(420, 60), room = 300, gap = 6, indent = 28),
        )
    }
}
