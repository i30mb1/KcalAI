package n7.kcalai.feature.diary

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import n7.kcalai.database.MascotProfileEntity
import n7.kcalai.model.DishPart
import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import n7.kcalai.nearby.OfferPacket
import n7.kcalai.nearby.offerLink
import n7.kcalai.nearby.parseOfferLink
import n7.kcalai.repositories.DaySteps
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * Еда ссылкой — тем, кто не рядом. Уходит через системное «Поделиться», себе не записывается;
 * открытая ссылка встаёт в ленту предложением, как от соседа.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShareLinkTest {

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness()
    private val shared = mutableListOf<String>()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.screen(daySteps: ((Long) -> Flow<DaySteps>)? = null): DiaryViewModel {
        harness.mascotDao.profileRow.value = MascotProfileEntity(name = "Женя", nameAsked = true)
        harness.userFoodDao.add(barcode = null, name = "Кефир", kcal100 = 40)
        repeat(5) { i -> harness.userFoodDao.add(barcode = null, name = "Кефир домашний $i", kcal100 = 50) }
        return harness.viewModel(dispatcher, peers = NoNeighbours, peerOffers = harness.peerOfferDao, daySteps = daySteps).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            backgroundScope.launch { vm.shareTexts.collect { shared += it } }
            advanceUntilIdle()
        }
    }

    @Test
    fun `ссылкой — еда уходит ссылкой а себе не записана`() = runTest(dispatcher) {
        val vm = screen()
        vm.onInputChange("кефир 200")
        advanceUntilIdle()
        vm.onShare()
        runCurrent()

        vm.onShareByLink()
        advanceUntilIdle()

        val text = shared.single()
        val link = assertNotNull(Regex("""https://\S+""").find(text)).value
        val packet = assertNotNull(parseOfferLink(link))
        assertEquals(Triple("Женя", "Кефир", 200), Triple(packet.from, packet.food, packet.grams))
        assertTrue(text.startsWith("Кефир"), "в мессенджере видно, что за еда, и без приложения")
        assertTrue(harness.diaryDao.entriesOn(harness.today).isEmpty())
        assertEquals("", vm.state.value.input)
    }

    /** Перечень — одним сообщением, а не окном «Поделиться» на каждый продукт. */
    @Test
    fun `перечень уходит одним сообщением`() = runTest(dispatcher) {
        harness.userFoodDao.add(barcode = null, name = "Сыр", kcal100 = 350)
        harness.foodDb = n7.kcalai.repositories.FoodDbSource { emptySeed() }
        val vm = screen()
        vm.onInputChange("кефир 200, сыр 50")
        advanceUntilIdle()
        vm.onShare()
        runCurrent()

        vm.onShareByLink()
        advanceUntilIdle()

        val links = Regex("""https://\S+""").findAll(shared.single()).map { assertNotNull(parseOfferLink(it.value)).food }.toList()
        assertEquals(listOf("Кефир", "Сыр"), links)
    }

    @Test
    fun `открыл ссылку — предложение в ленте`() = runTest(dispatcher) {
        val vm = screen()

        vm.onOpenLink(offerLink(dish))
        advanceUntilIdle()

        val offer = vm.state.value.feed.filterIsInstance<FeedItem.Offer>().single()
        assertEquals(Triple("Аня", "Гречка с курицей", 250), Triple(offer.fromName, offer.food, offer.grams))
        assertTrue(harness.diaryDao.entriesOn(harness.today).isEmpty(), "до ответа в дневнике пусто")
    }

    /** Ссылку в чате открывают и второй раз — предложение одно. */
    @Test
    fun `та же ссылка второй раз — предложение одно`() = runTest(dispatcher) {
        val vm = screen()

        vm.onOpenLink(offerLink(dish))
        advanceUntilIdle()
        vm.onOpenLink(offerLink(dish))
        advanceUntilIdle()

        assertEquals(1, vm.state.value.feed.filterIsInstance<FeedItem.Offer>().size)
    }

    /** Telegram открывает ссылку двумя запусками разом — приложение получает её дважды подряд. */
    @Test
    fun `ссылка пришла дважды разом — предложение одно`() = runTest(dispatcher) {
        val vm = screen()

        vm.onOpenLink(offerLink(dish))
        vm.onOpenLink(offerLink(dish))
        advanceUntilIdle()

        assertEquals(1, vm.state.value.feed.filterIsInstance<FeedItem.Offer>().size)
    }

    /** Ответ говорит, что ссылка даёт другу, — а не «Ссылкой: Кефир». */
    @Test
    fun `ответ на ссылку понятен — кому она`() = runTest(dispatcher) {
        val vm = screen()
        vm.onInputChange("кефир 200")
        advanceUntilIdle()
        vm.onShare()
        runCurrent()

        vm.onShareByLink()
        advanceUntilIdle()

        val said = vm.state.value.feed.filterIsInstance<FeedItem.Reply>().single().text
        assertEquals("Дал ссылку на «Кефир» — кому отправишь, тот запишет себе.", said)
    }

    /** Лента — переписка: ответ остаётся там, где сказан, а записанное после него встаёт ниже. */
    @Test
    fun `записал еду после ссылки — она ниже ответа а не над ним`() = runTest(dispatcher) {
        harness.addEntry("Плов", grams = 300, meal = MealType.BREAKFAST, minutesAgo = 5)
        val vm = screen()
        vm.onInputChange("кефир 200")
        advanceUntilIdle()
        vm.onShare()
        runCurrent()
        vm.onShareByLink()
        advanceUntilIdle()

        harness.clock.instant += 1.minutes
        harness.addEntry("Сыр", grams = 50, meal = MealType.BREAKFAST, minutesAgo = 0)
        advanceUntilIdle()

        val talk = vm.state.value.feed.mapNotNull { item ->
            when (item) {
                is FeedItem.Meal -> item.entries.joinToString { it.displayName }
                is FeedItem.Reply -> "ссылка"
                else -> null
            }
        }
        assertEquals(listOf("Плов", "ссылка", "Сыр"), talk)
    }

    /** Еду друга записал — она под его предложением, а не в пузырьке над ним. */
    @Test
    fun `записал еду друга — она ниже предложения`() = runTest(dispatcher) {
        harness.addEntry("Плов", grams = 300, meal = MealType.BREAKFAST, minutesAgo = 5)
        val vm = screen()
        vm.onOpenLink(offerLink(dish))
        advanceUntilIdle()

        harness.clock.instant += 1.minutes
        harness.addEntry("Сыр", grams = 50, meal = MealType.BREAKFAST, minutesAgo = 0)
        advanceUntilIdle()

        val feed = vm.state.value.feed
        val offer = feed.indexOfFirst { it is FeedItem.Offer }
        val meals = feed.withIndex().filter { it.value is FeedItem.Meal }.map { it.index }
        assertEquals(listOf(true, false), meals.map { it < offer })
    }

    /** Новый ответ встаёт в конец ленты — под плашку шагов, а не над ней. */
    @Test
    fun `ответ на ссылку — ниже плашки шагов`() = runTest(dispatcher) {
        harness.addEntry("Плов", grams = 300, meal = MealType.BREAKFAST, minutesAgo = 5)
        val vm = screen(daySteps = { flowOf(DaySteps(phone = 2_000, treadmill = 0)) })
        vm.onInputChange("кефир 200")
        advanceUntilIdle()
        vm.onShare()
        runCurrent()
        vm.onShareByLink()
        advanceUntilIdle()

        val feed = vm.state.value.feed
        val steps = feed.indexOfFirst { it is FeedItem.Steps }
        assertTrue(steps >= 0, "плашка шагов есть")
        assertTrue(feed.indexOfFirst { it is FeedItem.Reply } > steps)
    }

    @Test
    fun `чужая ссылка ничего не делает`() = runTest(dispatcher) {
        val vm = screen()

        vm.onOpenLink("https://example.com/kcalai/e#abc")
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.none { it is FeedItem.Offer })
    }

    private val buckwheat = Nutriments(kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130, fiber100 = 280)
    private val dish = OfferPacket(
        "Аня", "Гречка с курицей", 250, buckwheat,
        parts = listOf(DishPart("Гречка", 150, buckwheat), DishPart("Курица", 100, buckwheat)),
    )

    /** Рядом никого: ссылка не ждёт соседей. */
    private object NoNeighbours : NearbyPeers {
        override fun look(): Flow<List<NearbyPerson>> = emptyFlow()
        override suspend fun send(id: String, food: String, grams: Int, nutriments: Nutriments, parts: List<DishPart>?) = false
    }
}
