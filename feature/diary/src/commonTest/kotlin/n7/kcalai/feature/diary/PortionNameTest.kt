package n7.kcalai.feature.diary

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.model.EntrySource
import n7.kcalai.model.Mascot
import n7.kcalai.model.MealType

/**
 * Короткое имя в шите порции: заголовок уже с адекватным именем, а Яйцо говорит, что его можно поправить, —
 * пока имя у продукта не своё. Сохранил порцию — имя запомнилось, и Яйцо больше не говорит.
 */
class PortionNameTest {

    private fun entry(name: String, shortName: String? = null, foodRef: String? = "barcode:4600000000000") =
        DiaryEntryEntity(
            dateEpochDay = 0,
            meal = MealType.LUNCH,
            displayName = name,
            grams = 200,
            kcal100 = 60,
            prot100 = 0,
            fat100 = 0,
            carb100 = 0,
            source = EntrySource.BARCODE,
            foodRef = foodRef,
            createdAt = 0,
            shortName = shortName,
        )

    private val cocktail = "Высокобелковый Коктейль Со Вкусом Липы И Мелиссы"

    @Test
    fun `длинное без своего имени — в заголовке подсказка и Яйцо говорит`() {
        val long = entry(cocktail)

        assertEquals("Высокобелковый коктейль", portionTitle(long))
        assertEquals(Mascot.EGG, portionNameSpeech(long)?.mascot)
    }

    @Test
    fun `своё имя — оно в заголовке и Яйцо молчит`() {
        val named = entry(cocktail, shortName = "Протеин")

        assertEquals("Протеин", portionTitle(named))
        assertNull(portionNameSpeech(named))
    }

    @Test
    fun `короткое название — как есть и Яйцо молчит`() {
        val cola = entry("Кола")

        assertEquals("Кола", portionTitle(cola))
        assertNull(portionNameSpeech(cola))
    }

    /** Свой продукт человек назвал сам — даже длинное имя не режем и не советуем. */
    @Test
    fun `свой продукт — его название и Яйцо молчит`() {
        val own = entry(cocktail, foodRef = "user:5")

        assertEquals(cocktail, portionTitle(own))
        assertNull(portionNameSpeech(own))
    }

    /** Неизвестная клетчатка не прячется: прочерк говорит, что карандашом её можно вписать. Нельзя — молчим. */
    @Test
    fun `клетчатка на 100 г видна и когда неизвестна`() {
        val entry = DiaryEntryEntity(
            dateEpochDay = 1, meal = MealType.LUNCH, displayName = "Гречка", grams = 200,
            kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130, source = EntrySource.TEXT, foodRef = null, createdAt = 0,
        )

        assertEquals("на 100 г: 110 ккал", per100Line(entry))
        // Клетчатка — отдельно от строки: её знак — росток, а не буквы «Кл».
        assertEquals("2,8", per100Fiber(entry.copy(fiber100 = 280), editable = true))
        assertEquals("–", per100Fiber(entry, editable = true))
        assertNull(per100Fiber(entry, editable = false))
    }
}
