package n7.kcalai.feature.diary

import n7.kcalai.ui.DUST_MS
import kotlinx.coroutines.test.advanceTimeBy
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
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import n7.kcalai.database.feedName
import n7.kcalai.model.FiberTotal
import n7.kcalai.model.Mascot
import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import n7.kcalai.model.fiberSpeech

/**
 * Правка записи: порция и продукт — отдельно, а клетчатку в шапке объясняет Зёрнышко.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EntryEditTest {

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

    /** Удаление видно: шит закрылся, продукт рассыпается — и только потом уходит из дневника. */
    @Test
    fun `удалённое сначала рассыпается потом уходит`() = runTest(dispatcher) {
        val entry = harness.addEntry("Кола", grams = 50, meal = MealType.LUNCH, kcal100 = 42)
        val vm = screen()
        vm.onEditEntry(entry)

        vm.onDeleteEntry(entry)
        runCurrent()

        assertEquals(Overlay.None, vm.state.value.overlay)
        assertEquals(entry.id, vm.state.value.vanishing)
        assertEquals(1, harness.diaryDao.entriesOn(harness.today).size, "ещё на месте — иначе рассыпаться нечему")

        advanceTimeBy(DUST_MS + 1L)
        assertEquals(1, harness.diaryDao.entriesOn(harness.today).size, "рассыпалось — место праха ещё схлопывается")

        advanceUntilIdle()

        assertEquals(null, vm.state.value.vanishing)
        assertEquals(0, harness.diaryDao.entriesOn(harness.today).size)
    }

    /** Имя в шите правки — короткое имя продукта: меняется у всех его записей, и вчерашних тоже. */
    @Test
    fun `новое имя в правке — у всех записей продукта а то же имя ничего не меняет`() = runTest(dispatcher) {
        val yesterday = harness.addEntry("Кола", grams = 330, meal = MealType.LUNCH, daysAgo = 1)
        val today = harness.addEntry("Кола", grams = 50, meal = MealType.LUNCH)
        val vm = screen()

        vm.onSaveEntry(today, grams = 50, meal = MealType.LUNCH, name = "Кола")
        advanceUntilIdle()
        assertNull(harness.diaryDao.findById(today.id)?.shortName, "имя не меняли — своего имени не появилось")

        vm.onSaveEntry(today, grams = 50, meal = MealType.LUNCH, name = "Кола к обеду")
        advanceUntilIdle()

        assertEquals("Кола к обеду", harness.diaryDao.findById(today.id)?.shortName)
        assertEquals("Кола к обеду", harness.diaryDao.findById(yesterday.id)?.shortName)
    }

    /** Длинный товар без своего имени: сохранил порцию с предложенным именем — оно запомнилось, Яйцо больше не скажет. */
    @Test
    fun `сохранение порции запоминает предложенное имя длинного товара`() = runTest(dispatcher) {
        val entry = harness.addEntry("Кешью жареный солёный 150 г, ГОСТ 1234-89", grams = 30, meal = MealType.LUNCH)
        val vm = screen()

        vm.onSaveEntry(entry, grams = 30, meal = MealType.LUNCH, name = portionTitle(entry))
        advanceUntilIdle()

        val saved = harness.diaryDao.findById(entry.id)!!
        assertEquals("Кешью жареный солёный", saved.shortName)
        assertNull(portionNameSpeech(saved))
    }

    /** Короткое имя правится и в правке продукта: ложится у продукта, и шит порции уже с ним. */
    @Test
    fun `короткое имя из правки продукта — у записи и в открытом шите`() = runTest(dispatcher) {
        val entry = harness.addEntry("Высокобелковый Коктейль Со Вкусом Липы И Мелиссы", grams = 200, meal = MealType.LUNCH, kcal100 = 60)
        val vm = screen()
        vm.onEditEntry(entry)
        val per100 = Nutriments(kcal100 = 60, prot100 = 1_000, fat100 = 100, carb100 = 300)

        vm.onCorrectProduct(entry, entry.displayName, per100, shortName = "Протеиновый коктейль")
        advanceUntilIdle()

        assertEquals("Протеиновый коктейль", harness.diaryDao.findById(entry.id)?.shortName)
        assertEquals("Протеиновый коктейль", assertIs<Overlay.EditEntry>(vm.state.value.overlay).entry.feedName)
    }

    /** Сегодня приёмы не называют — и в правке их не выбирают; у прошлого дня выбирают. */
    @Test
    fun `приём пищи выбирают только у прошлого дня`() = runTest(dispatcher) {
        val entry = harness.addEntry("Кола", grams = 50, meal = MealType.LUNCH, kcal100 = 42)
        val vm = screen()

        vm.onEditEntry(entry)
        runCurrent()
        assertEquals(false, assertIs<Overlay.EditEntry>(vm.state.value.overlay).pickMeal)

        vm.onEditEntry(entry.copy(dateEpochDay = entry.dateEpochDay - 1))
        runCurrent()
        assertEquals(true, assertIs<Overlay.EditEntry>(vm.state.value.overlay).pickMeal)
    }

    /** Шит остаётся открытым и показывает уже поправленный продукт: вторая правка сравнивается с ним. */
    @Test
    fun `правка продукта меняет запись и открытый шит а вес остаётся`() = runTest(dispatcher) {
        val entry = harness.addEntry("Псиллиум", grams = 100, meal = MealType.LUNCH, kcal100 = 42)
        val vm = screen()
        vm.onEditEntry(entry)

        vm.onCorrectProduct(
            entry,
            name = "Псиллиум шелуха",
            per100 = Nutriments(kcal100 = 35, prot100 = 290, fat100 = 10, carb100 = 730, fiber100 = 8000),
        )
        advanceUntilIdle()

        val saved = harness.diaryDao.entriesOn(harness.today).single()
        assertEquals("Псиллиум шелуха", saved.displayName)
        assertEquals(35, saved.kcal100)
        assertEquals(8000, saved.fiber100)
        assertEquals(100, saved.grams)
        val open = assertIs<Overlay.EditEntry>(vm.state.value.overlay).entry
        assertEquals("Псиллиум шелуха", open.displayName)
        assertEquals(35, open.kcal100)
        assertEquals(8000, open.fiber100)
    }

    /** Поправил продукт вечером — Яйцо предлагает поделиться: правка ждёт в очереди. Днём — ждёт вечера. */
    @Test
    fun `вечером после правки продукта Яйцо предлагает поделиться`() = runTest(dispatcher) {
        harness.clock.instant = kotlin.time.Instant.parse("2026-10-31T19:30:00Z")
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 0), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        advanceUntilIdle()
        val entry = harness.addEntry("Псиллиум", grams = 100, meal = MealType.LUNCH, kcal100 = 42)

        // Правка легла в очередь вкладов.
        outbox.count = OutboxCount(scans = 0, products = 1)
        vm.onCorrectProduct(entry, entry.displayName, Nutriments(kcal100 = 35, prot100 = 290, fat100 = 10, carb100 = 730, fiber100 = 8500))
        advanceUntilIdle()

        val offer = vm.state.value.feed.filterIsInstance<FeedItem.Outbox>().single()
        assertEquals(1, offer.count.products)
    }

    @Test
    fun `Яйцо говорит о продукте в единственном числе`() {
        assertTrue(outboxOffer(OutboxCount(scans = 0, products = 1)).startsWith("Ты знаешь о 1 продукте больше"))
        assertTrue(outboxOffer(OutboxCount(scans = 0, products = 21)).startsWith("Ты знаешь о 21 продукте больше"))
    }

    @Test
    fun `сохранение порции не трогает цифры продукта`() = runTest(dispatcher) {
        val entry = harness.addEntry("Псиллиум", grams = 100, meal = MealType.LUNCH, kcal100 = 42)
        val vm = screen()

        vm.onSaveEntry(entry, grams = 150, meal = MealType.DINNER)
        advanceUntilIdle()

        val saved = harness.diaryDao.entriesOn(harness.today).single()
        assertEquals(42, saved.kcal100)
        assertNull(saved.fiber100)
        assertEquals(MealType.DINNER, saved.meal)
    }

    @Test
    fun `тап по клетчатке в шапке — Зёрнышко говорит что это клетчатка`() = runTest(dispatcher) {
        val vm = screen()

        vm.onFiberTapped()
        runCurrent()

        val bubble = vm.state.value.speech.single()
        assertEquals(Mascot.GRAIN, bubble.mascot)
        assertTrue("клетчатка" in bubble.text.lowercase())
    }

    @Test
    fun `Зёрнышко называет клетчатку дня и цель`() {
        assertTrue("12 из 25 г" in fiberSpeech(FiberTotal(cg = 1_200, unknown = 0), goalGrams = 25))
    }

    /** Неизвестная клетчатка — не ноль: Зёрнышко не выдумывает «0 из 25». */
    @Test
    fun `неизвестную клетчатку Зёрнышко нулём не называет`() {
        val text = fiberSpeech(FiberTotal(cg = 0, unknown = 1), goalGrams = 25)

        assertFalse("0 из" in text)
        assertTrue("клетчатка" in text.lowercase())
    }
}
