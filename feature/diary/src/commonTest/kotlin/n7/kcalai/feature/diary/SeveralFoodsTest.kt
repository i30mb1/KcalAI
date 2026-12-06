package n7.kcalai.feature.diary

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import n7.kcalai.repositories.FoodDbSource

/** «Гречка 200, курица 150» — одной строкой и одной отправкой. */
@OptIn(ExperimentalCoroutinesApi::class)
class SeveralFoodsTest {

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness().apply {
        foodDb = FoodDbSource { emptySeed() }
        userFoodDao.add(barcode = null, name = "Гречка", kcal100 = 110)
        userFoodDao.add(barcode = null, name = "Курица", kcal100 = 190)
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.screen(): DiaryViewModel = harness.viewModel(dispatcher).also {
        it.state.launchIn(backgroundScope)
        advanceUntilIdle()
    }

    private fun DiaryViewModel.type(text: String) = onInputChange(text)

    private suspend fun logged() = harness.diaryDao.entriesOn(harness.today).map { it.displayName to it.grams }

    @Test
    fun `перечень встаёт чипсами и записывается одной отправкой`() = runTest(dispatcher) {
        val vm = screen()
        vm.type("гречка 200, курица 150")
        advanceUntilIdle()

        val row = assertIs<ComposerRow.Several>(vm.state.value.composer)
        assertEquals(listOf("Гречка", "Курица"), row.items.map { it.candidate?.displayName })

        vm.onSubmit()
        advanceUntilIdle()

        assertEquals(listOf("Гречка" to 200, "Курица" to 150), logged())
        assertEquals("", vm.state.value.input)
    }

    @Test
    fun `отправили раньше чем нашлось — записываются всё равно все`() = runTest(dispatcher) {
        val vm = screen()
        vm.type("гречка 200, курица 150")
        vm.onSubmit()
        advanceUntilIdle()

        assertEquals(listOf("Гречка" to 200, "Курица" to 150), logged())
    }

    @Test
    fun `ненайденное остаётся в строке`() = runTest(dispatcher) {
        val vm = screen()
        vm.type("гречка 200, плюмбус 50")
        advanceUntilIdle()

        vm.onSubmit()
        advanceUntilIdle()

        assertEquals(listOf("Гречка" to 200), logged())
        assertEquals("плюмбус 50", vm.state.value.input)
    }

    @Test
    fun `тап по чипсу записывает один — остальные ждут`() = runTest(dispatcher) {
        val vm = screen()
        vm.type("гречка 200, курица 150")
        advanceUntilIdle()

        vm.onPick(assertIs<ComposerRow.Several>(vm.state.value.composer).items.first())
        advanceUntilIdle()

        assertEquals(listOf("Гречка" to 200), logged())
        val left = assertIs<ComposerRow.Several>(vm.state.value.composer).items
        assertEquals(listOf("Курица"), left.map { it.candidate?.displayName })
    }
}
