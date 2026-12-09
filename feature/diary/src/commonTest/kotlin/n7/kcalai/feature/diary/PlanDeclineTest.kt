package n7.kcalai.feature.diary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.model.MealType

/**
 * «На ужин остаётся… из твоего обычного подходит» — подсказку можно не хотеть.
 * «Не предлагай» гасит её на месяц; в переписке она остаётся с этим ответом.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanDeclineTest {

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

    /** Обычный плов три дня подряд и немного съеденного сегодня — остатку есть чем закрыться. */
    private suspend fun usualDay() {
        harness.goalDao.upsert(DailyGoalEntity(harness.today - 100, kcal = 2_000, prot = 0, fat = 0, carb = 0))
        repeat(3) { harness.addEntry("Плов", grams = 1_500, meal = MealType.LUNCH, daysAgo = it + 1) }
        harness.addEntry("Плов", grams = 300, meal = MealType.BREAKFAST)
    }

    private val DiaryViewModel.plans get() = state.value.feed.filterIsInstance<FeedItem.Remaining>()

    @Test
    fun `от подсказки остатка отказываются — она остаётся с ответом и молчит месяц`() = runTest(dispatcher) {
        usualDay()
        val vm = screen()
        val plan = vm.plans.single()
        assertFalse(plan.declined)

        vm.onDeclinePlan(plan)
        advanceUntilIdle()
        assertTrue(vm.plans.single().declined, "лента — переписка: ответ остаётся")

        assertTrue(screen().plans.isEmpty(), "и после перезапуска не предлагает")

        harness.clock.instant += 29.days
        usualDay()
        assertTrue(screen().plans.isEmpty(), "через 29 дней ещё молчит")

        harness.clock.instant += 1.days
        usualDay()
        assertFalse(screen().plans.single().declined, "через месяц предлагает снова")
    }

    @Test
    fun `вариант из отказанной подсказки тапом не записывается`() = runTest(dispatcher) {
        usualDay()
        val vm = screen()
        vm.onDeclinePlan(vm.plans.single())
        advanceUntilIdle()
        val declined = vm.plans.single()
        val before = harness.diaryDao.day(harness.today).size

        vm.onPickPlan(declined, declined.plan.options.first())
        advanceUntilIdle()

        assertEquals(before, harness.diaryDao.day(harness.today).size)
    }

    @Test
    fun `отказ повторным тапом не повторяется`() = runTest(dispatcher) {
        usualDay()
        val vm = screen()
        val plan = vm.plans.single()

        vm.onDeclinePlan(plan)
        vm.onDeclinePlan(plan)
        advanceUntilIdle()

        assertEquals(1, vm.plans.size)
    }
}
