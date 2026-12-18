package n7.kcalai.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WeightsTest {

    @Test
    fun `в строке ровно название — без оглядки на регистр и пробелы по краям`() {
        assertTrue(lineIsName("Рыба", "рыба "))
        assertTrue(lineIsName("Рыба", "Рыба"))
        assertFalse(lineIsName("Рыба", "ры"))
        assertFalse(lineIsName("Рыба", "рыба 150"))
        assertFalse(lineIsName("Рыба копчёная", "рыба"))
    }

    @Test
    fun `сотые грамма показываются с одной десятой`() {
        assertEquals("4,6", formatCentigrams(460))
        assertEquals("12", formatCentigrams(1200))
        assertEquals("0,5", formatCentigrams(55))
    }

    @Test
    fun `граммы после килограмма переходят в килограммы`() {
        assertEquals("200 г", formatGrams(200))
        assertEquals("1 кг", formatGrams(1000))
        assertEquals("1,2 кг", formatGrams(1250))
    }

    @Test
    fun `клетчатка целыми граммами неполная — «не меньше» неизвестная — нигде`() {
        assertEquals("8", formatFiber(FiberTotal(cg = 810, unknown = 0)))
        assertEquals("≥8", formatFiber(FiberTotal(cg = 810, unknown = 1)))
        // Плитка порции — с десятыми, как макросы рядом, и неизвестная не прячется.
        assertEquals("8,1", portionFiber(FiberTotal(cg = 810, unknown = 0)))
        assertEquals("≥8,1", portionFiber(FiberTotal(cg = 810, unknown = 1)))
        assertEquals("–", portionFiber(FiberTotal(cg = 0, unknown = 1)))
        assertEquals("0", formatFiber(FiberTotal(cg = 0, unknown = 0)))
        assertEquals(null, formatFiber(FiberTotal(cg = 0, unknown = 2)))
    }

    /** Граммы, как их набирают в форме: «6,5» и «6.5» одинаково; пустое и отрицательное — не число. */
    @Test
    fun `граммы из набранного — в сотые`() {
        assertEquals(650, parseCentigrams("6,5"))
        assertEquals(650, parseCentigrams("6.5"))
        assertEquals(1_234, parseCentigrams(" 12,34 "))
        assertEquals(0, parseCentigrams("0"))
        assertNull(parseCentigrams(""))
        assertNull(parseCentigrams("-1"))
        assertNull(parseCentigrams("шесть"))
    }

    /** Вес, дописанный к названию в строке: «Рыба 150», «Рыба 150 г». Цифры в самом названии — не вес. */
    @Test
    fun `вес дописанный к названию`() {
        assertEquals(150, gramsTypedAfter("Рыба", "Рыба 150"))
        assertEquals(150, gramsTypedAfter("Рыба", "Рыба 150 г"))
        assertEquals(330, gramsTypedAfter("Кола 0,5", "Кола 0,5 330мл"))
        assertEquals(null, gramsTypedAfter("Кола 0,5", "Кола 0,5 "))
        assertEquals(null, gramsTypedAfter("Рыба", "Рыба "))
        assertEquals(null, gramsTypedAfter("Рыба", "Рыба 0"))
    }

    /** Вес уже подставлен: догадка видна по «~», а просить его дописать — значит говорить, что его нет. */
    @Test
    fun `угаданный вес на чипсе помечен а названный — нет`() {
        assertEquals("· ~100 г", chipGrams(100, guessed = true))
        assertEquals("· 100 г", chipGrams(100, guessed = false))
    }
}
