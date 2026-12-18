package n7.kcalai.feature.diary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import n7.kcalai.database.MascotProfileEntity
import n7.kcalai.model.DishPart
import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import n7.kcalai.repositories.FoodDbSource
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * Поделиться едой с соседом: дневник — для себя, делятся редко.
 *
 * Поиск соседей держит Wi-Fi на приёме мультикаста и ест батарею, поэтому он идёт только после тапа
 * «поделиться» и недолго. Выбрал соседа — еда записана себе (едят чаще вместе) и ушла ему.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SendToPeerTest {

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness()
    private val peers = FakeNearbyPeers()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.screen(named: Boolean = true): DiaryViewModel {
        if (named) harness.mascotDao.profileRow.value = MascotProfileEntity(name = "Женя", nameAsked = true)
        // Шесть своих продуктов на запрос: выдача набирается ими, справочника здесь нет.
        harness.userFoodDao.add(barcode = null, name = "Кефир", kcal100 = 40)
        repeat(5) { i -> harness.userFoodDao.add(barcode = null, name = "Кефир домашний $i", kcal100 = 50) }
        return harness.viewModel(dispatcher, peers = peers).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            advanceUntilIdle()
        }
    }

    private fun TestScope.typed(vm: DiaryViewModel, text: String = "кефир 200") {
        vm.onInputChange(text)
        advanceUntilIdle()
    }

    /** Ряд «кому» открыт: поиск идёт с задержкой-потолком, поэтому время не проматываем до конца. */
    private fun TestScope.shared(vm: DiaryViewModel) {
        vm.onShare()
        runCurrent()
    }

    @Test
    fun `набрал еду — в ряду есть «поделиться»`() = runTest(dispatcher) {
        val vm = screen()

        typed(vm)

        assertTrue(vm.state.value.canShare)
    }

    @Test
    fun `строка пустая — делиться нечем`() = runTest(dispatcher) {
        val vm = screen()

        assertFalse(vm.state.value.canShare)
    }

    /** Соседу видно, кто пишет: без имени ни объявиться, ни подписать еду. */
    @Test
    fun `без имени «поделиться» нет`() = runTest(dispatcher) {
        val vm = screen(named = false)

        typed(vm)

        assertFalse(vm.state.value.canShare)
    }

    @Test
    fun `пока не нажали «поделиться» соседей не ищут`() = runTest(dispatcher) {
        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        val vm = screen()

        typed(vm)

        assertEquals(0, peers.looks, "поиск ест батарею — без просьбы его нет")
        assertNull(vm.state.value.share)
    }

    @Test
    fun `тап «поделиться» — ищем и показываем кто рядом`() = runTest(dispatcher) {
        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        val vm = screen()
        typed(vm)

        shared(vm)

        val share = assertNotNull(vm.state.value.share)
        assertEquals(listOf("Аня"), share.people.map { it.name })
        assertTrue(share.looking)
        assertEquals(1, peers.looking)
    }

    @Test
    fun `поиск гаснет сам — а кто нашёлся остаётся`() = runTest(dispatcher) {
        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        val vm = screen()
        typed(vm)
        shared(vm)

        advanceTimeBy(SHARE_LOOK + 1.seconds)
        runCurrent()

        assertEquals(0, peers.looking, "поиск не висит, пока ряд открыт")
        val share = assertNotNull(vm.state.value.share)
        assertFalse(share.looking)
        assertEquals(listOf("Аня"), share.people.map { it.name })
    }

    @Test
    fun `передумал — ряд закрылся и поиск погас`() = runTest(dispatcher) {
        val vm = screen()
        typed(vm)
        shared(vm)

        vm.onCancelShare()
        runCurrent()

        assertNull(vm.state.value.share)
        assertEquals(0, peers.looking)
    }

    @Test
    fun `выбрал соседа — еда ушла ему а себе не записана`() = runTest(dispatcher) {
        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        val vm = screen()
        typed(vm)
        shared(vm)

        vm.onShareTo("a")
        advanceUntilIdle()

        assertEquals(listOf(Sent("a", "Кефир", 200)), peers.sent)
        assertTrue(harness.diaryDao.entriesOn(harness.today).isEmpty(), "отправить — не значит съесть самому")
        assertEquals("", vm.state.value.input, "отправленное из строки ушло")
        assertNull(vm.state.value.share)
        assertEquals(0, peers.looking)
    }

    /** Отсканированное — такая же еда: вес сказан о порции соседа, себе не записан и своей порцией не запомнен. */
    @Test
    fun `отсканированное уходит соседу а себе не записано`() = runTest(dispatcher) {
        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        harness.userFoodDao.add(barcode = "4607001771234", name = "Сыр", kcal100 = 350)
        val vm = screen()
        vm.onScanned("4607001771234")
        advanceUntilIdle()
        typed(vm, "Сыр 50")
        shared(vm)

        vm.onShareTo("a")
        advanceUntilIdle()

        assertEquals(listOf(Sent("a", "Сыр", 50)), peers.sent)
        assertTrue(harness.diaryDao.entriesOn(harness.today).isEmpty())
        assertTrue(harness.personalDao.samples.isEmpty())
    }

    /** Перечень уходит соседу весь, а себе — ничего. */
    @Test
    fun `перечень уходит соседу целиком`() = runTest(dispatcher) {
        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        harness.userFoodDao.add(barcode = null, name = "Сыр", kcal100 = 350)
        // Перечень ищет каждую часть и в справочнике — пустом.
        harness.foodDb = FoodDbSource { emptySeed() }
        val vm = screen()
        typed(vm, "кефир 200, сыр 50")
        shared(vm)

        vm.onShareTo("a")
        advanceUntilIdle()

        assertEquals(listOf(Sent("a", "Кефир", 200), Sent("a", "Сыр", 50)), peers.sent)
        assertTrue(harness.diaryDao.entriesOn(harness.today).isEmpty())
    }

    /** Своё блюдо уходит с составом — на отправленный вес: у соседа оно раскроется в продукты. */
    @Test
    fun `блюдо уходит с составом`() = runTest(dispatcher) {
        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        val vm = screen()
        val buckwheat = harness.addEntry("Гречка", grams = 200, meal = MealType.LUNCH, minutesAgo = 20)
        val chicken = harness.addEntry("Куриная грудка", grams = 150, meal = MealType.LUNCH, minutesAgo = 19, kcal100 = 165)
        vm.onSaveDish(listOf(buckwheat, chicken), "Гречка с курицей")
        advanceUntilIdle()
        // Выдача набирается своими продуктами, справочника здесь нет.
        repeat(5) { i -> harness.userFoodDao.add(barcode = null, name = "Гречка с курицей и грибами $i", kcal100 = 150) }
        typed(vm, "гречка с курицей 175")
        shared(vm)

        vm.onShareTo("a")
        advanceUntilIdle()

        val sent = peers.sent.single()
        assertEquals(Sent("a", "Гречка с курицей", 175), sent.copy(parts = null))
        assertEquals(listOf("Гречка" to 100, "Куриная грудка" to 75), assertNotNull(sent.parts).map { it.name to it.grams })
    }

    /** После отправки ✓ снова пишет себе: сосед выбран на одну отправку. */
    @Test
    fun `следующая еда пишется себе`() = runTest(dispatcher) {
        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        val vm = screen()
        typed(vm)
        shared(vm)
        vm.onShareTo("a")
        advanceUntilIdle()

        typed(vm, "кефир 150")
        vm.onSubmit()
        advanceUntilIdle()

        assertEquals(1, peers.sent.size)
        assertEquals(listOf(150), harness.diaryDao.entriesOn(harness.today).map { it.grams })
    }

    /** Сосед ушёл из сети — человеку говорят об этом, а не молчат. */
    @Test
    fun `молчащий сосед не остаётся без ответа`() = runTest(dispatcher) {
        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        peers.reachable = false
        val vm = screen()
        typed(vm)
        shared(vm)

        vm.onShareTo("a")
        advanceUntilIdle()

        assertEquals(
            "Не отправил «Кефир»: Аня сейчас не на связи — телефон далеко или приложение закрыто.",
            vm.state.value.feed.filterIsInstance<FeedItem.Reply>().single().text,
        )
    }

    @Test
    fun `ушло соседу — ответ говорит кому`() = runTest(dispatcher) {
        peers.around.value = listOf(NearbyPerson("a", "Аня"))
        val vm = screen()
        typed(vm)
        shared(vm)

        vm.onShareTo("a")
        advanceUntilIdle()

        assertEquals(
            "Отправил «Кефир» — Аня запишет себе, если согласится.",
            vm.state.value.feed.filterIsInstance<FeedItem.Reply>().single().text,
        )
    }

    /**
     * Приёмник молчит, пока его не дождались, — так ведёт себя сервер на настоящем телефоне.
     * Лента обязана работать и в этом случае: `combine` не отдаёт состояние, пока не отозвался каждый поток.
     */
    @Test
    fun `экран работает пока приёмник и поиск молчат`() = runTest(dispatcher) {
        val silent = object : NearbyPeers {
            override fun serve(): Flow<Unit> = flow { awaitCancellation() }
            override fun look(): Flow<List<NearbyPerson>> = flow { awaitCancellation() }
            override suspend fun send(id: String, food: String, grams: Int, nutriments: Nutriments, parts: List<DishPart>?) = false
        }

        val vm = harness.viewModel(dispatcher, peers = silent).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            advanceUntilIdle()
        }

        assertTrue(vm.state.value.loaded, "лента не дождалась молчащего приёмника и осталась пустой")
    }

    private class FakeNearbyPeers : NearbyPeers {
        val around = MutableStateFlow<List<NearbyPerson>>(emptyList())
        val sent = mutableListOf<Sent>()
        var reachable = true

        /** Сколько раз начинали искать и сколько поисков идёт сейчас. */
        var looks = 0
        var looking = 0

        override fun look(): Flow<List<NearbyPerson>> = around
            .onStart { looks++; looking++ }
            .onCompletion { looking-- }

        override suspend fun send(id: String, food: String, grams: Int, nutriments: Nutriments, parts: List<DishPart>?): Boolean {
            if (!reachable) return false
            sent += Sent(id, food, grams, parts)
            return true
        }
    }

    private data class Sent(val id: String, val food: String, val grams: Int, val parts: List<DishPart>? = null)
}
