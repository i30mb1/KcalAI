package n7.kcalai.feature.diary

import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.FoodRef
import n7.kcalai.model.Mascot
import n7.kcalai.model.Nutriments
import n7.kcalai.resolver.ResolvedItem
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

/**
 * Подпись над рядом подсказок называет то, что произошло, а не что-то похожее.
 * Кнопка у строки ввода: набрано что-то — «отправить», пусто — сканер.
 */
class ComposerTest {

    private fun scanned(source: EntrySource, guessed: Boolean) = ResolvedItem(
        sourceText = "Сыр",
        candidate = null,
        grams = 100,
        confidence = 1f,
        source = source,
        gramsGuessed = guessed,
    )

    @Test
    fun `найденное по коду так и подписано`() {
        assertEquals("найдено по коду · допиши вес", scannedCaption(scanned(EntrySource.BARCODE, guessed = true)))
        assertEquals("найдено по коду", scannedCaption(scanned(EntrySource.BARCODE, guessed = false)))
    }

    /**
     * Продукт, только что заведённый с этикетки, по коду не находили — его
     * сохранили. «Найдено по коду» над ним путало: кода у развесного нет вовсе.
     */
    @Test
    fun `заведённый с этикетки продукт найденным по коду не называется`() {
        assertEquals("продукт сохранён · допиши вес", scannedCaption(scanned(EntrySource.MANUAL, guessed = true)))
        assertEquals("продукт сохранён", scannedCaption(scanned(EntrySource.MANUAL, guessed = false)))
    }

    /** Похожий из справочника по названию с пачки — не найденный по коду и не сохранённый. */
    @Test
    fun `похожий по названию с пачки так и подписан`() {
        assertEquals(
            "похоже по названию с пачки · допиши вес",
            scannedCaption(scanned(EntrySource.VISION, guessed = true)),
        )
    }

    /** Кнопка зависит только от строки: человек не должен гадать, почему она сейчас такая. */
    @Test
    fun `что-то набрано — кнопка отправляет`() {
        assertEquals(ComposerAction.RECORD, composerAction("г"))
        assertEquals(ComposerAction.RECORD, composerAction("гречка 200"))
        assertEquals(ComposerAction.RECORD, composerAction("72 кг"))
        assertEquals(ComposerAction.RECORD, composerAction("200"))
    }

    @Test
    fun `пустая строка — кнопка сканирует`() {
        assertEquals(ComposerAction.SCAN, composerAction(""))
        assertEquals(ComposerAction.SCAN, composerAction("   "))
    }

    /**
     * «Обычно в это время» — только когда человек собрался писать: тапнул в строку.
     * Без этого ряд висел над пустым полем постоянно и закрывал ленту.
     */
    @Test
    fun `подсказки «обычно» видны только пока строка ввода в фокусе`() {
        val predictions = ComposerRow.Predictions(listOf(oat))

        assertEquals(ComposerRow.None, visibleRow(predictions, inputFocused = false, inputBlank = true))
        assertEquals(predictions, visibleRow(predictions, inputFocused = true, inputBlank = true))
        assertEquals(ComposerRow.Weight(82_400), visibleRow(ComposerRow.Weight(82_400), inputFocused = false, inputBlank = false))
    }

    /** Персонаж не стоит на чипсе, которого не видно. */
    @Test
    fun `на скрытых подсказках персонажа нет`() {
        val predictions = ComposerRow.Predictions(listOf(oat))

        assertEquals(null, chipOwner(visibleRow(predictions, inputFocused = false, inputBlank = true)))
        assertEquals(Mascot.GRAIN, chipOwner(visibleRow(predictions, inputFocused = true, inputBlank = true)))
    }

    private val oat = FoodCandidate(
        ref = FoodRef.Generic(8),
        displayName = "Овсянка",
        nutriments = Nutriments(kcal100 = 352, prot100 = 1230, fat100 = 620, carb100 = 6180),
        servingG = 60,
    )

    /**
     * У новичка «обычно в это время» взять неоткуда: тапнул в строку — и над клавиатурой пустая полоса.
     * В ней встают примеры: видно, как писать, и тап подставляет пример в строку.
     */
    @Test
    fun `пустая строка в фокусе без привычек — примеры как писать`() {
        assertEquals(ComposerRow.Examples, visibleRow(ComposerRow.None, inputFocused = true, inputBlank = true))
        // Набрал своё и ничего не нашлось — примеры уже не к месту.
        assertEquals(ComposerRow.None, visibleRow(ComposerRow.None, inputFocused = true, inputBlank = false))
        // Не собирался писать — ряд не висит над лентой.
        assertEquals(ComposerRow.None, visibleRow(ComposerRow.None, inputFocused = false, inputBlank = true))
    }

    /** Примеры — подсказка, а не еда: своего персонажа у них нет, и каждый пример разбирается поиском. */
    @Test
    fun `примеры без персонажа и с весом или числом штук`() {
        assertEquals(null, chipOwner(ComposerRow.Examples))
        assertTrue(INPUT_EXAMPLES.size >= 2)
        assertTrue(INPUT_EXAMPLES.any { example -> example.any(Char::isDigit) }, "хотя бы один пример — с числом")
    }
}
