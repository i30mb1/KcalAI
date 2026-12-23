package n7.kcalai.feature.diary

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import n7.kcalai.database.MascotProfileEntity
import n7.kcalai.mascot.MascotQuestion
import n7.kcalai.database.WriteConsent
import n7.kcalai.model.MealType

/** Тап по виджету приводит сразу туда, куда целились: в строку, в сканер, к привычной еде. */
@OptIn(ExperimentalCoroutinesApi::class)
class EntranceTest {

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness(now = "2026-10-31T13:00:00Z")
    private var focused = 0

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.screen(widget: HomeWidget? = null): DiaryViewModel =
        harness.viewModel(dispatcher, homeWidget = widget).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.inputFocus.collect { focused++ } }
            advanceUntilIdle()
        }

    private fun added() = harness.diaryDao.entriesOn(harness.today)

    @Test
    fun `строка виджета ставит курсор в строку ввода`() = runTest(dispatcher) {
        val vm = screen()

        vm.onEnter(Entrance.Input)
        advanceUntilIdle()

        assertEquals(1, focused)
    }

    @Test
    fun `сканер виджета открывает сканер`() = runTest(dispatcher) {
        val vm = screen()

        vm.onEnter(Entrance.Scan)
        advanceUntilIdle()

        assertIs<Overlay.Scan>(vm.state.value.overlay)
    }

    /** Первый тап — на виджете, второй — в дневнике. Клавиатуру не открывают: в поле человек не тапал. */
    @Test
    fun `еда с виджета вписана в строку а записывает её второй тап`() = runTest(dispatcher) {
        harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, daysAgo = 1)
        val vm = screen()

        vm.onEnter(Entrance.Food("generic:7"))
        advanceUntilIdle()

        assertTrue(added().isEmpty())
        assertEquals("Гречка ", vm.state.value.input)
        assertEquals(0, focused)
        vm.onPick(assertIs<ComposerRow.Chosen>(vm.state.value.composer).item)
        advanceUntilIdle()
        assertEquals(200, added().single().grams)
    }

    /** Виджет мог устареть: продукт удалили из дневника. Тап всё равно ведёт к записи. */
    @Test
    fun `еды с виджета больше нет в дневнике — курсор в строке`() = runTest(dispatcher) {
        val vm = screen()

        vm.onEnter(Entrance.Food("generic:7"))
        advanceUntilIdle()

        assertEquals("", vm.state.value.input)
        assertEquals(1, focused)
    }

    /** Виджет — про сегодня: запись в открытый вчерашний день была бы ошибкой. */
    @Test
    fun `вход с виджета возвращает в сегодня и закрывает шит`() = runTest(dispatcher) {
        val vm = screen()
        vm.onSelectDay(harness.today - 1)
        vm.onOpenGoal()
        advanceUntilIdle()

        vm.onEnter(Entrance.Input)
        advanceUntilIdle()

        assertNull(vm.state.value.pastMeal)
        assertEquals(Overlay.None, vm.state.value.overlay)
    }

    /** Вышел посмотреть этикетку и вернулся виджетом — набранное на месте. */
    @Test
    fun `недописанный новый продукт вход с виджета не закрывает`() = runTest(dispatcher) {
        val vm = screen()
        vm.onAddProduct("мамин пирог")
        advanceUntilIdle()
        val form = vm.state.value.overlay

        listOf(Entrance.Input, Entrance.Scan, Entrance.Food("generic:7")).forEach(vm::onEnter)
        advanceUntilIdle()

        assertIs<Overlay.AddProduct>(form)
        assertEquals(form, vm.state.value.overlay)
        assertEquals(0, focused)
    }

    @Test
    fun `тап по числу просто открывает дневник`() = runTest(dispatcher) {
        val vm = screen()
        vm.onOpenGoal()
        advanceUntilIdle()

        vm.onEnter(Entrance.Diary)
        advanceUntilIdle()

        assertEquals(Overlay.Goal, vm.state.value.overlay)
        assertEquals(0, focused)
    }

    // --- Предложение поставить виджет ------------------------------------------------------

    private class FakeHomeWidget(override val available: Boolean = true) : HomeWidget {
        var pins = 0
        override val trio = false
        override fun placed() = false
        override fun pin() { pins++ }
    }

    private fun DiaryViewModel.asked() = state.value.feed.filterIsInstance<FeedItem.Ask>().any { it.question == MascotQuestion.WIDGET }

    private suspend fun TestScope.logUsual(widget: HomeWidget): DiaryViewModel {
        // Знакомство позади: иначе первым спросили бы имя.
        harness.mascotDao.upsertProfile(MascotProfileEntity(name = "Женя", nameAsked = true, consent = WriteConsent.ALLOWED))
        harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, daysAgo = 2)
        harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, daysAgo = 1)
        val vm = screen(widget)
        vm.onEnter(Entrance.Food("generic:7"))
        advanceUntilIdle()
        vm.onPick(assertIs<ComposerRow.Chosen>(vm.state.value.composer).item)
        advanceUntilIdle()
        return vm
    }

    @Test
    fun `записал привычное — Яйцо просится на рабочий стол и «заходи» зовёт окно системы один раз`() = runTest(dispatcher) {
        val widget = FakeHomeWidget()
        val vm = logUsual(widget)
        assertTrue(vm.asked())

        vm.onAnswerWidget(yes = true)
        vm.onAnswerWidget(yes = true)
        advanceUntilIdle()

        assertEquals(1, widget.pins)
    }

    @Test
    fun `телефон виджетов не ставит — не предлагают`() = runTest(dispatcher) {
        assertFalse(logUsual(FakeHomeWidget(available = false)).asked())
    }
}
