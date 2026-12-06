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
import n7.kcalai.mascot.voice.Topic
import n7.kcalai.repositories.TreadmillPairing
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Дорожку выбрали не ту — ту, что в зале, мимо которой прошли, — а дома своя: в шите шагов её видно по имени,
 * и её можно сменить или забыть. Зёрнышко называет дорожку по имени.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TreadmillChoiceTest {

    private class FakePairing(name: String?) : TreadmillPairing {
        override val chosen = MutableStateFlow(name)
        var forgotten = 0

        override fun forget() {
            forgotten++
            chosen.value = null
        }
    }

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness()
    private val pairing = FakePairing("Umay-TM-F2AF")
    private var requests = 0

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.screen(treadmill: TreadmillPairing? = pairing): DiaryViewModel =
        harness.viewModel(dispatcher, treadmill = treadmill).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            backgroundScope.launch { vm.treadmillRequests.collect { requests++ } }
            settle()
        }

    /** Сборщик запросов — в backgroundScope: его будит только runCurrent. */
    private fun TestScope.settle() {
        advanceUntilIdle()
        runCurrent()
    }

    private fun lastSaid() = harness.mascotDao.messages.value.last()

    @Test
    fun `в шите шагов видно выбранную дорожку`() = runTest(dispatcher) {
        val vm = screen()
        assertEquals("Umay-TM-F2AF", vm.treadmillChosen.value)
    }

    @Test
    fun `без дорожек на телефоне строки дорожки нет`() = runTest(dispatcher) {
        val vm = screen(treadmill = null)
        assertEquals(false, vm.treadmillAvailable)
        vm.onForgetTreadmill()
        vm.onChooseTreadmill()
        settle()
        assertEquals(0, requests)
        assertTrue(harness.mascotDao.messages.value.isEmpty())
    }

    @Test
    fun `забыть — платформа забывает и Зёрнышко называет забытую`() = runTest(dispatcher) {
        val vm = screen()

        vm.onForgetTreadmill()
        settle()

        assertEquals(1, pairing.forgotten)
        assertNull(vm.treadmillChosen.value)
        assertEquals(Topic.TREADMILL_FORGOT.name, lastSaid().topic)
        assertTrue("Umay-TM-F2AF" in lastSaid().text, lastSaid().text)
    }

    @Test
    fun `забытую второй раз не забывают`() = runTest(dispatcher) {
        val vm = screen()
        vm.onForgetTreadmill()
        settle()
        vm.onForgetTreadmill()
        settle()

        assertEquals(1, pairing.forgotten)
        assertEquals(1, harness.mascotDao.messages.value.size)
    }

    @Test
    fun `сменить — выбор дорожки и после него Зёрнышко называет новую`() = runTest(dispatcher) {
        val vm = screen()

        vm.onChooseTreadmill()
        settle()
        assertEquals(1, requests)

        pairing.chosen.value = "WalkingPad-C2"
        vm.onTreadmillResult(connected = true)
        settle()

        assertEquals(Topic.TREADMILL_CHANGED.name, lastSaid().topic)
        assertTrue("WalkingPad-C2" in lastSaid().text, lastSaid().text)
    }

    @Test
    fun `слово «дорожка» при выбранной — тоже смена`() = runTest(dispatcher) {
        val vm = screen()

        vm.onInputChange("дорожка")
        vm.onSubmit()
        settle()
        assertEquals(1, requests)

        pairing.chosen.value = "WalkingPad-C2"
        vm.onTreadmillResult(connected = true)
        settle()

        assertEquals(Topic.TREADMILL_CHANGED.name, lastSaid().topic)
    }

    @Test
    fun `первая дорожка — Зёрнышко называет её`() = runTest(dispatcher) {
        val none = FakePairing(null)
        val vm = screen(treadmill = none)

        vm.onChooseTreadmill()
        settle()
        assertEquals(1, requests)

        none.chosen.value = "WalkingPad-C2"
        vm.onTreadmillResult(connected = true)
        settle()

        assertEquals(Topic.TREADMILL_YES.name, lastSaid().topic)
        assertTrue("WalkingPad-C2" in lastSaid().text, lastSaid().text)
    }

    @Test
    fun `выбор не удался — прежняя дорожка остаётся`() = runTest(dispatcher) {
        val vm = screen()

        vm.onChooseTreadmill()
        settle()
        vm.onTreadmillResult(connected = false)
        settle()

        assertEquals(Topic.TREADMILL_FAILED.name, lastSaid().topic)
        assertEquals("Umay-TM-F2AF", vm.treadmillChosen.value)
        assertEquals(0, pairing.forgotten)
    }
}
