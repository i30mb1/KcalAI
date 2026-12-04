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

    /** Одна карточка в ряд уже, чем столбиком с веточкой: не влезла — столбик был бы ещё шире. */
    @Test
    fun `одна карточка шире места — в ряд по месту, а не столбиком`() {
        assertEquals(DishCards(inRow = true, widths = listOf(300)), dishCards(listOf(420), room = 300, gap = 6, indent = 28))
    }

    /**
     * Пузырёк прошлого дня меряет ширину по содержимому, и блюдо отвечает, сколько ему нужно: самую узкую из
     * раскладок, где все названия целиком. Иначе пузырёк раздувался под ряд, который потом не влезал.
     */
    @Test
    fun `нужная ширина — у столбика, если он уже ряда`() {
        assertEquals(128, dishCardsWidth(listOf(100, 80), gap = 6, indent = 28))
    }

    @Test
    fun `нужная ширина одной карточки — она сама`() {
        assertEquals(50, dishCardsWidth(listOf(50), gap = 6, indent = 28))
    }

    @Test
    fun `собранному блюду карточкам места не нужно`() {
        assertEquals(0, dishCardsWidth(emptyList(), gap = 6, indent = 28))
    }

    /**
     * Пока пузырёк растёт до нужной ширины, раскладка не перескакивает: при любой ширине от «ряд не влез» до
     * нужной — столбик, и только он.
     */
    @Test
    fun `пока растёт до нужной ширины, раскладка одна`() {
        val natural = listOf(90, 160)
        val need = dishCardsWidth(natural, gap = 6, indent = 28)
        val layouts = (60..need).map { dishCards(natural, room = it, gap = 6, indent = 28).inRow }.toSet()
        assertEquals(setOf(false), layouts)
    }
}
