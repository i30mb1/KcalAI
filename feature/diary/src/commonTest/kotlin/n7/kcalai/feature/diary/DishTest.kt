package n7.kcalai.feature.diary

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import n7.kcalai.mascot.MascotQuestion
import n7.kcalai.mascot.voice.Topic
import n7.kcalai.model.MealType

/** Пузырёк — своим блюдом: название тапом по цифрам, одна запись вместо набора, состав в правке. */
@OptIn(ExperimentalCoroutinesApi::class)
class DishTest {

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.screen(): DiaryViewModel =
        harness.viewModel(dispatcher).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            advanceUntilIdle()
        }

    @Test
    fun `тап по цифрам пузырька открывает название блюда, у одного продукта — нет`() = runTest(dispatcher) {
        val buckwheat = harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, minutesAgo = 20)
        val chicken = harness.addEntry("Куриная грудка", grams = 150, meal = MealType.LUNCH, minutesAgo = 19, kcal100 = 165)
        val vm = screen()

        vm.onNameDish(listOf(buckwheat))
        advanceUntilIdle()
        assertEquals(Overlay.None, vm.state.value.overlay)

        vm.onNameDish(listOf(buckwheat, chicken))
        advanceUntilIdle()
        assertEquals(Overlay.NameDish(listOf(buckwheat, chicken)), vm.state.value.overlay)
    }

    @Test
    fun `сохранённый пузырёк становится одной записью, и Яйцо подтверждает`() = runTest(dispatcher) {
        val buckwheat = harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, minutesAgo = 20)
        val chicken = harness.addEntry("Куриная грудка", grams = 150, meal = MealType.LUNCH, minutesAgo = 19, kcal100 = 165)
        val vm = screen()
        vm.onNameDish(listOf(buckwheat, chicken))

        vm.onSaveDish(listOf(buckwheat, chicken), "Гречка с курицей")
        advanceUntilIdle()

        assertEquals(Overlay.None, vm.state.value.overlay)
        val day = harness.diaryDao.day(harness.today)
        assertEquals(listOf("Гречка с курицей" to 350), day.map { it.displayName to it.grams })
        assertEquals(Topic.DISH_SAVED.name, harness.mascotDao.messages.value.last().topic)
    }

    @Test
    fun `запись блюда открывается с составом`() = runTest(dispatcher) {
        val buckwheat = harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, minutesAgo = 20)
        val chicken = harness.addEntry("Куриная грудка", grams = 150, meal = MealType.LUNCH, minutesAgo = 19, kcal100 = 165)
        val vm = screen()
        vm.onSaveDish(listOf(buckwheat, chicken), "Гречка с курицей")
        advanceUntilIdle()
        val dish = harness.diaryDao.day(harness.today).single()

        vm.onEditEntry(dish)
        advanceUntilIdle()

        val sheet = assertIs<Overlay.EditEntry>(vm.state.value.overlay)
        assertEquals(listOf("Гречка" to 200, "Куриная грудка" to 150), assertNotNull(sheet.dish).parts.map { it.name to it.grams })

        vm.onEditEntry(harness.addEntry("Огурец", grams = 100, meal = MealType.LUNCH, minutesAgo = 5))
        advanceUntilIdle()
        assertNull(assertIs<Overlay.EditEntry>(vm.state.value.overlay).dish, "обычный продукт — без состава")
    }

    @Test
    fun `поправленный состав пересчитывает запись, шит остаётся с ним`() = runTest(dispatcher) {
        val buckwheat = harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, minutesAgo = 20)
        val chicken = harness.addEntry("Куриная грудка", grams = 150, meal = MealType.LUNCH, minutesAgo = 19, kcal100 = 165)
        val vm = screen()
        vm.onSaveDish(listOf(buckwheat, chicken), "Гречка с курицей")
        advanceUntilIdle()
        val dish = harness.diaryDao.day(harness.today).single()
        vm.onEditEntry(dish)
        advanceUntilIdle()

        vm.onSaveDishParts(dish, "Гречка с курицей", grams = listOf(200, 100), foil = n7.kcalai.model.Foil.BAND)
        advanceUntilIdle()

        val sheet = assertIs<Overlay.EditEntry>(vm.state.value.overlay)
        assertEquals(300, sheet.entry.grams)
        assertEquals(listOf(200, 100), sheet.dish?.parts?.map { it.grams })
        assertEquals(300, harness.diaryDao.day(harness.today).single().grams)
    }

    @Test
    fun `блюда известны ленте — их плашки под плёнкой`() = runTest(dispatcher) {
        val buckwheat = harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, minutesAgo = 20)
        val chicken = harness.addEntry("Куриная грудка", grams = 150, meal = MealType.LUNCH, minutesAgo = 19, kcal100 = 165)
        val vm = screen()
        backgroundScope.launch { vm.dishFoils.collect {} }
        assertEquals(emptyMap(), vm.dishFoils.value)

        vm.onSaveDish(listOf(buckwheat, chicken), "Гречка с курицей")
        advanceUntilIdle()

        assertEquals(listOf(n7.kcalai.model.Foil.BAND), vm.dishFoils.value.values.toList())
    }

    /** Фольгу выбирают в правке блюда — плашка в ленте сразу ею. */
    @Test
    fun `фольга из правки блюда — у его плашки в ленте`() = runTest(dispatcher) {
        val vm = screen()
        backgroundScope.launch { vm.dishFoils.collect {} }
        val dish = savedDish(vm)

        vm.onSaveDishParts(dish, "Гречка с курицей", listOf(200, 150), n7.kcalai.model.Foil.STAMP)
        advanceUntilIdle()

        assertEquals(listOf(n7.kcalai.model.Foil.STAMP), vm.dishFoils.value.values.toList())
    }

    private suspend fun TestScope.savedDish(vm: DiaryViewModel): n7.kcalai.database.DiaryEntryEntity {
        val buckwheat = harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, minutesAgo = 20)
        val chicken = harness.addEntry("Куриная грудка", grams = 150, meal = MealType.LUNCH, minutesAgo = 19, kcal100 = 165)
        vm.onSaveDish(listOf(buckwheat, chicken), "Гречка с курицей")
        advanceUntilIdle()
        return harness.diaryDao.day(harness.today).single()
    }

    @Test
    fun `тап по плашке блюда раскрывает его прямо в пузырьке, второй тап собирает`() = runTest(dispatcher) {
        val vm = screen()
        backgroundScope.launch { vm.opened.collect {} }
        val dish = savedDish(vm)

        vm.onDishTap(dish)
        runCurrent()

        val open = assertNotNull(vm.opened.value)
        assertEquals(dish.id, open.entryId)
        assertEquals(listOf("Гречка" to 200, "Куриная грудка" to 150), open.parts.map { it.name to it.grams })
        assertEquals(Overlay.None, vm.state.value.overlay, "шит не открывается — раскрывается сама плашка")

        vm.onDishTap(dish)
        runCurrent()
        assertNull(vm.opened.value)
    }

    @Test
    fun `раскрытое собирается само через пять секунд, пока правят — ждёт`() = runTest(dispatcher) {
        val vm = screen()
        backgroundScope.launch { vm.opened.collect {} }
        val dish = savedDish(vm)
        vm.onDishTap(dish)
        runCurrent()

        vm.onEditPart(dish, index = 1)
        advanceTimeBy(30_000)
        assertNotNull(vm.opened.value, "окно правки открыто — не собирается")
        assertIs<Overlay.EditPart>(vm.state.value.overlay)

        vm.onSavePart(dish, index = 1, grams = 100)
        advanceTimeBy(4_000)
        assertNotNull(vm.opened.value)
        advanceTimeBy(1_500)
        assertNull(vm.opened.value)
    }

    @Test
    fun `поправленный продукт пересчитывает только эту запись, рецепт прежний`() = runTest(dispatcher) {
        val vm = screen()
        backgroundScope.launch { vm.opened.collect {} }
        val dish = savedDish(vm)
        vm.onDishTap(dish)
        runCurrent()

        vm.onSavePart(dish, index = 1, grams = 100)
        runCurrent()

        assertEquals(listOf(200, 100), vm.opened.value?.parts?.map { it.grams })
        val entry = harness.diaryDao.day(harness.today).single()
        assertEquals("Гречка с курицей" to 300, entry.displayName to entry.grams)
        assertEquals(350, harness.userFoodDao.all().single().servingG, "рецепт тот же")
    }

    @Test
    fun `убранный продукт остаётся зачёркнутым, тап возвращает`() = runTest(dispatcher) {
        val vm = screen()
        backgroundScope.launch { vm.opened.collect {} }
        val dish = savedDish(vm)
        vm.onDishTap(dish)
        runCurrent()

        vm.onSavePart(dish, index = 1, grams = 0)
        runCurrent()
        assertEquals(listOf(false, true), vm.opened.value?.parts?.map { it.removed })
        assertEquals(200, harness.diaryDao.day(harness.today).single().grams)

        vm.onTogglePart(harness.diaryDao.day(harness.today).single(), index = 1)
        runCurrent()
        assertEquals(listOf(false, false), vm.opened.value?.parts?.map { it.removed })
        assertEquals(350, harness.diaryDao.day(harness.today).single().grams)
    }

    @Test
    fun `тап по карточке зачёркивает продукт и возвращает, последний не зачёркивается`() = runTest(dispatcher) {
        val vm = screen()
        backgroundScope.launch { vm.opened.collect {} }
        val dish = savedDish(vm)
        vm.onDishTap(dish)
        runCurrent()

        vm.onTogglePart(dish, index = 1)
        runCurrent()
        assertEquals(listOf(false, true), vm.opened.value?.parts?.map { it.removed })
        assertEquals(Overlay.None, vm.state.value.overlay, "окно не открывается — тап только зачёркивает")

        vm.onTogglePart(harness.diaryDao.day(harness.today).single(), index = 0)
        runCurrent()
        assertEquals(listOf(false, true), vm.opened.value?.parts?.map { it.removed }, "последний остаётся")

        vm.onTogglePart(harness.diaryDao.day(harness.today).single(), index = 1)
        runCurrent()
        assertEquals(listOf(false, false), vm.opened.value?.parts?.map { it.removed })
        assertEquals(350, harness.diaryDao.day(harness.today).single().grams)
    }

    @Test
    fun `последний продукт в окне веса не убирается`() = runTest(dispatcher) {
        val vm = screen()
        backgroundScope.launch { vm.opened.collect {} }
        val dish = savedDish(vm)
        vm.onDishTap(dish)
        runCurrent()
        vm.onSavePart(dish, index = 1, grams = 0)
        runCurrent()

        vm.onEditPart(harness.diaryDao.day(harness.today).single(), index = 0)
        runCurrent()

        assertEquals(false, assertIs<Overlay.EditPart>(vm.state.value.overlay).removable)
    }

    @Test
    fun `Яйцо подтверждает только первые два блюда`() = runTest(dispatcher) {
        val vm = screen()
        repeat(3) { i ->
            val a = harness.addEntry("Гречка $i", grams = 200, meal = MealType.LUNCH, minutesAgo = 50 - i * 10)
            val b = harness.addEntry("Курица $i", grams = 150, meal = MealType.LUNCH, minutesAgo = 49 - i * 10)
            vm.onSaveDish(listOf(a, b), "Блюдо $i")
            advanceUntilIdle()
        }

        assertEquals(2, harness.mascotDao.messages.value.count { it.topic == Topic.DISH_SAVED.name })
    }

    @Test
    fun `«Расскажи» про блюда — Яйцо говорит, как завести`() = runTest(dispatcher) {
        harness.mascotDao.insert(harness.message(n7.kcalai.model.Mascot.EGG, MascotQuestion.DISH.text).copy(topic = MascotQuestion.DISH.topic))
        val vm = screen()

        vm.onAnswerDish(true)
        advanceUntilIdle()

        assertEquals(Topic.DISH_HOW.name, harness.mascotDao.messages.value.last().topic)
    }
}
