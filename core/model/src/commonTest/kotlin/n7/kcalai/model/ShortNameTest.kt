package n7.kcalai.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Короткое имя для ленты: длинное название товара не растягивает чипс на две строки.
 *
 * Главное — не спутать человека: записал «кешью жареный», а в ленте «кешью» — подумает, что
 * программа ошиблась. Поэтому убирается только упаковочный шум — вес и объём упаковки,
 * кавычки, ГОСТ. Слова о самой еде, жирность и бренд остаются: лучше не сократить, чем
 * сократить неправильно.
 */
class ShortNameTest {

    @Test
    fun `влезающее в строку не трогается`() {
        assertNull(shortNameOf("Кешью жареный"))
        assertNull(shortNameOf("Гречка отварная 150 г"))
    }

    @Test
    fun `вес упаковки уходит, слова о еде остаются`() {
        assertEquals("Кешью жареный солёный Global Village", shortNameOf("Кешью жареный солёный Global Village 150 г"))
        assertEquals(
            "Йогурт питьевой Активиа 2,4% клубника-земляника",
            shortNameOf("Йогурт питьевой Активиа 2,4% клубника-земляника 870 г"),
        )
    }

    @Test
    fun `объём, кавычки и упаковка из нескольких штук`() {
        assertEquals(
            "Молоко Простоквашино ультрапастеризованное 3,2%",
            shortNameOf("Молоко «Простоквашино» ультрапастеризованное 3,2% 0,95 л"),
        )
        assertEquals("Йогурт греческий 2% черника Савушкин продукт", shortNameOf("Йогурт греческий 2% черника 4х100 г Савушкин продукт"))
        assertEquals("Сок яблочный осветлённый Добрый для детей", shortNameOf("Сок яблочный осветлённый Добрый 200мл для детей"))
        // Товары из Open Food Facts — с латинскими единицами.
        assertEquals("Nutella hazelnut spread with cocoa", shortNameOf("Nutella hazelnut spread with cocoa 350g"))
        assertEquals("Coca-Cola Zero без сахара в бутылке", shortNameOf("Coca-Cola Zero без сахара 0,5 l в бутылке"))
    }

    @Test
    fun `ГОСТ уходит вместе с номером, запятая за ним не повисает`() {
        assertEquals("Сгущённое молоко цельное с сахаром", shortNameOf("Сгущённое молоко цельное с сахаром ГОСТ 31688-2012, 380 г"))
    }

    @Test
    fun `убирать нечего — длинное остаётся как есть`() {
        assertNull(shortNameOf("Салат из свежих овощей с оливковым маслом"))
        // Число без единицы — часть названия, а не упаковка.
        assertNull(shortNameOf("Хлеб 7 злаков нарезной в упаковке большой"))
    }

    @Test
    fun `в ленте — своё имя, иначе сокращённое, а названное человеком — как он назвал`() {
        val long = "Кешью жареный солёный Global Village 150 г"
        assertEquals("Орехи к чаю", feedName(long, shortName = "Орехи к чаю", foodRef = "barcode:4600000000000"))
        assertEquals("Кешью жареный солёный Global Village", feedName(long, shortName = null, foodRef = "barcode:4600000000000"))
        assertEquals("Кешью жареный солёный Global Village", feedName(long, shortName = " ", foodRef = null))
        // Свой продукт человек назвал сам — даже длинное имя не режем.
        assertEquals(long, feedName(long, shortName = null, foodRef = "user:5"))
    }

    /** Поле короткого имени при заведении продукта: только у длинного названия, пока не трогали — предложенное. */
    @Test
    fun `короткое имя к сохранению — вписанное, иначе предложенное, у короткого названия — нет`() {
        val long = "Сгущённое молоко цельное с сахаром ГОСТ 31688-2012, 380 г"
        assertEquals(false, needsShortName("Кешью жареный"))
        assertEquals(true, needsShortName(long))
        assertEquals("Сгущённое молоко цельное", shortNameShown(long, typed = null))
        assertEquals("Сгущённое молоко цельное", shortNameToSave(long, typed = null))
        assertEquals("Сгущёнка", shortNameToSave(long, typed = " Сгущёнка "))
        assertNull(shortNameToSave(long, typed = " "))
        assertNull(shortNameToSave("Кешью жареный", typed = "Кешью"))
    }

    /**
     * Подсказка в поле смелее ленты: человек её видит и поправит. Хвосты «со вкусом…», «с сахаром»
     * отрезаются, пока имя не влезет в строку, а Каждое Слово С Большой — как в предложении.
     */
    @Test
    fun `подсказка короткого имени влезает в строку`() {
        assertEquals("Высокобелковый коктейль", suggestShortName("Высокобелковый Коктейль Со Вкусом Липы И Мелиссы"))
        assertEquals("Салат из свежих овощей", suggestShortName("Салат из свежих овощей с оливковым маслом"))
        assertEquals("Йогурт питьевой Активиа 2,4%", suggestShortName("Йогурт питьевой Активиа 2,4% клубника-земляника 870 г"))
        // Шума убрать хватило — дальше не режем.
        assertEquals("Кешью жареный солёный", suggestShortName("Кешью жареный солёный 150 г, ГОСТ 1234-89"))
        assertNull(suggestShortName("Кешью жареный"))
        // Товары Open Food Facts — по-английски.
        assertEquals("Protein shake", suggestShortName("Protein Shake With Linden And Melissa Flavour 330ml"))
        SHORT_NAME_MAX.let { max -> assertEquals(true, suggestShortName("Хлеб 7 злаков нарезной в упаковке большой")!!.length <= max) }
    }


    /**
     * Лента берёт первый вариант, что влез в строку на этом экране: на широком — полное название, на узком
     * или с крупным шрифтом — короче. Короче двух слов не режем: «Кешью» без «жареный» — уже другая еда.
     */
    @Test
    fun `варианты названия — от полного к короткому, не короче двух слов`() {
        assertEquals(
            listOf(
                "Напиток Чайный Коктейль Со Вкусом Липы И Мелиссы",
                "Напиток чайный коктейль со вкусом липы и мелиссы",
                "Напиток чайный коктейль",
                "Напиток чайный",
            ),
            nameVariants("Напиток Чайный Коктейль Со Вкусом Липы И Мелиссы", shortName = null, foodRef = "barcode:4600000000000"),
        )
        assertEquals(
            listOf("Овсяные хлопья сухие (геркулес)", "Овсяные хлопья сухие", "Овсяные хлопья"),
            nameVariants("Овсяные хлопья сухие (геркулес)", shortName = null, foodRef = "generic:8"),
        )
        assertEquals(listOf("Гречка отварная"), nameVariants("Гречка отварная", shortName = null, foodRef = "generic:1"))
    }

    /** Своё имя и свой продукт человек назвал сам: их не режем — не влезло, многоточие. */
    @Test
    fun `своё имя и свой продукт — один вариант`() {
        assertEquals(listOf("Орехи к чаю"), nameVariants("Кешью жареный солёный Global Village", shortName = "Орехи к чаю", foodRef = "barcode:1"))
        assertEquals(listOf("Бабушкин пирог с капустой и яйцом"), nameVariants("Бабушкин пирог с капустой и яйцом", shortName = null, foodRef = "user:5"))
    }
}
