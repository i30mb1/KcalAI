package n7.kcalai.feature.diary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import n7.kcalai.database.Choice
import n7.kcalai.database.MascotProfileEntity
import n7.kcalai.mascot.MascotQuestion
import n7.kcalai.mascot.question
import n7.kcalai.mascot.voice.Topic
import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Домашняя сеть на Android 17: без разрешения приложение не может отвечать в локальную сеть —
 * ни браузеру, ни соседу. Окно разрешения показывают в момент, когда сеть понадобилась
 * (адрес страницы, «да» на предложение, сосед рядом), а не на старте.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LocalNetworkTest {

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness()
    private val peers = Peers()
    private val asked = mutableListOf<Unit>()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.screen(): DiaryViewModel =
        harness.viewModel(dispatcher, peers = peers).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            backgroundScope.launch { vm.localNetworkRequests.collect { asked += it } }
            advanceUntilIdle()
        }

    private fun said(topic: Topic) = harness.mascotDao.messages.value.filter { it.topic == topic.name }

    @Test
    fun `адрес без разрешения — сначала окно и адрес после «разрешить»`() = runTest(dispatcher) {
        harness.addEntry("Гречка отварная", grams = 200, meal = MealType.BREAKFAST, daysAgo = 1)
        peers.allowed = false
        val vm = screen()

        vm.onInputChange("адрес")
        advanceUntilIdle()
        vm.onSubmit()
        advanceUntilIdle()

        assertEquals(1, asked.size, "без разрешения адрес бесполезен: страница не откроется")
        assertTrue(said(Topic.WEB_ADDRESS).isEmpty(), "адрес — только когда страница правда откроется")
        assertEquals("", vm.state.value.input)

        peers.allowed = true
        vm.onLocalNetworkResult(true)
        advanceUntilIdle()

        assertTrue(PAGE in said(Topic.WEB_ADDRESS).single().text)
    }

    @Test
    fun `отказал — Зёрнышко говорит где разрешить и адреса нет`() = runTest(dispatcher) {
        harness.addEntry("Гречка отварная", grams = 200, meal = MealType.BREAKFAST, daysAgo = 1)
        peers.allowed = false
        val vm = screen()

        vm.onPickPage()
        advanceUntilIdle()
        vm.onLocalNetworkResult(false)
        advanceUntilIdle()

        assertTrue(said(Topic.WEB_ADDRESS).isEmpty())
        assertEquals(1, said(Topic.LOCAL_NETWORK_DENIED).size)
    }

    @Test
    fun `«да» на предложение страницы без разрешения — окно потом адрес`() = runTest(dispatcher) {
        harness.addEntry("Гречка отварная", grams = 200, meal = MealType.BREAKFAST, daysAgo = 1)
        peers.allowed = false
        val vm = screen()
        assertTrue(harness.mascotDao.messages.value.any { it.question == MascotQuestion.WEB }, "предложение задано")

        vm.onAnswerWeb(true)
        advanceUntilIdle()

        assertEquals(1, asked.size)
        assertEquals(Choice.YES, harness.mascotDao.messages.value.single { it.question == MascotQuestion.WEB }.choice)
        assertTrue(said(Topic.WEB_ADDRESS).isEmpty())

        peers.allowed = true
        vm.onLocalNetworkResult(true)
        advanceUntilIdle()

        assertEquals(1, said(Topic.WEB_ADDRESS).size)
    }

    @Test
    fun `с разрешением окна нет — адрес сразу`() = runTest(dispatcher) {
        harness.addEntry("Гречка отварная", grams = 200, meal = MealType.BREAKFAST, daysAgo = 1)
        val vm = screen()

        vm.onPickPage()
        advanceUntilIdle()

        assertTrue(asked.isEmpty())
        assertEquals(1, said(Topic.WEB_ADDRESS).size)
    }

    /** Без домашней сети соседей не видно вовсе — поэтому обмен предлагает Зёрнышко, а «да» открывает окно. */
    @Test
    fun `сети нет — Зёрнышко предлагает обмен с соседом и «да» открывает окно разрешения`() = runTest(dispatcher) {
        harness.addEntry("Гречка отварная", grams = 200, meal = MealType.BREAKFAST, daysAgo = 1)
        harness.mascotDao.upsertProfile(MascotProfileEntity(name = "Женя", nameAsked = true))
        peers.allowed = false
        val vm = screen()
        // Персонажи спрашивают по одному: сначала ответ про страницу, потом — про соседей.
        vm.onAnswerWeb(false)
        advanceUntilIdle()
        assertTrue(harness.mascotDao.messages.value.any { it.question == MascotQuestion.NEIGHBORS })

        vm.onAnswerNeighbors(true)
        advanceUntilIdle()
        // Окно разрешения ждёт только фоновый сборщик — advanceUntilIdle его не будит.
        runCurrent()
        assertEquals(1, asked.size)

        vm.onLocalNetworkResult(false)
        advanceUntilIdle()
        assertEquals(1, said(Topic.LOCAL_NETWORK_DENIED).size, "отказал — где включить")
    }

    @Test
    fun `сеть разрешена — обмен не предлагают`() = runTest(dispatcher) {
        harness.addEntry("Гречка отварная", grams = 200, meal = MealType.BREAKFAST, daysAgo = 1)
        harness.mascotDao.upsertProfile(MascotProfileEntity(name = "Женя", nameAsked = true))
        screen()

        assertTrue(harness.mascotDao.messages.value.none { it.question == MascotQuestion.NEIGHBORS })
    }

    @Test
    fun `«не сейчас» про соседей — без окна`() = runTest(dispatcher) {
        harness.addEntry("Гречка отварная", grams = 200, meal = MealType.BREAKFAST, daysAgo = 1)
        harness.mascotDao.upsertProfile(MascotProfileEntity(name = "Женя", nameAsked = true))
        peers.allowed = false
        val vm = screen()
        vm.onAnswerWeb(false)
        advanceUntilIdle()
        assertTrue(harness.mascotDao.messages.value.any { it.question == MascotQuestion.NEIGHBORS })

        vm.onAnswerNeighbors(false)
        advanceUntilIdle()
        runCurrent()

        assertTrue(asked.isEmpty())
    }

    private class Peers : NearbyPeers {
        var allowed = true
        val around = MutableStateFlow<List<NearbyPerson>>(emptyList())
        override fun look(): Flow<List<NearbyPerson>> = around
        override fun address(): Flow<String?> = flowOf(PAGE)
        override fun networkAllowed(): Boolean = allowed
        override suspend fun send(id: String, food: String, grams: Int, nutriments: Nutriments, parts: List<n7.kcalai.model.DishPart>?) = false
    }

    private companion object {
        const val PAGE = "http://192.168.1.5:47800/"
    }
}
