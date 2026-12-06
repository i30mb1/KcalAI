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
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Тап по подсказке, когда вес не назван: «ры» → «Рыба» записалась бы угаданной сотней грамм. Первый тап
 * вписывает продукт в строку — можно дописать вес; второй тап по нему же записывает угаданную порцию.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ChosenFoodTest {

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

    private fun TestScope.typed(vm: DiaryViewModel, text: String): ComposerRow {
        vm.onInputChange(text)
        advanceUntilIdle()
        return vm.state.value.composer
    }

    private fun added() = harness.diaryDao.entriesOn(harness.today)

    /** Шесть своих продуктов на запрос: выдача набирается ими, справочника здесь нет. */
    private suspend fun own(name: String, kcal100: Int) {
        harness.userFoodDao.add(barcode = null, name = name, kcal100 = kcal100)
        repeat(5) { i -> harness.userFoodDao.add(barcode = null, name = "$name копчёная $i", kcal100 = kcal100) }
    }

    private fun ComposerRow.named(name: String) = assertIs<ComposerRow.Results>(this).items.first { it.candidate?.displayName == name }

    @Test
    fun `вес не назван — первый тап вписывает продукт в строку и ничего не записывает`() = runTest(dispatcher) {
        own("Рыба", 120)
        val vm = screen()

        val fish = typed(vm, "ры").named("Рыба")
        assertTrue(fish.gramsGuessed)
        vm.onPick(fish)
        advanceUntilIdle()

        assertTrue(added().isEmpty())
        assertEquals("Рыба ", vm.state.value.input)
        val chosen = assertIs<ComposerRow.Chosen>(vm.state.value.composer).item
        assertEquals("Рыба", chosen.candidate?.displayName)
        assertTrue(chosen.gramsGuessed, "вес ещё не дописан — на чипсе угаданная порция")
    }

    @Test
    fun `второй тап по тому же — записывает угаданную порцию`() = runTest(dispatcher) {
        own("Рыба", 120)
        val vm = screen()

        vm.onPick(typed(vm, "ры").named("Рыба"))
        advanceUntilIdle()
        vm.onPick(assertIs<ComposerRow.Chosen>(vm.state.value.composer).item)
        advanceUntilIdle()

        assertEquals(100, added().single().grams)
        assertEquals("", vm.state.value.input)
        assertIs<ComposerRow.None>(vm.state.value.composer)
    }

    @Test
    fun `дописал вес — тап и отправка записывают дописанное`() = runTest(dispatcher) {
        own("Рыба", 120)
                val vm = screen()

        vm.onPick(typed(vm, "ры").named("Рыба"))
        advanceUntilIdle()
        val chosen = assertIs<ComposerRow.Chosen>(typed(vm, "Рыба 150")).item
        assertEquals(150, chosen.grams)
        vm.onPick(chosen)
        advanceUntilIdle()
        assertEquals(150, added().single().grams)

        vm.onPick(typed(vm, "ры").named("Рыба"))
        advanceUntilIdle()
        typed(vm, "Рыба 80")
        assertTrue(vm.onSubmit())
        advanceUntilIdle()
        assertEquals(listOf(150, 80), added().map { it.grams }.sorted().reversed())
    }

    @Test
    fun `вес назван — тап записывает сразу`() = runTest(dispatcher) {
        own("Рыба", 120)
        val vm = screen()

        vm.onPick(typed(vm, "рыба 200").named("Рыба"))
        advanceUntilIdle()

        assertEquals(200, added().single().grams)
    }

    /** Вписывать в строку то, что в ней уже стоит, незачем: чипс с граммами, тап пишет в дневник. */
    @Test
    fun `название в строке совпадает с подсказкой — тап записывает сразу`() = runTest(dispatcher) {
        own("Рыба", 120)
        val vm = screen()

        val fish = typed(vm, "рыба ").named("Рыба")
        assertTrue(fish.namedBy(vm.state.value.input))
        vm.onPick(fish)
        advanceUntilIdle()

        assertEquals(100, added().single().grams)
    }

    @Test
    fun `подсказка с другим названием — не совпадает со строкой`() = runTest(dispatcher) {
        own("Рыба", 120)
        val vm = screen()

        assertFalse(typed(vm, "ры").named("Рыба").namedBy("ры"))
        assertFalse(typed(vm, "рыба").named("Рыба копчёная 0").namedBy("рыба"))
    }

    /** ✓ — «принять первый чипс» как есть: человек нажал отправку, а не выбирал. */
    @Test
    fun `отправка без веса записывает сразу`() = runTest(dispatcher) {
        own("Рыба", 120)
        val vm = screen()

        typed(vm, "рыба")
        assertTrue(vm.onSubmit())
        advanceUntilIdle()

        assertEquals(100, added().single().grams)
    }

    @Test
    fun `стёр название — выбор снят и снова поиск`() = runTest(dispatcher) {
        own("Рыба", 120)
        val vm = screen()

        vm.onPick(typed(vm, "ры").named("Рыба"))
        advanceUntilIdle()

        assertIs<ComposerRow.Results>(typed(vm, "Ры"))
    }

    @Test
    fun `подсказка «обычно» — тоже два тапа и второй записывает обычную порцию`() = runTest(dispatcher) {
        own("Кешью", 600)
        val vm = screen()
        val cashew = typed(vm, "кешью").named("Кешью").candidate!!.copy(servingG = 12)
        typed(vm, "")

        vm.onChoosePrediction(cashew)
        advanceUntilIdle()
        assertTrue(added().isEmpty())
        assertEquals("Кешью ", vm.state.value.input)
        val chosen = assertIs<ComposerRow.Chosen>(vm.state.value.composer).item
        assertEquals(12, chosen.grams)

        vm.onPick(chosen)
        advanceUntilIdle()
        assertEquals(12, added().single().grams)
    }
}
