package n7.kcalai.feature.diary

import kotlinx.coroutines.test.advanceTimeBy
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.MascotMessageEntity
import n7.kcalai.database.Delivery
import n7.kcalai.mascot.MascotQuestion
import n7.kcalai.model.EntrySource
import n7.kcalai.model.MealType

/** «Обед как вчера?» — «да» переносит вчерашние записи приёма в сегодня. */
@OptIn(ExperimentalCoroutinesApi::class)
class RepeatMealTest {

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun ate(name: String, grams: Int, day: Long, meal: MealType = MealType.LUNCH) {
        harness.diaryDao.insert(
            DiaryEntryEntity(
                dateEpochDay = day, meal = meal, foodRef = null, displayName = name, grams = grams, kcal100 = 110,
                prot100 = 400, fat100 = 100, carb100 = 2_000, source = EntrySource.TEXT,
                createdAt = (harness.clock.now() - 1.days).toEpochMilliseconds(),
            ),
        )
    }

    private fun asked() = harness.mascotDao.messages.value.any { it.topic == MascotQuestion.REPEAT.topic }

    /** Открыл приложение, чтобы записать еду, — Яйцо не перебивает вопросом в ту же секунду. */
    @Test
    fun `«как вчера» — не сразу при открытии а когда человек ничего не делает`() = runTest(dispatcher) {
        ate("Овсянка", 250, harness.today - 1, MealType.BREAKFAST)
        ate("Кофе", 200, harness.today - 1, MealType.BREAKFAST)
        val vm = harness.viewModel(dispatcher)
        vm.state.launchIn(backgroundScope)

        vm.onResume()
        advanceTimeBy(REPEAT_OFFER_DELAY_MS / 2)
        assertFalse(asked(), "сразу при открытии не спрашивают")

        advanceUntilIdle()
        assertTrue(asked(), "постоял без дела — спросили")
    }

    @Test
    fun `начал писать — «как вчера» не спрашивают`() = runTest(dispatcher) {
        ate("Овсянка", 250, harness.today - 1, MealType.BREAKFAST)
        ate("Кофе", 200, harness.today - 1, MealType.BREAKFAST)
        val vm = harness.viewModel(dispatcher)
        vm.state.launchIn(backgroundScope)

        vm.onResume()
        advanceTimeBy(1_000)
        vm.onInputChange("протеин")
        advanceUntilIdle()

        assertFalse(asked())
    }

    @Test
    fun `«да» записывает вчерашний приём в сегодня а «нет» ничего`() = runTest(dispatcher) {
        val today = harness.today
        ate("Гречка", 200, today - 1)
        ate("Кефир", 250, today - 1)
        harness.mascotDao.insert(
            MascotMessageEntity(
                mascot = MascotQuestion.REPEAT.mascot, topic = MascotQuestion.REPEAT.topic, text = "Обед как вчера?",
                lineIds = MealType.LUNCH.name, delivery = Delivery.FEED, dateEpochDay = today,
                createdAt = harness.clock.now().toEpochMilliseconds(),
            ),
        )
        val vm = harness.viewModel(dispatcher)
        vm.state.launchIn(backgroundScope)
        advanceUntilIdle()

        vm.onAnswerRepeat(yes = true)
        advanceUntilIdle()
        vm.onAnswerRepeat(yes = true)
        advanceUntilIdle()

        val copied = harness.diaryDao.entriesOn(today)
        assertEquals(listOf("Гречка" to 200, "Кефир" to 250), copied.map { it.displayName to it.grams })
        assertEquals(listOf(MealType.LUNCH, MealType.LUNCH), copied.map { it.meal })
        assertEquals(2, harness.diaryDao.entriesOn(today - 1).size, "вчерашнее на месте")
    }
}
