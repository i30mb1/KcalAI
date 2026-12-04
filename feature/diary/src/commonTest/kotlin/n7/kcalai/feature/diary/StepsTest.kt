package n7.kcalai.feature.diary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import n7.kcalai.database.MascotProfileEntity
import n7.kcalai.mascot.CueKind
import n7.kcalai.model.DEFAULT_STEPS_GOAL
import n7.kcalai.model.MealType
import n7.kcalai.model.heightInput
import n7.kcalai.model.stepsGoalInput
import n7.kcalai.repositories.DaySteps
import n7.kcalai.model.TreadmillSample
import n7.kcalai.model.Walk
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Шаги дня — тихой плашкой в ленте, после записей; тап по ней открывает цель шагов и рост.
 * Нет шагов (телефон не отдаёт, по дорожке не ходили) — нет и плашки.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StepsTest {

    private val SLOW_MS = 5_000L

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness()
    private val counted = MutableStateFlow(DaySteps(phone = 2_010, treadmill = 3_232))
    private val asked = mutableListOf<Long>()
    private val treadmill = MutableStateFlow(false)
    private val live = MutableStateFlow<TreadmillSample?>(null)
    private val walked = MutableStateFlow(listOf(walk(startMinute = 12 * 60 + 6, minutes = 17, meters = 500, steps = 872)))
    private val walksAsked = mutableListOf<Long>()

    private fun walk(startMinute: Int, minutes: Int, meters: Int, steps: Int): Walk {
        val start = (harness.today * 24 * 60 + startMinute) * 60_000L
        return Walk(start, start + minutes * 60_000L, meters, 0, minutes * 60, steps.toDouble(), 3.0)
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun daySteps(day: Long): Flow<DaySteps> {
        asked += day
        return counted
    }

    /** Шаги недели: позавчера 9 000, вчера ни шага, сегодня — как в плашке. */
    private fun weekSteps(today: Long): Flow<List<Pair<Long, Int>>> =
        counted.map { now -> (today - 6..today).map { it to if (it == today) now.total else if (it == today - 2) 9_000 else 0 } }

    private fun TestScope.screen(): DiaryViewModel =
        harness.viewModel(
            dispatcher,
            daySteps = ::daySteps,
            weekSteps = ::weekSteps,
            treadmillSeen = treadmill,
            walks = { day -> walksAsked += day; walked },
            treadmillLive = live,
        ).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            advanceUntilIdle()
        }

    private fun DiaryViewModel.steps(): FeedItem.Steps? = state.value.feed.filterIsInstance<FeedItem.Steps>().singleOrNull()

    @Test
    fun `шаги дня — плашкой после записей, цель по умолчанию`() = runTest(dispatcher) {
        harness.addEntry("Овсянка", grams = 60, meal = MealType.BREAKFAST)
        val vm = screen()

        val feed = vm.state.value.feed
        val shown = vm.steps()
        assertEquals(FeedItem.Steps(steps = 5_242, goal = DEFAULT_STEPS_GOAL), shown)
        assertTrue(feed.indexOf(shown as FeedItem) > feed.indexOfLast { it is FeedItem.Meal }, "плашка — после записей")
        assertEquals(listOf(harness.today), asked.distinct())
    }

    /** Шаги под днями недели — тонкой полоской до цели: видно, как шли дни. */
    @Test
    fun `неделя — шаги по дням и цель для полосок`() = runTest(dispatcher) {
        val vm = screen()

        val state = vm.state.value
        assertEquals(9_000, state.weekSteps[harness.today - 2])
        assertEquals(5_242, state.weekSteps[harness.today])
        assertEquals(DEFAULT_STEPS_GOAL, state.stepsGoal)
    }

    /** Шагомер отвечает не сразу: ни экран, ни переключение дня их не ждут. */
    @Test
    fun `переключение дня не ждёт шагомер и не опрашивает его заново`() = runTest(dispatcher) {
        var weekAsked = 0
        val vm = harness.viewModel(
            dispatcher,
            daySteps = { flow { delay(SLOW_MS); emit(DaySteps(phone = 100, treadmill = 0)) } },
            weekSteps = { today -> flow { weekAsked++; delay(SLOW_MS); emit((today - 6..today).map { it to 100 }) } },
        )
        backgroundScope.launch { vm.state.collect {} }
        advanceTimeBy(100)
        assertTrue(vm.state.value.loaded, "первый экран шагов не ждёт")
        advanceUntilIdle()

        vm.onSelectDay(harness.today - 1)
        advanceTimeBy(100)

        assertEquals(harness.today - 1, vm.state.value.date.toEpochDays(), "день сменился сразу")
        advanceUntilIdle()
        assertEquals(1, weekAsked, "шаги недели от выбранного дня не зависят")
    }

    /** Разрешили шаги — плашка встаёт сразу, а не со следующим ежеминутным опросом. */
    @Test
    fun `разрешили шаги — перечитываются сразу`() = runTest(dispatcher) {
        var allowed = false
        // Как шагомер: ответил и молчит до следующего опроса.
        val vm = harness.viewModel(
            dispatcher,
            daySteps = { flow { emit(DaySteps(phone = if (allowed) 40 else null, treadmill = 0)); awaitCancellation() } },
        )
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()
        assertNull(vm.steps())

        allowed = true
        vm.onStepsResult(true)
        advanceUntilIdle()

        assertEquals(40, vm.steps()?.steps)
    }

    @Test
    fun `цель шагов взята — персонажи подпрыгивают`() = runTest(dispatcher) {
        val vm = screen()
        assertNull(vm.state.value.cue, "до цели ещё идти")

        counted.value = DaySteps(phone = 8_000, treadmill = 100)
        advanceUntilIdle()

        assertEquals(CueKind.CELEBRATE, vm.state.value.cue?.kind)
    }

    @Test
    fun `плашка прошлого дня — из шагов недели`() = runTest(dispatcher) {
        val vm = screen()

        vm.onSelectDay(harness.today - 2)
        advanceUntilIdle()
        assertEquals(9_000, vm.steps()?.steps)

        vm.onSelectDay(harness.today - 1)
        advanceUntilIdle()
        assertNull(vm.steps(), "вчера не ходили — плашки нет")
    }

    @Test
    fun `цель — из профиля`() = runTest(dispatcher) {
        harness.mascotDao.upsertProfile(MascotProfileEntity(stepsGoal = 10_000))
        val vm = screen()

        assertEquals(10_000, vm.steps()?.goal)
    }

    @Test
    fun `шагов нет — плашки нет`() = runTest(dispatcher) {
        counted.value = DaySteps(phone = null, treadmill = 0)
        val vm = screen()

        assertNull(vm.steps())
    }

    /** Утро: доступ к шагомеру есть, а шагов ещё ноль — плашка стоит, ей есть куда расти. */
    @Test
    fun `сегодня с шагомером — плашка и при нуле`() = runTest(dispatcher) {
        counted.value = DaySteps(phone = 0, treadmill = 0)
        val vm = screen()

        assertEquals(0, vm.steps()?.steps)
    }

    @Test
    fun `шаги считаются заново — плашка обновляется на месте`() = runTest(dispatcher) {
        val vm = screen()

        counted.value = DaySteps(phone = 4_000, treadmill = 3_232)
        advanceUntilIdle()

        assertEquals(7_232, vm.steps()?.steps)
        assertEquals(1, vm.state.value.feed.count { it is FeedItem.Steps })
    }

    @Test
    fun `тап по плашке открывает цель шагов и рост, сохранение — в профиль`() = runTest(dispatcher) {
        harness.mascotDao.upsertProfile(MascotProfileEntity(heightCm = 170))
        val vm = screen()

        vm.onOpenSteps()
        advanceUntilIdle()
        assertEquals(Overlay.Steps(goal = DEFAULT_STEPS_GOAL, heightCm = 170, treadmill = false), vm.state.value.overlay)

        vm.onSetSteps(goal = 10_000, heightCm = 182)
        advanceUntilIdle()

        assertEquals(Overlay.None, vm.state.value.overlay)
        assertEquals(10_000, harness.mascotDao.profile()?.stepsGoal)
        assertEquals(182, harness.mascotDao.profile()?.heightCm)
        assertEquals(10_000, vm.steps()?.goal)
    }

    /** Рост меряет шаг дорожки: сигнал дорожки ловили — шит спрашивает и рост. */
    @Test
    fun `с дорожкой шит шагов спрашивает и рост`() = runTest(dispatcher) {
        treadmill.value = true
        val vm = screen()

        vm.onOpenSteps()
        advanceUntilIdle()

        assertEquals(true, (vm.state.value.overlay as Overlay.Steps).treadmill)
    }

    /** Идут по дорожке — на плашке горит огонёк и темп: видно, что дорожка на связи и шаги идут. */
    @Test
    fun `идут по дорожке — на плашке огонёк и темп`() = runTest(dispatcher) {
        val vm = screen()
        assertNull(vm.steps()?.liveKmh, "дорожки нет на связи — огонька нет")

        live.value = TreadmillSample(speedKmh = 3.2, distanceM = 400, kcal = 20, elapsedS = 360)
        advanceUntilIdle()
        assertEquals(3.2, vm.steps()?.liveKmh)

        live.value = TreadmillSample(speedKmh = 0.0, distanceM = 400, kcal = 20, elapsedS = 380)
        advanceUntilIdle()
        assertNull(vm.steps()?.liveKmh, "дорожка на связи, но стоит — не идут")
    }

    @Test
    fun `на прошлом дне огонька нет, даже если идут`() = runTest(dispatcher) {
        live.value = TreadmillSample(speedKmh = 3.2, distanceM = 400, kcal = 20, elapsedS = 360)
        val vm = screen()

        vm.onSelectDay(harness.today - 2)
        advanceUntilIdle()

        assertNull(vm.steps()?.liveKmh)
    }

    /** Шит шагов — пульт прогулки: откуда шаги, заходы на дорожку за сегодня и идущий сейчас. */
    @Test
    fun `шит шагов — источники, заходы дня и идущий сейчас`() = runTest(dispatcher) {
        val vm = screen()
        backgroundScope.launch { vm.stepsNow.collect {} }
        runCurrent()
        advanceUntilIdle()

        assertEquals(DaySteps(phone = 2_010, treadmill = 3_232), vm.stepsNow.value.steps)
        assertEquals(walked.value, vm.stepsNow.value.walks)
        assertNull(vm.stepsNow.value.live)
        assertEquals(listOf(harness.today), walksAsked.distinct())

        val now = TreadmillSample(speedKmh = 3.2, distanceM = 400, kcal = 20, elapsedS = 360)
        live.value = now
        advanceUntilIdle()
        assertEquals(now, vm.stepsNow.value.live)

        live.value = now.copy(speedKmh = 0.0)
        advanceUntilIdle()
        assertNull(vm.stepsNow.value.live, "стоят — заход не идёт")
    }

    @Test
    fun `рост из помощника цели — в профиль`() = runTest(dispatcher) {
        val vm = screen()

        vm.onHeight(176)
        advanceUntilIdle()

        assertEquals(176, harness.mascotDao.profile()?.heightCm)
    }

    @Test
    fun `цель шагов — от тысячи до пятидесяти тысяч`() {
        assertEquals(10_000, stepsGoalInput("10000"))
        assertEquals(1_000, stepsGoalInput("1000"))
        assertNull(stepsGoalInput("999"))
        assertNull(stepsGoalInput("50001"))
        assertNull(stepsGoalInput(""))
    }

    @Test
    fun `рост — от ста двадцати до двухсот тридцати`() {
        assertEquals(182, heightInput("182"))
        assertNull(heightInput("119"))
        assertNull(heightInput("231"))
        assertNull(heightInput(""))
    }
}
