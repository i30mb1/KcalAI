package n7.kcalai.feature.diary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import n7.kcalai.repositories.TreadmillPairing
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Слово-команда видна, пока её набирают: «шаги» и «дорожка» встают чипсом Зёрнышка, как «компьютер», — а не
 * срабатывают вслепую только по ✓.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CommandChipTest {

    private class FakePairing(name: String?) : TreadmillPairing {
        override val chosen = MutableStateFlow(name)
        override fun forget() {
            chosen.value = null
        }
    }

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness()
    private var stepsAsked = 0
    private var treadmillAsked = 0

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.screen(treadmill: TreadmillPairing? = FakePairing(null)): DiaryViewModel =
        harness.viewModel(dispatcher, treadmill = treadmill).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            backgroundScope.launch { vm.stepsRequests.collect { stepsAsked++ } }
            backgroundScope.launch { vm.treadmillRequests.collect { treadmillAsked++ } }
            settle()
        }

    private fun TestScope.settle() {
        advanceUntilIdle()
        runCurrent()
    }

    private fun TestScope.typed(vm: DiaryViewModel, text: String): ComposerRow {
        vm.onInputChange(text)
        settle()
        return vm.state.value.composer
    }

    @Test
    fun `«шаги» — чипс, тап просит шагомер и чистит строку`() = runTest(dispatcher) {
        val vm = screen()

        assertEquals(ComposerRow.Steps, typed(vm, "шаги"))
        vm.onPickSteps()
        settle()

        assertEquals(1, stepsAsked)
        assertEquals("", vm.state.value.input)
    }

    @Test
    fun `«ходьба» — тоже про шаги`() = runTest(dispatcher) {
        val vm = screen()
        assertEquals(ComposerRow.Steps, typed(vm, "записывай ходьбу"))
    }

    @Test
    fun `«дорожка» — чипс подключить, тап ведёт к выбору дорожки`() = runTest(dispatcher) {
        val vm = screen()

        assertEquals(ComposerRow.Treadmill(change = false), typed(vm, "беговая дорожка"))
        vm.onPickTreadmill()
        settle()

        assertEquals(1, treadmillAsked)
        assertEquals("", vm.state.value.input)
    }

    @Test
    fun `дорожка уже выбрана — чипс сменить`() = runTest(dispatcher) {
        val vm = screen(treadmill = FakePairing("Umay-TM-F2AF"))
        assertEquals(ComposerRow.Treadmill(change = true), typed(vm, "дорожка"))
    }

    @Test
    fun `без дорожек на телефоне чипса дорожки нет`() = runTest(dispatcher) {
        val vm = screen(treadmill = null)
        assertFalse(typed(vm, "дорожка") is ComposerRow.Treadmill)
        vm.onPickTreadmill()
        settle()
        assertEquals(0, treadmillAsked)
    }

    @Test
    fun `слова про ходьбу — команда шагов, но не еда с ними`() {
        listOf("ходьба", "ходьбу", "записывай ходьбу", "считай ходьбу").forEach { assertTrue(asksForSteps(it), it) }
        listOf("ходьба до работы", "шаги до магазина").forEach { assertFalse(asksForSteps(it), it) }
    }
}
