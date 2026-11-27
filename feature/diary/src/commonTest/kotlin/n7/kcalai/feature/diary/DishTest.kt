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

        vm.onSaveDishParts(dish, "Гречка с курицей", grams = listOf(200, 100))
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
        backgroundScope.launch { vm.dishIds.collect {} }
        assertEquals(emptySet(), vm.dishIds.value)

        vm.onSaveDish(listOf(buckwheat, chicken), "Гречка с курицей")
        advanceUntilIdle()

        assertEquals(1, vm.dishIds.value.size)
    }

    @Test
    fun `«Раскрыть» снимает плёнку, потом на месте блюда встают продукты`() = runTest(dispatcher) {
        val buckwheat = harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, minutesAgo = 20)
        val chicken = harness.addEntry("Куриная грудка", grams = 150, meal = MealType.LUNCH, minutesAgo = 19, kcal100 = 165)
        val vm = screen()
        backgroundScope.launch { vm.unsealing.collect {} }
        vm.onSaveDish(listOf(buckwheat, chicken), "Гречка с курицей")
        advanceUntilIdle()
        val dish = harness.diaryDao.day(harness.today).single()
        vm.onEditEntry(dish)
        advanceUntilIdle()

        vm.onUnfoldDish(dish)
        runCurrent()

        assertEquals(Overlay.None, vm.state.value.overlay)
        assertEquals(dish.id, vm.unsealing.value)
        assertEquals(1, harness.diaryDao.day(harness.today).size, "пока плёнка снимается, блюдо на месте")

        advanceUntilIdle()

        assertNull(vm.unsealing.value)
        assertEquals(listOf("Гречка", "Куриная грудка"), harness.diaryDao.day(harness.today).map { it.displayName })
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
