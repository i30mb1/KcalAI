package n7.kcalai.webapi

import n7.kcalai.model.Mascot
import n7.kcalai.model.Foil
import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import n7.kcalai.model.NutrimentTotals
import n7.kcalai.model.PageGrace
import n7.kcalai.model.TreadmillSample
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Сообщения между страницей и телефоном: что ушло, то и пришло.
 *
 * Обе стороны собраны из одного кода, но страница в браузере живёт своей жизнью:
 * вкладка, открытая неделю назад, говорит старой версией, а в сокет может
 * постучаться что угодно из той же сети. Поэтому чужое и битое не разбирается вовсе.
 */
class WebMessageTest {

    private val day = WebDay(
        owner = "Женя",
        entries = listOf(
            WebEntry(
                id = 7, name = "Гречка отварная", grams = 200, meal = MealType.LUNCH, kcal = 220, protCg = 840, fatCg = 220, carbCg = 4_260,
                fiberCg = 560, time = "13:05",
            ),
            WebEntry(id = 9, name = "Кефир 1%", grams = 250, meal = MealType.SNACK, kcal = 100, protCg = 750, fatCg = 250, carbCg = 1_000, time = "16:40"),
        ),
        goalKcal = 2_100,
        peers = listOf(WebPeer(name = "Аня", url = "http://192.168.1.7:47800/")),
        goalMacros = WebMacros(prot = 120, fat = 70, carb = 230),
        fiberGoal = 28,
        grace = PageGrace.MIN_15,
        date = 20_781,
        today = 20_782,
        week = listOf(WebDaySummary(date = 20_781, kcal = 320, goalKcal = 2_100, steps = 6_240), WebDaySummary(date = 20_782, kcal = 0, goalKcal = null)),
        walks = listOf(WebWalk(startMinute = 18 * 60 + 20, endMinute = 18 * 60 + 52, distanceM = 2_140, elapsedS = 1_920, steps = 3_242, topSpeedKmh = 4.5)),
        steps = 6_240,
        phoneSteps = 2_998,
        stepsGoal = 8_000,
        heightCm = 182,
        treadmillSeen = true,
        said = listOf(WebSaid(id = 41, mascot = Mascot.GRAIN, text = "Прогулка в копилке: 3 242 шага.", minute = 18 * 60 + 56)),
        live = TreadmillSample(speedKmh = 4.5, distanceM = 2_140, kcal = 90, elapsedS = 1_920),
    )

    @Test
    fun `сообщения страницы доходят до телефона как были`() {
        val sent = listOf(
            ToPhone.Hello(token = null),
            ToPhone.Hello(token = "a1b2"),
            ToPhone.Search(query = "гречка 200"),
            ToPhone.Add(query = "гречка 200", index = 1, grams = 180),
            ToPhone.Add(query = "гречка 200", index = 0, grams = 200, meal = MealType.DINNER),
            ToPhone.Open(day = 20_775),
            ToPhone.SetGoal(prot = 120, fat = 70, carb = 230),
            ToPhone.SetName(name = "Женя"),
            ToPhone.Revoke(browserId = 4),
            ToPhone.SetGrace(PageGrace.FOREVER),
            ToPhone.SetGrams(entryId = 7, grams = 150),
            ToPhone.Rename(entryId = 7, name = "Кешью к чаю"),
            ToPhone.Rename(entryId = 7, name = ""),
            ToPhone.Delete(entryId = 9),
            ToPhone.SaveDish(entryIds = listOf(3, 4), name = "Гречка с курицей"),
            ToPhone.TogglePart(entryId = 11, index = 1),
            ToPhone.Hide(messageId = 41),
            ToPhone.SetSteps(goal = 10_000, heightCm = 182),
            ToPhone.SetSteps(goal = 6_000, heightCm = null),
            ToPhone.Leave,
            ToPhone.Here,
        )

        sent.forEach { message -> assertEquals(message, parseToPhone(encode(message))) }
    }

    @Test
    fun `сообщения телефона доходят до страницы как были`() {
        val sent = listOf(
            ToPage.Pairing(token = "a1b2", code = "4821"),
            ToPage.Denied,
            ToPage.Busy,
            ToPage.Asleep,
            ToPage.Day(day),
            ToPage.Day(day.copy(goalKcal = null, goalMacros = null, peers = emptyList(), entries = emptyList(), week = emptyList(), walks = emptyList(), said = emptyList(), live = null, phoneSteps = null)),
            ToPage.Day(day.copy(browsers = listOf(WebBrowser(id = 4, label = "Chrome на Windows", here = true), WebBrowser(id = 5, label = "Safari на Mac", here = false)))),
            ToPage.Suggestions(
                query = "гречка",
                items = listOf(
                    WebSuggestion(name = "Гречка отварная", grams = 200, kcal = 220, mascot = Mascot.GRAIN),
                    WebSuggestion(name = "Гречка ядрица", grams = 100, kcal = 330, mascot = Mascot.GRAIN, guessed = true),
                ),
            ),
            ToPage.Suggestions("гречка, плюмбус", items = emptyList(), several = true, unknown = listOf("плюмбус")),
        )

        sent.forEach { message -> assertEquals(message, parseToPage(encode(message))) }
    }

    @Test
    fun `итог дня складывается из записей`() {
        assertEquals(320, day.kcal)
        assertEquals(NutrimentTotals(kcal = 320, protCg = 1_590, fatCg = 470, carbCg = 5_260), day.totals())
    }

    /** Чужая версия, мусор и сообщение не той стороны — молча мимо, без падения. */
    @Test
    fun `чужое и битое не разбирается`() {
        assertNull(parseToPhone("не json"))
        assertNull(parseToPhone("""{"v":99,"t":"search","query":"гречка"}"""))
        assertNull(parseToPhone("""{"v":$WEB_VERSION,"t":"нет такого"}"""))
        assertNull(parseToPhone("""{"v":$WEB_VERSION,"t":"add","query":"гречка"}"""), "без номера и граммов добавлять нечего")
        assertNull(parseToPhone(encode(ToPage.Denied)), "сообщение телефона телефону не команда")
        assertNull(parseToPage("[]"))
    }

    /** Имя — подпись в чужой ленте: пустое не меняет ничего, длинное укорачивается. */
    @Test
    fun `имя со страницы — непустое и не длиннее подписи`() {
        assertNull(parseToPhone(encode(ToPhone.SetName("   "))))
        assertEquals(ToPhone.SetName("Женя"), parseToPhone(encode(ToPhone.SetName("  Женя "))))
        assertEquals(WEB_NAME_MAX, (parseToPhone(encode(ToPhone.SetName("я".repeat(200)))) as ToPhone.SetName).name.length)
    }

    /** Цель — те же пределы, что у шита цели: ноль белка и центнер углеводов не сохраняются. */
    @Test
    fun `невозможная цель не разбирается`() {
        assertNull(parseToPhone(encode(ToPhone.SetGoal(prot = 0, fat = 70, carb = 230))))
        assertNull(parseToPhone(encode(ToPhone.SetGoal(prot = 120, fat = 70, carb = 100_000))))
    }

    /** Цель шагов и рост — те же пределы, что в шите шагов на телефоне. */
    @Test
    fun `невозможная цель шагов или рост не разбираются`() {
        assertNull(parseToPhone(encode(ToPhone.SetSteps(goal = 100, heightCm = 182))))
        assertNull(parseToPhone(encode(ToPhone.SetSteps(goal = 10_000, heightCm = 40))))
    }

    /** Своё блюдо приходит на страницу с составом: что зачёркнуто, что нет. */
    @Test
    fun `блюдо доходит до страницы с составом`() {
        val dish = WebEntry(
            id = 11, name = "Гречка с курицей", grams = 200, meal = MealType.DINNER, kcal = 220, protCg = 840, fatCg = 220, carbCg = 4_260,
            time = "19:10", parts = listOf(WebPart("Гречка", 200, removed = false), WebPart("Огурец", 100, removed = true)),
        )
        val sent = ToPage.Day(day.copy(entries = listOf(dish)))

        assertEquals(sent, parseToPage(encode(sent)))
    }

    /** Фольга блюда доходит до страницы: плашка там такая же, как в приложении. */
    @Test
    fun `фольга блюда доходит до страницы`() {
        val dish = WebEntry(
            id = 11, name = "Гречка с курицей", grams = 200, meal = MealType.DINNER, kcal = 220, protCg = 840, fatCg = 220, carbCg = 4_260,
            time = "19:10", parts = listOf(WebPart("Гречка", 200, removed = false)), foil = Foil.SPARKLE,
        )
        val sent = ToPage.Day(day.copy(entries = listOf(dish)))

        assertEquals(sent, parseToPage(encode(sent)))
    }

    /** В ленте — короткое имя, полное — рядом, для панели правки: товар видно целиком. */
    @Test
    fun `короткое имя доходит до страницы вместе с полным`() {
        val yogurt = WebEntry(
            id = 12, name = "Йогурт Активиа 2,4% клубника", full = "Йогурт питьевой Активиа 2,4% клубника 870 г", grams = 290,
            meal = MealType.SNACK, kcal = 232, protCg = 810, fatCg = 700, carbCg = 3_540,
        )
        val sent = ToPage.Day(day.copy(entries = listOf(yogurt)))

        assertEquals(sent, parseToPage(encode(sent)))
    }

    /** Блюдо — из двух продуктов и больше и с названием; иначе сохранять нечего. */
    /** Продукт правят со страницы как в приложении: название и цифры на 100 г, клетчатку телефон не трогает. */
    @Test
    fun `правка продукта доходит до телефона как была`() {
        val sent = ToPhone.Correct(entryId = 7, name = "Гречка ядрица отварная", per100 = Nutriments(kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130))

        assertEquals(sent, parseToPhone(encode(sent)))
    }

    @Test
    fun `невозможный продукт не разбирается`() {
        val buckwheat = Nutriments(kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130)
        assertNull(parseToPhone(encode(ToPhone.Correct(7, "  ", buckwheat))), "без названия")
        assertNull(parseToPhone(encode(ToPhone.Correct(7, "Гречка", buckwheat.copy(kcal100 = 1_000)))), "калорий больше, чем у чистого жира")
        assertNull(parseToPhone(encode(ToPhone.Correct(7, "Гречка", buckwheat.copy(prot100 = 10_001)))), "белка больше 100 г на 100 г")
        assertNull(parseToPhone(encode(ToPhone.Correct(7, "Гречка", buckwheat.copy(fat100 = -1)))))
        assertNull(parseToPhone(encode(ToPhone.Correct(7, "Гречка", Nutriments(500, 6_000, 3_000, 3_000)))), "вместе больше 100 г")
    }

    /** Чтобы править продукт, странице нужны его цифры на 100 г — порция их не восстановит без округления. */
    @Test
    fun `цифры на 100 г доходят до страницы, у блюда их нет`() {
        val pear = WebEntry(
            id = 13, name = "Груша", grams = 180, meal = MealType.SNACK, kcal = 85, protCg = 70, fatCg = 50, carbCg = 1_980,
            per100 = Nutriments(kcal100 = 47, prot100 = 40, fat100 = 30, carb100 = 1_100),
        )
        val sent = ToPage.Day(day.copy(entries = listOf(pear)))

        assertEquals(sent, parseToPage(encode(sent)))
        assertNull(day.entries.first().per100)
    }

    @Test
    fun `блюдо из одного продукта или без названия не разбирается`() {
        assertNull(parseToPhone(encode(ToPhone.SaveDish(entryIds = listOf(3), name = "Гречка"))))
        assertNull(parseToPhone(encode(ToPhone.SaveDish(entryIds = listOf(3, 4), name = "  "))))
    }

    /** Граммы со страницы — от человека, но через сеть: ноль и десять тонн не записываются. */
    @Test
    fun `невозможные граммы не разбираются`() {
        assertNull(parseToPhone(encode(ToPhone.SetGrams(entryId = 7, grams = 0))))
        assertNull(parseToPhone(encode(ToPhone.Add(query = "гречка", index = 0, grams = 10_000_000))))
    }

    /** Короткое имя — подпись в чипсе: длиннее подписи со страницы не приходит. */
    @Test
    fun `слишком длинное короткое имя не разбирается`() {
        assertNull(parseToPhone(encode(ToPhone.Rename(entryId = 7, name = "К".repeat(WEB_NAME_MAX + 1)))))
    }
}
