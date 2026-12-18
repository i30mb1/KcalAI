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
import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import n7.kcalai.model.ProductOrigin
import n7.kcalai.repositories.FoodDbSource
import n7.kcalai.repositories.RemoteProduct
import n7.kcalai.repositories.RemoteProductSource
import n7.kcalai.resolver.ResolvedItem
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * Вес, дописанный к отсканированному, помнится: в следующий раз сканер и поиск предлагают его,
 * а не сто грамм.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ScannedPortionTest {

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness().apply { foodDb = FoodDbSource { emptySeed() } }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.screen(): DiaryViewModel =
        harness.viewModel(dispatcher).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            advanceUntilIdle()
        }

    private fun DiaryViewModel.offered(): ResolvedItem = assertIs<ComposerRow.Scanned>(state.value.composer).item

    private fun TestScope.scan(vm: DiaryViewModel): ResolvedItem {
        harness.clock.instant += 1.minutes
        vm.onScanned(GTIN)
        advanceUntilIdle()
        return vm.offered()
    }

    /** Отправить; [grams] — дописанный к названию вес, `null` — ничего не дописали. */
    private fun TestScope.record(vm: DiaryViewModel, grams: Int? = null) {
        if (grams != null) vm.onInputChange("${vm.state.value.input}$grams")
        advanceUntilIdle()
        vm.onPickScanned(vm.offered())
        advanceUntilIdle()
    }

    private fun own(servingG: Int? = null) =
        harness.userFoodDao.add(barcode = GTIN, name = "Asia Mix", kcal100 = 100, servingG = servingG)

    @Test
    fun `дописал 200 к отсканированному — следующий скан предлагает 200`() = runTest(dispatcher) {
        own()
        val vm = screen()

        val first = scan(vm)
        assertEquals(100, first.grams)
        assertTrue(first.gramsGuessed)
        record(vm, 200)

        val second = scan(vm)
        assertEquals(200, second.grams)
        assertFalse(second.gramsGuessed, "вес назвал человек — дописывать его не просим")
    }

    @Test
    fun `товар из сети — вес тоже помнится`() = runTest(dispatcher) {
        harness.remote = RemoteProductSource { gtin ->
            RemoteProduct(gtin, "Asia Mix", brand = null, nutriments = Nutriments(100, 100, 100, 100), servingG = null, origin = ProductOrigin.OFF)
        }
        val vm = screen()

        scan(vm)
        record(vm, 200)

        assertEquals(200, scan(vm).grams)
    }

    @Test
    fun `отсканировал и дописал — поиск по названию предлагает тот же вес`() = runTest(dispatcher) {
        own()
        val vm = screen()
        scan(vm)
        record(vm, 200)

        vm.onInputChange("asia")
        advanceUntilIdle()

        assertEquals(200, assertIs<ComposerRow.Results>(vm.state.value.composer).items.single().grams)
    }

    @Test
    fun `набрал вес в строке — сканер предлагает его же`() = runTest(dispatcher) {
        own()
        val vm = screen()
        vm.onInputChange("asia mix 200")
        advanceUntilIdle()
        assertTrue(vm.onSubmit())
        advanceUntilIdle()

        assertEquals(200, scan(vm).grams)
    }

    /** Записано ещё до того, как вес со сканера стал запоминаться. */
    @Test
    fun `продукт уже в дневнике — предлагается вес последней записи`() = runTest(dispatcher) {
        val food = own()
        val old = harness.addEntry("Asia Mix", grams = 150, meal = MealType.LUNCH, daysAgo = 5)
        val recent = harness.addEntry("Asia Mix", grams = 200, meal = MealType.LUNCH, daysAgo = 2)
        listOf(old, recent).forEach {
            harness.diaryDao.delete(it.id)
            harness.diaryDao.insert(it.copy(foodRef = "user:${food.id}"))
        }
        val vm = screen()

        assertEquals(200, scan(vm).grams)
    }

    /** Вес записи — всё съеденное, а не одна порция: умножать его нельзя, иначе порция росла бы с каждым разом. */
    @Test
    fun `две порции в третий раз весят столько же сколько в первый`() = runTest(dispatcher) {
        own()
        val vm = screen()

        val offered = List(3) {
            vm.onInputChange("asia mix 2 порции")
            advanceUntilIdle()
            val item = assertIs<ComposerRow.Results>(vm.state.value.composer).items.single()
            vm.onPick(item)
            advanceUntilIdle()
            item.grams
        }

        assertEquals(listOf(200, 200, 200), offered)
        assertEquals(3, harness.diaryDao.entriesOn(harness.today).size)
    }

    /** Сотню подставили мы: записанная нетронутой, она не становится названной человеком. */
    @Test
    fun `записал не дописав вес — следующий скан снова просит его дописать`() = runTest(dispatcher) {
        own()
        val vm = screen()
        scan(vm)
        record(vm)

        val second = scan(vm)

        assertEquals(100, second.grams)
        assertTrue(second.gramsGuessed)
    }

    @Test
    fun `порция у продукта есть — перебивает её только третий названный вес`() = runTest(dispatcher) {
        own(servingG = 30)
        val vm = screen()

        repeat(3) {
            assertEquals(30, scan(vm).grams)
            record(vm, 200)
        }

        assertEquals(200, scan(vm).grams)
    }

    @Test
    fun `вес не дописан — порция не запоминается`() = runTest(dispatcher) {
        own()
        val vm = screen()

        scan(vm)
        record(vm)

        assertEquals(100, harness.diaryDao.entriesOn(harness.today).single().grams)
        assertTrue(harness.personalDao.samples.isEmpty(), "сотню подставили мы")
    }

    /** Человек выбирал не из выдачи поиска: учить на этом ранжирование нечему. */
    @Test
    fun `ранжирование на отсканированном не учится`() = runTest(dispatcher) {
        own()
        val vm = screen()

        scan(vm)
        record(vm, 200)

        assertEquals(listOf(200), harness.personalDao.samples.map { it.gramsPerUnit })
        assertTrue(harness.personalDao.events.isEmpty())
    }

    @Test
    fun `заново заведённый продукт с тем же кодом помнит вес`() = runTest(dispatcher) {
        val vm = screen()
        val nutriments = Nutriments(100, 100, 100, 100)
        vm.onSaveNewProduct(GTIN, "Asia Mix", nutriments)
        advanceUntilIdle()
        assertEquals(100, vm.offered().grams)
        record(vm, 200)

        vm.onSaveNewProduct(GTIN, "Asia Mix", nutriments)
        advanceUntilIdle()

        assertEquals(200, vm.offered().grams)
    }

    @Test
    fun `похожий с этикетки приходит с личным весом`() = runTest(dispatcher) {
        own()
        val vm = screen()
        scan(vm)
        record(vm, 200)

        vm.onPickLabelMatch(vm.matchLabelName("Asia Mix")!!)
        advanceUntilIdle()

        assertEquals(200, vm.offered().grams)
    }

    @Test
    fun `сканер закрывается когда похожий уже в строке`() = runTest(dispatcher) {
        own()
        val vm = screen()
        val match = vm.matchLabelName("Asia Mix")!!
        vm.onOpenScan()
        advanceUntilIdle()
        val seen = mutableListOf<DiaryUiState>()
        backgroundScope.launch { vm.state.collect { seen += it } }

        vm.onPickLabelMatch(match)
        advanceUntilIdle()

        assertEquals(Overlay.None, vm.state.value.overlay)
        assertTrue(seen.none { it.overlay == Overlay.None && it.input.isEmpty() }, "мелькнул дневник с пустой строкой")
    }

    @Test
    fun `дописал вес в прошлый день — он лёг туда и запомнился`() = runTest(dispatcher) {
        own()
        val vm = screen()
        vm.onSelectDay(harness.today - 1)
        advanceUntilIdle()

        scan(vm)
        record(vm, 200)

        assertEquals(200, harness.diaryDao.entriesOn(harness.today - 1).single().grams)
        assertTrue(harness.diaryDao.entriesOn(harness.today).isEmpty())
        assertEquals(200, scan(vm).grams)
    }

    @Test
    fun `дописал вес к «обычно» — сканер предлагает последний названный`() = runTest(dispatcher) {
        own()
        val vm = screen()
        scan(vm)
        val food = vm.offered().candidate!!
        record(vm, 200)

        harness.clock.instant += 1.minutes
        vm.onChoosePrediction(food.copy(servingG = 200))
        advanceUntilIdle()
        vm.onInputChange("${vm.state.value.input}150")
        advanceUntilIdle()
        assertTrue(vm.onSubmit())
        advanceUntilIdle()

        assertEquals(150, scan(vm).grams)
    }

    private companion object {
        const val GTIN = "4607001771234"
    }
}
