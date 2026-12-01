package n7.kcalai.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** Чипсы пузырька: строки поровну, и пузырёк не шире, чем нужно. */
class TightFlowTest {

    @Test
    fun `обычный перенос`() {
        val flow = flowLayout(widths = listOf(200, 100), heights = listOf(32, 40), gap = 10, max = 250)

        assertEquals(200, flow.width)
        assertEquals(listOf(0, 0), flow.x)
        assertEquals(listOf(0, 42), flow.y)
    }

    @Test
    fun `чипсы заполняют строку и переносятся`() {
        assertEquals(listOf(0..2, 3..3), flowRows(listOf(100, 100, 100, 100), gap = 10, max = 340))
        assertEquals(emptyList(), flowRows(emptyList(), gap = 10, max = 340))
    }

    /** Четыре чипса — по два в строке, а не три и одинокий под ними с пустотой справа. */
    @Test
    fun `ширина — самая узкая, при которой строк не прибавляется`() {
        assertEquals(210, balancedWidth(listOf(100, 100, 100, 100), gap = 10, max = 340))
    }

    @Test
    fun `в одну строку — ровно по содержимому`() {
        assertEquals(210, balancedWidth(listOf(100, 100), gap = 10, max = 340))
        assertEquals(0, balancedWidth(emptyList(), gap = 10, max = 340))
    }

    @Test
    fun `чипс шире пузырька — не шире пузырька`() {
        assertEquals(340, balancedWidth(listOf(500, 100), gap = 10, max = 340))
    }
}
