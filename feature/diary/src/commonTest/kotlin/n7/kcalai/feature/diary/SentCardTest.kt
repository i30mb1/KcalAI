package n7.kcalai.feature.diary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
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
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.database.SentOfferEntity
import n7.kcalai.nearby.OfferAnswer
import n7.kcalai.nearby.OfferPacket
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Отправленная еда — одна короткая карточка, которая меняется на месте: ушло, ждёт ответа, записано.
 * Раньше это была длинная реплика, и записал ли друг еду, отправитель не узнавал.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SentCardTest {

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness()
    private val peers = Peers()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.screen(): DiaryViewModel {
        harness.mascotDao.profileRow.value = MascotProfileEntity(name = "Женя", nameAsked = true)
        harness.userFoodDao.add(barcode = null, name = "Кефир", kcal100 = 40)
        repeat(5) { i -> harness.userFoodDao.add(barcode = null, name = "Кефир домашний $i", kcal100 = 50) }
        return harness.viewModel(dispatcher, peers = peers, peerOffers = harness.peerOfferDao).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            advanceUntilIdle()
        }
    }

    private fun TestScope.send(vm: DiaryViewModel) {
        vm.onInputChange("кефир 200")
        advanceUntilIdle()
        vm.onShare()
        runCurrent()
        vm.onShareTo("a")
        advanceUntilIdle()
    }

    private fun DiaryViewModel.cards() = state.value.feed.filterIsInstance<FeedItem.Sent>()

    @Test
    fun `ушло — карточка ждёт ответа и других слов нет`() = runTest(dispatcher) {
        val vm = screen()

        send(vm)

        val card = vm.cards().single()
        assertEquals("Кефир, 200 г → Аня", card.text)
        assertEquals(SentState.WAITING, card.state)
        assertTrue(vm.state.value.feed.none { it is FeedItem.Reply })
    }

    @Test
    fun `друг ответил — меняется та же карточка`() = runTest(dispatcher) {
        val vm = screen()
        send(vm)
        send(vm)
        val (first, second) = peers.sent.map { assertNotNull(it.id) }

        harness.sentOfferDao.answer(first, Choice.YES)
        harness.sentOfferDao.answer(second, Choice.NO)
        advanceUntilIdle()

        assertEquals(listOf(SentState.ACCEPTED, SentState.DECLINED), vm.cards().map { it.state })
    }

    /** «Ещё раз» шлёт ту же отправку: получатель узнаёт её по номеру и второй карточки не заводит. */
    @Test
    fun `не дошло — «ещё раз» шлёт то же самое и карточка одна`() = runTest(dispatcher) {
        peers.reachable = false
        val vm = screen()
        send(vm)
        assertEquals(SentState.FAILED, vm.cards().single().state)

        peers.reachable = true
        vm.onSendAgain(vm.cards().single().id)
        advanceUntilIdle()

        assertEquals(SentState.WAITING, vm.cards().single().state)
        assertEquals(1, peers.sent.map { it.id }.distinct().size)
        assertEquals(1, peers.sent.size)

        vm.onSendAgain(vm.cards().single().id)
        advanceUntilIdle()
        assertEquals(1, peers.sent.size, "дошедшее второй раз не уходит")
    }

    /** Старое приложение ответа не пришлёт — вчерашнее «ждёт ответа» висело бы вечно. */
    @Test
    fun `на следующий день карточка уже ничего не ждёт`() = runTest(dispatcher) {
        harness.addEntry("Плов", grams = 300, meal = n7.kcalai.model.MealType.LUNCH, daysAgo = 1)
        harness.sentOfferDao.insert(sent(daysAgo = 1))
        val vm = screen()

        vm.onSelectDay(harness.today - 1)
        advanceUntilIdle()

        assertEquals(SentState.QUIET, vm.cards().single().state)
    }

    @Test
    fun `карточку убирает корзинка`() = runTest(dispatcher) {
        val vm = screen()
        send(vm)

        vm.onHideSent(vm.cards().single().id)
        advanceUntilIdle()

        assertTrue(vm.cards().isEmpty())
    }

    // --- Другая сторона: человек ответил на присланное ------------------------------------------

    @Test
    fun `ответил на еду — отправитель узнаёт`() = runTest(dispatcher) {
        val yes = received("k1")
        val no = received("k2")
        val vm = screen()

        vm.onAnswerOffer(yes, true)
        advanceUntilIdle()
        vm.onAnswerOffer(no, false)
        advanceUntilIdle()

        assertEquals(listOf(OfferAnswer("k1", yes = true), OfferAnswer("k2", yes = false)), peers.answers)
    }

    /** Отправитель закрыл приложение — ответ ждёт, пока оба снова окажутся рядом. */
    @Test
    fun `отправителя нет рядом — ответ уходит в следующий раз и один раз`() = runTest(dispatcher) {
        val id = received("k1")
        peers.around.value = emptyList()
        val vm = screen()
        vm.onAnswerOffer(id, true)
        advanceUntilIdle()
        assertTrue(peers.answers.isEmpty())

        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        vm.onResume()
        advanceUntilIdle()
        vm.onResume()
        advanceUntilIdle()

        assertEquals(listOf(OfferAnswer("k1", yes = true)), peers.answers)
    }

    /** Поиск держит радио: отвечать некому — и искать незачем. */
    @Test
    fun `отвечать некому — никого не ищут`() = runTest(dispatcher) {
        val id = received(key = null)
        val vm = screen()

        vm.onAnswerOffer(id, true)
        advanceUntilIdle()
        vm.onResume()
        advanceUntilIdle()

        assertEquals(0, peers.looks)
    }

    private suspend fun received(key: String?): Long = harness.peerOfferDao.insert(
        PeerOfferEntity(
            fromName = "Аня", displayName = "Гречка", grams = 200,
            kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130,
            dateEpochDay = harness.today,
            createdAt = harness.clock.now().toEpochMilliseconds() - 60_000L,
            replyKey = key,
        )
    )

    private fun sent(daysAgo: Int) = SentOfferEntity(
        replyKey = "old", toName = "Аня", displayName = "Гречка", grams = 200,
        kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130,
        dateEpochDay = harness.today - daysAgo,
        createdAt = harness.clock.now().toEpochMilliseconds() - daysAgo * 86_400_000L,
        delivered = true,
    )

    private class Peers : NearbyPeers {
        val around = MutableStateFlow(listOf(NearbyPerson("a", "Аня")))
        val sent = mutableListOf<OfferPacket>()
        val answers = mutableListOf<OfferAnswer>()
        var reachable = true
        var looks = 0

        override fun look(): Flow<List<NearbyPerson>> = around.onStart { looks++ }

        override suspend fun send(id: String, packet: OfferPacket): Boolean {
            if (reachable) sent += packet
            return reachable
        }

        override suspend fun answer(id: String, answer: OfferAnswer): Boolean {
            answers += answer
            return true
        }
    }
}
