package n7.kcalai.feature.diary

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.model.Mascot
import n7.kcalai.model.MealType
import n7.kcalai.personal.PersonalRepository
import n7.kcalai.repositories.DiaryRepository

/** Виджет: что на нём написано в разное время дня. Сам рисунок — дело платформы. */
class DayWidgetTest {

    /** 13:00 — обед. */
    private val harness = DiaryHarness(now = "2026-10-31T13:00:00Z")

    private fun widget() = DayWidget(
        diary = DiaryRepository(harness.diaryDao, harness.goalDao, FakeContributionDao(), harness.userFoodDao),
        personal = PersonalRepository(harness.diaryDao, harness.personalDao, harness.bodyMetricDao, harness.goalDao, harness.zone),
        clock = harness.clock,
        zone = { harness.zone },
    )

    private suspend fun goal(kcal: Int) = harness.goalDao.upsert(DailyGoalEntity(harness.today - 10, kcal, 100, 70, 250))

    /** Две гречки на обед в прошлые дни: и обед привычен, и гречка. */
    private suspend fun usualLunch() {
        harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, daysAgo = 2)
        harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, daysAgo = 1)
    }

    @Test
    fun `новичок без цели и записей — числа нет а строка зовёт как в дневнике`() = runTest {
        assertEquals(WidgetState(headline = null, foods = emptyList(), prompt = COMPOSER_PLACEHOLDER, asking = false), widget().state())
    }

    @Test
    fun `обеда ещё нет — остаток и привычное и вопрос`() = runTest {
        goal(2_000)
        usualLunch()

        val state = widget().state()

        assertEquals(Headline(2_000, "осталось", over = false), state.headline)
        assertEquals(listOf("Гречка" to 200), state.foods.map { it.name to it.grams })
        assertEquals("Что на обед?", state.prompt)
        assertTrue(state.asking)
    }

    @Test
    fun `обед записан — вопроса нет и гречка ушла из ряда`() = runTest {
        goal(2_000)
        usualLunch()
        harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, minutesAgo = 5)

        val state = widget().state()

        assertEquals(1_780, state.headline?.number)
        assertTrue(state.foods.isEmpty())
        assertEquals(COMPOSER_PLACEHOLDER, state.prompt)
        assertFalse(state.asking)
    }

    /** Кто не завтракает, тому виджет не задаёт «Что на завтрак?» каждое утро. */
    @Test
    fun `о приёме которого у человека не бывает не спрашивают`() = runTest {
        usualLunch()
        harness.clock.instant = Instant.parse("2026-10-31T08:00:00Z")

        assertFalse(widget().state().asking)
    }

    @Test
    fun `между приёмами не спрашивают`() = runTest {
        usualLunch()
        harness.clock.instant = Instant.parse("2026-10-31T16:30:00Z")

        assertFalse(widget().state().asking)
    }

    @Test
    fun `без цели — съеденное как в шапке`() = runTest {
        harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH)

        assertEquals(Headline(220, "съедено", over = false), widget().state().headline)
    }

    @Test
    fun `после полуночи — новый день и полный остаток`() = runTest {
        goal(2_000)
        harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH)
        harness.clock.instant = Instant.parse("2026-11-01T00:05:00Z")

        assertEquals(2_000, widget().state().headline?.number)
    }

    /** Творог на обед в прошлые дни: белок. */
    private suspend fun usualCurd() {
        for (day in 1..2) {
            harness.addEntry("Творог", grams = 150, meal = MealType.LUNCH, daysAgo = day, prot100 = 1_800, fat100 = 500, carb100 = 300, foodRef = "generic:8")
        }
    }

    private suspend fun of(mascot: Mascot) = widget().state().trio.first { it.mascot == mascot }

    @Test
    fun `трое налиты до своей доли цели`() = runTest {
        goal(2_000)
        harness.addEntry("Гречка", grams = 200, meal = MealType.BREAKFAST, prot100 = 2_500, fat100 = 350, carb100 = 6_250)

        val levels = widget().state().trio.associate { it.mascot to it.level }

        assertEquals(mapOf<Mascot, Float?>(Mascot.EGG to 0.5f, Mascot.BUTTER to 0.1f, Mascot.GRAIN to 0.5f), levels)
    }

    /** Больше полного не нальёшь: перебор виден числом, и укора в персонаже нет. */
    @Test
    fun `съедено больше цели — уровень полный а не выше`() = runTest {
        goal(2_000)
        harness.addEntry("Творог", grams = 1_000, meal = MealType.BREAKFAST, prot100 = 1_800)

        assertEquals(1f, of(Mascot.EGG).level)
    }

    @Test
    fun `без цели уровня нет`() = runTest {
        harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH)

        assertTrue(widget().state().trio.all { it.level == null })
    }

    @Test
    fun `говорит самый голодный из тех кому есть что предложить`() = runTest {
        goal(2_000)
        usualLunch()
        // Белка меньше всего, но привычного белкового на обед нет — говорит Зёрнышко со своей гречкой.
        harness.addEntry("Масло", grams = 50, meal = MealType.BREAKFAST, prot100 = 0, fat100 = 8_000, carb100 = 500, foodRef = "generic:9")

        val state = widget().state()

        assertEquals(Mascot.GRAIN, state.speaker)
        assertEquals("Гречка", of(Mascot.GRAIN).food?.name)
        assertNull(of(Mascot.EGG).food)
    }

    @Test
    fun `каждый предлагает своё`() = runTest {
        goal(2_000)
        usualLunch()
        usualCurd()

        val state = widget().state()

        assertEquals(Mascot.EGG, state.speaker)
        assertEquals("Творог" to 150, of(Mascot.EGG).food?.let { it.name to it.grams })
        assertEquals("Гречка" to 200, of(Mascot.GRAIN).food?.let { it.name to it.grams })
    }

    @Test
    fun `сытый не просит`() = runTest {
        goal(2_000)
        usualCurd()
        harness.addEntry("Индейка", grams = 500, meal = MealType.BREAKFAST, prot100 = 2_500, fat100 = 0, carb100 = 0, foodRef = "generic:10")

        val state = widget().state()

        assertNull(of(Mascot.EGG).food)
        assertTrue(state.speaker != Mascot.EGG)
    }

    @Test
    fun `все сыты — об этом одна реплика`() = runTest {
        goal(2_000)
        harness.addEntry("Обед", grams = 1_000, meal = MealType.LUNCH, prot100 = 1_000, fat100 = 700, carb100 = 2_500)

        val state = widget().state()

        assertEquals("Все сыты!", state.trio.first { it.mascot == state.speaker }.line)
        assertTrue(state.trio.all { it.food == null })
    }

    /** Реплике на виджете — две строки по дюжине букв. */
    @Test
    fun `реплики коротки и у всех свои`() = runTest {
        goal(2_000)
        val hungry = widget().state().trio.map { it.line }
        usualLunch()
        usualCurd()
        val offering = widget().state().trio.map { it.line }

        val lines = (hungry + offering).toSet()
        assertTrue(lines.all { it.isNotBlank() && it.length <= 24 }, lines.toString())
        assertEquals(3, hungry.toSet().size)
    }

    /** Без записей виджет меняется только на границах приёмов и в полночь — тогда его и будят. */
    @Test
    fun `следующая смена — граница приёма или полночь`() {
        fun after(now: String) = nextWidgetChange(Instant.parse(now), harness.zone).toString()

        assertEquals("2026-10-31T16:00:00Z", after("2026-10-31T13:00:00Z"))
        assertEquals("2026-10-31T17:00:00Z", after("2026-10-31T16:00:00Z"))
        assertEquals("2026-11-01T00:00:00Z", after("2026-10-31T22:10:00Z"))
        assertEquals("2026-11-01T05:00:00Z", after("2026-11-01T00:00:00Z"))
    }

    @Test
    fun `вход с виджета переживает дорогу строкой`() {
        listOf(Entrance.Diary, Entrance.Input, Entrance.Scan, Entrance.Food("barcode:4601234567890")).forEach {
            assertEquals(it, parseEntrance(it.encoded))
        }
        assertNull(parseEntrance(null))
        assertNull(parseEntrance("что-то чужое"))
    }
}
