package n7.kcalai.resolver

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Несколько продуктов одной строкой — и блюда, в названии которых есть «и». */
class ListPartsTest {

    private fun names(text: String) = listParts(text)?.map { it.name }

    @Test
    fun `запятая, плюс и новая строка перечисляют`() {
        assertEquals(listOf("гречка", "курица", "салат"), names("гречка 200, курица 150, салат"))
        assertEquals(listOf("гречка", "курица"), names("гречка + курица"))
        assertEquals(listOf("кофе", "сырок"), names("кофе плюс сырок"))
        assertEquals(listOf("чай", "хлеб"), names("чай; хлеб"))
        assertEquals(listOf("чай", "хлеб"), names("чай\nхлеб"))
    }

    @Test
    fun `«и» перечисляет, только когда у каждой части свой вес`() {
        assertEquals(listOf("гречка", "курица"), names("гречка 200 и курица 150"))
        assertNull(listParts("хлеб с маслом и сыром"))
        assertNull(listParts("гречка и курица"))
    }

    @Test
    fun `одно блюдо — не перечень`() {
        assertNull(listParts("гречка 200"))
        assertNull(listParts("1,5 стакана молока"))
        assertNull(listParts("гречка, 200"))
        assertNull(listParts("гречка,"))
    }
}
