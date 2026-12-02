package n7.kcalai.feature.diary

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * На пачке клетчатки нет — пустое поле подсказывает справочное «~7,5» серым.
 * Само оно ничего не пишет: число встаёт в поле первым тапом, и его можно поправить.
 */
class FiberGuessTest {

    @Test
    fun `подсказка — граммы справочника под тильдой, без неё — прочерк «неизвестно»`() {
        assertEquals("~7,5", fiberPlaceholder(750))
        assertEquals("~3", fiberPlaceholder(300))
        assertEquals("–", fiberPlaceholder(null))
    }

    @Test
    fun `тап по пустому полю вписывает подсказку, по заполненному — ничего`() {
        assertEquals("7,5", fiberOnTap(value = "", hint = 750))
        assertEquals(null, fiberOnTap(value = "2", hint = 750))
        assertEquals(null, fiberOnTap(value = "", hint = null))
    }
}
