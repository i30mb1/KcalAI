package n7.kcalai.feature.diary

import kotlinx.coroutines.CompletableDeferred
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import n7.kcalai.feature.scanner.ScanStep
import n7.kcalai.model.ProductOrigin
import n7.kcalai.repositories.FoodDbSource
import n7.kcalai.repositories.RemoteProduct
import n7.kcalai.repositories.RemoteProductSource
import n7.kcalai.model.EntrySource
import n7.kcalai.model.MealType
import n7.kcalai.mascot.voice.Topic
import n7.kcalai.model.Mascot
import n7.kcalai.database.WriteConsent
import n7.kcalai.database.MascotProfileEntity
import n7.kcalai.mascot.MascotEvent
import n7.kcalai.mascot.CueKind
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.database.Choice
import n7.kcalai.mascot.MascotQuestion
import n7.kcalai.database.Delivery
import n7.kcalai.database.MascotMessageEntity
import kotlinx.coroutines.test.runCurrent

/**
 * Экранная модель дневника глазами человека: что он набрал, что нажал
 * и что после этого стоит в ленте и в дневнике.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DiaryViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val harness = DiaryHarness()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /** Модель с подписчиком на состояние: без него `stateIn` не считает ленту. */
    private fun TestScope.screen(): DiaryViewModel =
        harness.viewModel(dispatcher).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            advanceUntilIdle()
        }

    private fun DiaryViewModel.type(text: String) = onInputChange(text)

    /** Клетчатка цели задаётся вместе с макросами; стёрли — снова считается по калориям. */
    @Test
    fun `цель клетчатки сохраняется вместе с макросами`() = runTest(dispatcher) {
        val vm = screen()

        vm.onSetGoal(kcal = 2_070, prot = 120, fat = 70, carb = 240, fiber = 35)
        advanceUntilIdle()
        assertEquals(35, harness.goalDao.goalFor(harness.today)?.fiber)

        vm.onSetGoal(kcal = 2_070, prot = 120, fat = 70, carb = 240, fiber = null)
        advanceUntilIdle()
        assertEquals(null, harness.goalDao.goalFor(harness.today)?.fiber)
    }

    @Test
    fun `вес из строки ввода записывается тапом по чипсу`() = runTest(dispatcher) {
        val vm = screen()

        vm.type("вес 82,4")
        advanceUntilIdle()
        vm.onLogWeight()
        advanceUntilIdle()

        assertEquals(82_400, harness.bodyMetricDao.weights[harness.today])
        assertEquals("", vm.state.value.input)
        assertTrue(vm.state.value.feed.any { it is FeedItem.WeightLogged })
    }

    /** Помощь с целью начинается с веса, который человек уже писал: «вес 82,4». */
    @Test
    fun `шит цели знает последний записанный вес`() = runTest(dispatcher) {
        harness.bodyMetricDao.weights[harness.today - 3] = 82_400
        harness.bodyMetricDao.weights[harness.today - 9] = 83_100
        val vm = screen()

        assertEquals(82_400, vm.state.value.lastWeightGrams)
    }

    // --- Очередь отправки --------------------------------------------------------------

    /** Вечер: предложение отправить приходит только в это время. */
    private fun evening() {
        harness.clock.instant = Instant.parse("2026-10-31T19:30:00Z")
    }

    /**
     * Предложение отправить — не после каждого продукта: раз в день и вечером, когда за день
     * накопилось. Днём человек записывает еду, и Яйцо с сервером ему мешает.
     */
    @Test
    fun `днём предложение отправить молчит и приходит вечером`() = runTest(dispatcher) {
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 1), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()
        assertTrue(vm.state.value.feed.none { it is FeedItem.Outbox }, "утром — рано")

        evening()
        vm.onResume()
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.any { it is FeedItem.Outbox })
    }

    /** Ответили — до завтра Яйцо про отправку молчит, сколько бы новых продуктов ни завели. */
    @Test
    fun `после ответа новое предложение отправить — только завтра`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 1), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()
        vm.onSendOutbox()
        advanceUntilIdle()

        outbox.count = OutboxCount(scans = 0, products = 1)
        harness.clock.instant += 60.minutes
        vm.onResume()
        advanceUntilIdle()
        assertTrue(vm.state.value.feed.filterIsInstance<FeedItem.Outbox>().all { it.done }, "сегодня уже спрашивали")

        harness.clock.instant += (24 * 60).minutes
        vm.onResume()
        advanceUntilIdle()
        assertTrue(vm.state.value.feed.filterIsInstance<FeedItem.Outbox>().any { !it.done })
    }

    /** «отправить» в строке — предложение сразу, хоть утром и хоть второй раз за день: так его и проверяют. */
    @Test
    fun `«отправить» показывает предложение сразу — и днём`() = runTest(dispatcher) {
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 1), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()

        vm.onInputChange("отправить")
        advanceUntilIdle()
        assertEquals(ComposerRow.Send, vm.state.value.composer)
        vm.onCommand(ComposerRow.Send)
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.any { it is FeedItem.Outbox })
        assertEquals("", vm.state.value.input)
    }

    @Test
    fun `«отправить» когда всё ушло — так и отвечают`() = runTest(dispatcher) {
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 0), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()

        vm.onInputChange("отправить")
        vm.onSubmit()
        advanceUntilIdle()

        assertEquals("Пока отправлять нечего. Заведёшь продукт со штрих-кодом — предложу.", vm.state.value.feed.filterIsInstance<FeedItem.Reply>().single().text)
    }

    @Test
    fun `без сервера слово «отправить» не команда`() = runTest(dispatcher) {
        val vm = harness.viewModel(dispatcher).also { backgroundScope.launch { it.state.collect {} } }
        vm.onInputChange("отправить")
        advanceUntilIdle()

        assertFalse(vm.state.value.composer is ComposerRow.Send)
    }

    /**
     * «Не отправлено на сервер… Отправить» — предложение, которое обязано
     * сработать. Пока сервер не отвечает, кнопка кончилась бы «сервер не ответил»,
     * и пузырёк был бы только шумом в ленте.
     */
    @Test
    fun `пузырёк про отправку молчит пока сервер не отвечает`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 2, products = 1), serverUp = false)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.none { it is FeedItem.Outbox })
    }

    @Test
    fun `пузырёк про отправку появляется когда сервер отвечает`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 2, products = 1), serverUp = false)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        advanceUntilIdle()

        // Сервер поднялся, пока экран был в фоне: возвращение на экран это замечает.
        outbox.serverUp = true
        vm.onResume()
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.any { it is FeedItem.Outbox })
    }

    /** Лента — переписка: пузырёк с «Отправить» не пропадает, кнопка гаснет, ответ встаёт под ним. */
    @Test
    fun `после «Отправить» пузырёк остаётся с погасшей кнопкой а ответ — под ним`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 2, products = 1), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()

        vm.onSendOutbox()
        vm.onSendOutbox()
        advanceUntilIdle()

        val feed = vm.state.value.feed
        val sent = feed.filterIsInstance<FeedItem.Outbox>().single()
        assertTrue(sent.done)
        val reply = feed.filterIsInstance<FeedItem.Reply>().single()
        assertTrue(feed.indexOf(sent) < feed.indexOf(reply))
        assertEquals(1, outbox.sends, "второй тап второй раз не отправляет")
    }

    /** Отправили — предложение и «Отправлено на сервер» уже просто переписка: корзинка убирает обоих. */
    @Test
    fun `отправленное предложение и ответ про отправку убирает корзинка`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 2, products = 1), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()
        vm.onSendOutbox()
        advanceUntilIdle()

        vm.onHideReply(vm.state.value.feed.filterIsInstance<FeedItem.Outbox>().single())
        vm.onHideReply(vm.state.value.feed.filterIsInstance<FeedItem.Reply>().single())
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.none { it is FeedItem.Outbox || it is FeedItem.Reply })
    }

    /** «Не сейчас» — тоже ответ: отклонённое предложение корзинка убирает, а снова его не предложат. */
    @Test
    fun `отклонённое предложение убирает корзинка`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 2), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()
        vm.onDeclineOutbox()
        advanceUntilIdle()

        vm.onHideReply(vm.state.value.feed.filterIsInstance<FeedItem.Outbox>().single())
        vm.onResume()
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.none { it is FeedItem.Outbox })
    }

    /** Предложение без ответа ждёт его — как вопрос персонажа: убрать его можно только ответом. */
    @Test
    fun `предложение без ответа корзинкой не убирается`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 2), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()

        vm.onHideReply(vm.state.value.feed.filterIsInstance<FeedItem.Outbox>().single())
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.any { it is FeedItem.Outbox })
    }

    /**
     * Предложение говорит Яйцо: поделиться тем, что человек знает о продуктах.
     * В очереди и новые продукты, и поправки к уже известным — «нет в базе» было бы неправдой.
     */
    @Test
    fun `Яйцо предлагает поделиться знаниями о продуктах`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 2), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()

        val offer = vm.state.value.feed.filterIsInstance<FeedItem.Outbox>().single()
        assertEquals(Mascot.EGG, speakerOf(offer))
        assertEquals(
            "Ты знаешь о 2 продуктах больше общей базы. Поделимся, чтобы и другие находили их по коду?",
            outboxOffer(offer.count),
        )
    }

    /** «Не сейчас» — тоже ответ: пузырёк остаётся с отмеченным выбором, ничего не уходит. */
    @Test
    fun `«Не сейчас» оставляет предложение в ленте отмеченным и ничего не шлёт`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 2), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()

        vm.onDeclineOutbox()
        vm.onDeclineOutbox()
        advanceUntilIdle()

        val declined = vm.state.value.feed.filterIsInstance<FeedItem.Outbox>().single()
        assertTrue(declined.declined)
        assertEquals(0, outbox.sends)
        assertEquals(OutboxCount(scans = 0, products = 2), outbox.declined)
    }

    /** Отказ держится: те же продукты второй раз не предлагаются, новый — повод спросить снова. */
    @Test
    fun `отклонённое не предлагается снова пока не появится новый продукт`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 2), serverUp = true)
        outbox.declined = OutboxCount(scans = 0, products = 2)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.none { it is FeedItem.Outbox })

        outbox.count = OutboxCount(scans = 0, products = 3)
        vm.onResume()
        advanceUntilIdle()

        assertEquals(3, vm.state.value.feed.filterIsInstance<FeedItem.Outbox>().single().count.products)
    }

    /** Персонажи говорят по одному: пока вопрос ждёт ответа, предложение отправить ждёт с ним. */
    @Test
    fun `предложение отправить молчит пока вопрос персонажа ждёт ответа`() = runTest(dispatcher) {
        harness.mascotDao.insert(
            MascotMessageEntity(
                mascot = Mascot.EGG,
                topic = MascotQuestion.NAME.topic,
                text = MascotQuestion.NAME.text,
                lineIds = "",
                delivery = Delivery.FEED,
                dateEpochDay = harness.today,
                createdAt = harness.clock.now().toEpochMilliseconds(),
            )
        )
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 2), serverUp = true)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.none { it is FeedItem.Outbox })
    }

    /** В сборке для людей фоновой отправки нет: обещать «отправлю сам» нельзя. */
    @Test
    fun `без фоновой отправки молчащий сервер — повод спросить ещё раз — не обещание`() = runTest(dispatcher) {
        evening()
        val outbox = FakeOutbox(OutboxCount(scans = 0, products = 1), serverUp = true, retriesInBackground = false)
        val vm = harness.viewModel(dispatcher, outbox).also { backgroundScope.launch { it.state.collect {} } }
        vm.onResume()
        advanceUntilIdle()

        outbox.serverUp = false
        vm.onSendOutbox()
        advanceUntilIdle()

        val reply = vm.state.value.feed.filterIsInstance<FeedItem.Reply>().single()
        assertEquals("Не дозвонился до общей базы. Спрошу ещё раз позже.", reply.text)
    }

    // --- «Обед был?» ----------------------------------------------------------------------

    /** Вопрос про пропущенный обед — тоже реплика переписки: ответ его не стирает. */
    @Test
    fun `ответ на пропущенный обед остаётся в ленте отмеченным второй тап ничего не пишет`() = runTest(dispatcher) {
        val afternoon = DiaryHarness(now = "2026-10-31T16:00:00Z")
        repeat(6) { day -> afternoon.addEntry("Гречка", 200, MealType.LUNCH, minutesAgo = 180, daysAgo = day + 1) }
        afternoon.mascotDao.upsertProfile(MascotProfileEntity(name = "Женя", nameAsked = true, consent = WriteConsent.ALLOWED))
        val vm = afternoon.viewModel(dispatcher).also { backgroundScope.launch { it.state.collect {} } }
        advanceUntilIdle()
        val gap = vm.state.value.feed.filterIsInstance<FeedItem.Gap>().single()
        val candidate = gap.gap.suggestions.first()

        vm.onPickGap(gap, candidate)
        vm.onPickGap(gap, candidate)
        advanceUntilIdle()

        val answered = vm.state.value.feed.filterIsInstance<FeedItem.Gap>().single()
        assertEquals(candidate, answered.picked)
        assertEquals(listOf(MealType.LUNCH), afternoon.diaryDao.day(afternoon.today).map { it.meal })
    }

    /** Об обеде уже написали в шторку: то же сообщение лежит в ленте, и второго «Обед был?» под ним не нужно. */
    @Test
    fun `об обеде уже писали — вместо второго вопроса варианты под тем сообщением`() = runTest(dispatcher) {
        val afternoon = DiaryHarness(now = "2026-10-31T16:00:00Z")
        repeat(6) { day -> afternoon.addEntry("Гречка", 200, MealType.LUNCH, minutesAgo = 180, daysAgo = day + 1) }
        afternoon.mascotDao.upsertProfile(MascotProfileEntity(name = "Женя", nameAsked = true, consent = WriteConsent.ALLOWED))
        afternoon.mascotDao.insert(afternoon.message(Mascot.EGG, "Где обед?").copy(topic = Topic.MISSED_MEAL.name))
        val vm = afternoon.viewModel(dispatcher).also { backgroundScope.launch { it.state.collect {} } }
        advanceUntilIdle()

        val feed = vm.state.value.feed
        val gap = feed.filterIsInstance<FeedItem.Gap>().single()
        assertEquals(Mascot.EGG, gap.told, "спросило Яйцо — варианты тоже его")
        assertEquals(feed.indexOfFirst { it is FeedItem.Said } + 1, feed.indexOf(gap))
    }

    // --- Холодный старт ------------------------------------------------------------------

    /**
     * Пока база не ответила, дня ещё нет — и рисовать вместо него пустой день
     * нельзя. Раньше на каждом холодном старте полсекунды висело «0 съедено»
     * и «Цель на сегодня не задана», а потом настоящие записи выпрыгивали
     * с анимацией, будто их только что добавили.
     */
    @Test
    fun `пока день не прочитан из базы лента не выдумывает пустой день`() = runTest(dispatcher) {
        harness.addEntry("Гречка отварная", grams = 200, meal = n7.kcalai.model.MealType.LUNCH)
        harness.diaryDao.holdDay()
        val vm = screen()

        assertFalse(vm.state.value.loaded)
        assertTrue(vm.state.value.feed.isEmpty())

        harness.diaryDao.releaseDay()
        advanceUntilIdle()

        assertTrue(vm.state.value.loaded)
        assertTrue(vm.state.value.feed.any { it is FeedItem.Meal })
        assertTrue(vm.state.value.feed.none { it is FeedItem.Summary })
    }

    // --- Отмена удаления ------------------------------------------------------------------

    /**
     * Удаление идёт без вопроса «вы уверены?», и это правильно — но только пока
     * ошибку можно отменить. Без отмены случайный тап стирает запись насовсем.
     */
    @Test
    fun `удалённую запись возвращает «Вернуть» — та же запись на том же месте`() = runTest(dispatcher) {
        val entry = harness.addEntry("Гречка отварная", grams = 200, meal = n7.kcalai.model.MealType.LUNCH)
        val vm = screen()

        vm.onDeleteEntry(entry)
        advanceUntilIdle()

        assertTrue(harness.diaryDao.entriesOn(harness.today).isEmpty())
        val deleted = vm.state.value.feed.filterIsInstance<FeedItem.Deleted>().single()
        assertEquals(listOf(entry), deleted.entries)
        assertFalse(deleted.restored)

        vm.onUndoDelete(deleted)
        advanceUntilIdle()

        assertEquals(listOf(entry), harness.diaryDao.entriesOn(harness.today))
    }

    /** Лента — переписка: «Удалил…» остаётся в ней, а «Вернуть» гаснет и второй раз не срабатывает. */
    @Test
    fun `после «Вернуть» реплика остаётся с погасшей кнопкой и второй тап запись не дублирует`() = runTest(dispatcher) {
        val entry = harness.addEntry("Гречка отварная", grams = 200, meal = n7.kcalai.model.MealType.LUNCH)
        val vm = screen()
        vm.onDeleteEntry(entry)
        advanceUntilIdle()
        val deleted = vm.state.value.feed.filterIsInstance<FeedItem.Deleted>().single()

        vm.onUndoDelete(deleted)
        vm.onUndoDelete(deleted)
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.filterIsInstance<FeedItem.Deleted>().single().restored)
        assertEquals(listOf(entry), harness.diaryDao.entriesOn(harness.today))
    }

    /** Удалил несколько подряд — одна реплика на всё, и «Вернуть» возвращает всё разом. */
    @Test
    fun `удаления за пять минут — одна реплика и «Вернуть» возвращает всё`() = runTest(dispatcher) {
        val buckwheat = harness.addEntry("Гречка отварная", grams = 200, meal = n7.kcalai.model.MealType.LUNCH)
        val nuts = harness.addEntry("Орех", grams = 11, meal = n7.kcalai.model.MealType.LUNCH)
        val vm = screen()

        vm.onDeleteEntry(buckwheat)
        advanceUntilIdle()
        harness.clock.instant += 4.minutes
        vm.onDeleteEntry(nuts)
        advanceUntilIdle()

        val deleted = vm.state.value.feed.filterIsInstance<FeedItem.Deleted>().single()
        assertEquals(listOf(buckwheat, nuts), deleted.entries)
        vm.onUndoDelete(deleted)
        advanceUntilIdle()
        assertEquals(setOf(buckwheat, nuts), harness.diaryDao.entriesOn(harness.today).toSet())
    }

    @Test
    fun `удаление позже пяти минут — своя реплика`() = runTest(dispatcher) {
        val buckwheat = harness.addEntry("Гречка отварная", grams = 200, meal = n7.kcalai.model.MealType.LUNCH)
        val nuts = harness.addEntry("Орех", grams = 11, meal = n7.kcalai.model.MealType.LUNCH)
        val vm = screen()

        vm.onDeleteEntry(buckwheat)
        advanceUntilIdle()
        harness.clock.instant += 6.minutes
        vm.onDeleteEntry(nuts)
        advanceUntilIdle()

        assertEquals(2, vm.state.value.feed.filterIsInstance<FeedItem.Deleted>().size)
    }

    /** «Удалил…» убирается корзинкой, как другие реплики. */
    @Test
    fun `реплику про удаление убирает корзинка`() = runTest(dispatcher) {
        val entry = harness.addEntry("Гречка отварная", grams = 200, meal = n7.kcalai.model.MealType.LUNCH)
        val vm = screen()
        vm.onDeleteEntry(entry)
        advanceUntilIdle()

        vm.onHideReply(vm.state.value.feed.filterIsInstance<FeedItem.Deleted>().single())
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.none { it is FeedItem.Deleted })
    }

    /**
     * Номер следующей реплики не вправе совпасть с номером уже стоящей:
     * `LazyColumn` на повторном ключе падает.
     */
    @Test
    fun `ключи реплик не повторяются после отмены удаления`() = runTest(dispatcher) {
        val entry = harness.addEntry("Яйцо", grams = 120, meal = n7.kcalai.model.MealType.BREAKFAST)
        val vm = screen()

        vm.onDeleteEntry(entry)
        advanceUntilIdle()
        vm.type("вес 82,4")
        vm.onLogWeight()
        advanceUntilIdle()
        vm.onUndoDelete(vm.state.value.feed.filterIsInstance<FeedItem.Deleted>().single())
        advanceUntilIdle()
        vm.type("вес 82,2")
        vm.onLogWeight()
        advanceUntilIdle()

        val keys = vm.state.value.feed.map { it.key }
        assertEquals(keys.distinct(), keys)
    }

    // --- ✓ на клавиатуре --------------------------------------------------------------------

    @Test
    fun `✓ на клавиатуре записывает вес как тап по чипсу`() = runTest(dispatcher) {
        val vm = screen()

        vm.type("вес 82,4")
        advanceUntilIdle()
        vm.onSubmit()
        advanceUntilIdle()

        assertEquals(82_400, harness.bodyMetricDao.weights[harness.today])
        assertEquals("", vm.state.value.input)
    }

    /** После скана человек дописывает вес и жмёт ✓ — это и есть «добавить». */
    @Test
    fun `✓ на клавиатуре добавляет отсканированный товар с набранным весом`() = runTest(dispatcher) {
        harness.userFoodDao.add(barcode = GTIN, name = "Сыр", kcal100 = 350)
        val vm = screen()

        vm.onScanned(GTIN)
        advanceUntilIdle()
        vm.type(vm.state.value.input + "50")
        advanceUntilIdle()
        vm.onSubmit()
        advanceUntilIdle()

        val added = harness.diaryDao.entriesOn(harness.today).single()
        assertEquals("Сыр", added.displayName)
        assertEquals(50, added.grams)
        assertEquals("", vm.state.value.input)
    }

    /** Шесть своих продуктов: выдача набирается ими, и поиск не идёт в справочник, которого здесь нет. */
    private fun ownBuckwheat() = repeat(6) { i ->
        harness.userFoodDao.add(barcode = null, name = "Гречка $i", kcal100 = 110)
    }

    /** Отправить — значит принять то, что стоит первым чипсом над кнопкой. */
    @Test
    fun `✓ записывает первый вариант выдачи`() = runTest(dispatcher) {
        ownBuckwheat()
        val vm = screen()

        vm.type("гречка 200")
        advanceUntilIdle()
        val first = assertIs<ComposerRow.Results>(vm.state.value.composer).items.first()
        assertTrue(vm.onSubmit())
        advanceUntilIdle()

        val added = harness.diaryDao.entriesOn(harness.today).single()
        assertEquals(first.candidate?.displayName, added.displayName)
        assertEquals(200, added.grams)
        assertEquals("", vm.state.value.input)
    }

    /** Поиск идёт с паузой, и чипсы ещё про «гречка 20»: записать надо то, что набрано. */
    @Test
    fun `✓ раньше ответа поиска ждёт его — не берёт чипсы прошлой строки`() = runTest(dispatcher) {
        ownBuckwheat()
        val vm = screen()

        vm.type("гречка 20")
        advanceUntilIdle()
        vm.type("гречка 200")
        assertTrue(vm.onSubmit())
        advanceUntilIdle()

        assertEquals(listOf(200), harness.diaryDao.entriesOn(harness.today).map { it.grams })
        assertEquals("", vm.state.value.input)
    }

    @Test
    fun `строка изменённая после ✓ не записывается`() = runTest(dispatcher) {
        ownBuckwheat()
        val vm = screen()

        vm.type("гречка 200")
        assertTrue(vm.onSubmit())
        vm.type("гречка 300")
        advanceUntilIdle()

        assertTrue(harness.diaryDao.entriesOn(harness.today).isEmpty())
        assertEquals("гречка 300", vm.state.value.input)
    }

    /** «200» — начало «200 г гречки»: блюда в строке ещё нет. */
    @Test
    fun `✓ на строке без букв ничего не записывает`() = runTest(dispatcher) {
        ownBuckwheat()
        val vm = screen()

        vm.type("200")
        advanceUntilIdle()

        assertFalse(vm.onSubmit())
        advanceUntilIdle()
        assertTrue(harness.diaryDao.entriesOn(harness.today).isEmpty())
        assertEquals("200", vm.state.value.input)
    }

    @Test
    fun `✓ на то чего нет ничего не записывает`() = runTest(dispatcher) {
        val vm = screen()

        vm.type("хрючево")
        advanceUntilIdle()

        assertFalse(vm.onSubmit())
        assertTrue(harness.diaryDao.entriesOn(harness.today).isEmpty())
        assertEquals("хрючево", vm.state.value.input)
    }

    // --- «Ничего не нашлось» ----------------------------------------------------------------

    /**
     * «200» — это начало «200 г гречки», а не блюдо, и случайная точка — тоже
     * не блюдо. Отвечать на них «ничего не нашлось» значит перебивать человека
     * на полуслове.
     */
    @Test
    fun `строка без единой буквы — ещё не блюдо и «не нашлось» не появляется`() = runTest(dispatcher) {
        val vm = screen()

        listOf("200", ".", "2,5").forEach { text ->
            vm.type(text)
            advanceUntilIdle()
            assertTrue(vm.state.value.feed.none { it is FeedItem.NotFound }, "на «$text»")
        }

        vm.type("кюфта")
        advanceUntilIdle()
        assertTrue(vm.state.value.feed.any { it is FeedItem.NotFound })
    }

    // --- Съёмка: от кода до карточки — одно окно ---------------------------------------------

    /**
     * Поиск идёт до сети и может занять секунды. Раньше окно закрывалось сразу,
     * на это время мелькал дневник, а при промахе открывалось второе окно со своей
     * камерой. Теперь окно ждёт ответа открытым.
     */
    @Test
    fun `пока товар ищется по коду окно съёмки открыто а нашёлся — закрывается`() = runTest(dispatcher) {
        harness.userFoodDao.add(barcode = GTIN, name = "Сыр", kcal100 = 350)
        val network = CompletableDeferred<Unit>()
        harness.userFoodDao.slowLookup = network
        val vm = screen()

        vm.onOpenScan()
        vm.onScanned(GTIN)
        advanceUntilIdle()
        assertEquals(Overlay.Scan(ScanStep.Searching(GTIN)), vm.state.value.overlay)

        network.complete(Unit)
        advanceUntilIdle()
        assertEquals(Overlay.None, vm.state.value.overlay)
        assertEquals("Сыр ", vm.state.value.input)
    }

    @Test
    fun `кода нет в базе — то же окно переходит к карточке нового продукта`() = runTest(dispatcher) {
        val vm = screen()

        vm.onOpenScan()
        vm.onScanned(UNKNOWN_GTIN)
        advanceUntilIdle()

        assertEquals(Overlay.Scan(ScanStep.NewProduct(UNKNOWN_GTIN)), vm.state.value.overlay)
    }

    /**
     * Сеть знает товар только по названию — КБЖУ на пачке никто не вбил.
     * Карточка открывается уже подписанной: вписывать название не нужно,
     * а справочник по нему предложит похожий.
     */
    @Test
    fun `товар известен только по названию — карточка нового продукта открывается с ним`() = runTest(dispatcher) {
        harness.foodDb = FoodDbSource { emptySeed() }
        harness.remote = RemoteProductSource { gtin ->
            RemoteProduct(gtin, "Творог 5%", brand = "Простоквашино", nutriments = null, servingG = null, origin = ProductOrigin.OFF)
        }
        val vm = screen()

        vm.onOpenScan()
        vm.onScanned(UNKNOWN_GTIN)
        advanceUntilIdle()

        assertEquals(Overlay.Scan(ScanStep.NewProduct(UNKNOWN_GTIN, name = "Простоквашино Творог 5%")), vm.state.value.overlay)
    }

    /** Человек передумал и закрыл окно, пока шёл поиск, — промах не открывает его снова. */
    @Test
    fun `окно закрыли посреди поиска — карточка нового продукта сама не открывается`() = runTest(dispatcher) {
        val network = CompletableDeferred<Unit>()
        harness.userFoodDao.slowLookup = network
        val vm = screen()

        vm.onOpenScan()
        vm.onScanned(UNKNOWN_GTIN)
        advanceUntilIdle()
        vm.onDismissOverlay()
        network.complete(Unit)
        advanceUntilIdle()

        assertEquals(Overlay.None, vm.state.value.overlay)
    }

    /**
     * У развесного и домашнего кода нет. Кнопка в строке ввода одна — сканер, —
     * и карточка открывается из него же, в том же окне.
     */
    @Test
    fun `«нет штрих-кода» в сканере переводит то же окно к карточке нового продукта`() = runTest(dispatcher) {
        val vm = screen()

        vm.onOpenScan()
        vm.onNoBarcode()
        advanceUntilIdle()

        assertEquals(Overlay.Scan(ScanStep.NewProduct(gtin = null)), vm.state.value.overlay)
    }

    /**
     * Камера прочла код в ту же секунду, что человек нажал «нет штрих-кода».
     * Код побеждает: найдётся товар — карточка не нужна, нет — она откроется
     * сама, уже с кодом.
     */
    @Test
    fun `«нет штрих-кода» посреди поиска по коду ничего не меняет`() = runTest(dispatcher) {
        val network = CompletableDeferred<Unit>()
        harness.userFoodDao.slowLookup = network
        val vm = screen()

        vm.onOpenScan()
        vm.onScanned(UNKNOWN_GTIN)
        vm.onNoBarcode()
        advanceUntilIdle()
        assertEquals(Overlay.Scan(ScanStep.Searching(UNKNOWN_GTIN)), vm.state.value.overlay)

        network.complete(Unit)
        advanceUntilIdle()
        assertEquals(Overlay.Scan(ScanStep.NewProduct(UNKNOWN_GTIN)), vm.state.value.overlay)
    }

    // --- Свой продукт из ненайденного слова -------------------------------------------------

    @Test
    fun `не нашлось — добавить открывает форму с уже вписанным названием`() = runTest(dispatcher) {
        val vm = screen()

        vm.onAddProduct("мамин пирог")
        advanceUntilIdle()

        assertEquals(Overlay.AddProduct(NewProductForm(name = "Мамин пирог")), vm.state.value.overlay)
    }

    /** Камера включается только ради кода и возвращает к форме, не потеряв набранного. */
    @Test
    fun `штрих-код в форме снимается камерой и встаёт в поле`() = runTest(dispatcher) {
        val vm = screen()
        val typed = NewProductForm(name = "Творог", kcal = "121")
        vm.onAddProduct("творог")
        vm.onProductForm(typed)

        vm.onScanProductCode()
        advanceUntilIdle()
        assertEquals(Overlay.AddProduct(typed, scanning = true), vm.state.value.overlay)

        vm.onProductCode(GTIN)
        advanceUntilIdle()
        assertEquals(Overlay.AddProduct(typed.copy(barcode = GTIN)), vm.state.value.overlay)
    }

    @Test
    fun `передумал снимать код — форма как была`() = runTest(dispatcher) {
        val vm = screen()
        vm.onAddProduct("мамин пирог")
        vm.onScanProductCode()

        vm.onCancelProductCode()
        advanceUntilIdle()

        assertEquals(Overlay.AddProduct(NewProductForm(name = "Мамин пирог")), vm.state.value.overlay)
    }

    /** Тот же путь, что после карточки сканера: продукт в строке ввода, чипс ждёт веса. */
    @Test
    fun `сохранённый продукт встаёт в строку ввода`() = runTest(dispatcher) {
        val vm = screen()
        vm.onAddProduct("мамин пирог")
        vm.onProductForm(NewProductForm(name = "Мамин пирог", kcal = "320", prot = "6,5", fat = "14", carb = "42"))

        vm.onSaveAddedProduct()
        advanceUntilIdle()

        assertEquals(Overlay.None, vm.state.value.overlay)
        assertEquals("Мамин пирог ", vm.state.value.input)
    }

    /** Короткое имя из формы — у своего продукта: его и покажет лента. */
    @Test
    fun `короткое имя из формы сохраняется у продукта`() = runTest(dispatcher) {
        val vm = screen()
        vm.onAddProduct("сгущёнка")
        vm.onProductForm(NewProductForm(name = "Сгущённое молоко цельное с сахаром ГОСТ 31688-2012, 380 г", kcal = "320", prot = "7,2", fat = "8,5", carb = "56", shortName = "Сгущёнка"))

        vm.onSaveAddedProduct()
        advanceUntilIdle()

        assertEquals("Сгущёнка", harness.userFoodDao.all().single().shortName)
    }

    @Test
    fun `незаполненную форму не сохранить`() = runTest(dispatcher) {
        val vm = screen()
        vm.onAddProduct("мамин пирог")

        vm.onSaveAddedProduct()
        advanceUntilIdle()

        assertEquals(Overlay.AddProduct(NewProductForm(name = "Мамин пирог")), vm.state.value.overlay)
    }

    // --- Похожий продукт по названию с пачки ----------------------------------------------

    @Test
    fun `название с пачки находит продукт в справочнике`() = runTest(dispatcher) {
        harness.userFoodDao.add(barcode = null, name = "Творог 5%", kcal100 = 121)
        val vm = screen()

        assertEquals("Творог 5%", vm.matchLabelName("Творог 5%")?.displayName)
    }

    /** Поиск — подсказка к карточке, и его сбой не роняет съёмку: карточка просто без подсказки. */
    @Test
    fun `сбой справочника — похожего просто нет`() = runTest(dispatcher) {
        val vm = screen()

        assertEquals(null, vm.matchLabelName("Кефир 1%"))
    }

    /**
     * Взятый похожий не сохраняется как новый продукт: числа у него справочные,
     * а не с этой пачки. Он встаёт в строку ввода, как найденное по коду, и ждёт веса.
     */
    @Test
    fun `взятый похожий закрывает окно и ждёт веса в строке ввода`() = runTest(dispatcher) {
        val curd = harness.userFoodDao.add(barcode = null, name = "Творог 5%", kcal100 = 121)
        val vm = screen()
        vm.onOpenScan()
        vm.onScanned(UNKNOWN_GTIN)
        advanceUntilIdle()
        val found = vm.matchLabelName("Творог 5%")!!

        vm.onPickLabelMatch(found)
        advanceUntilIdle()

        assertEquals(Overlay.None, vm.state.value.overlay)
        assertEquals("Творог 5% ", vm.state.value.input)
        val row = vm.state.value.composer as ComposerRow.Scanned
        assertEquals(EntrySource.VISION, row.item.source)
        assertEquals(found, row.item.candidate)
        assertEquals(listOf(curd), harness.userFoodDao.all(), "нового продукта не заводится")
    }

    private companion object {
        const val GTIN = "4607001771234"

        /** Код с верной контрольной цифрой, которого нет ни в одной базе. */
        const val UNKNOWN_GTIN = "4600000000008"
    }

    // --- Персонажи пишут и спрашивают -------------------------------------------------

    @Test
    fun `сообщение из шторки стоит в ленте своего дня`() = runTest(dispatcher) {
        harness.mascotDao.insert(harness.message(Mascot.GRAIN, "Уже три часа без еды!", minutesAgo = 20))
        val vm = screen()

        val said = vm.state.value.feed.filterIsInstance<FeedItem.Said>().single()
        assertEquals("Уже три часа без еды!", said.text)
        assertEquals(Mascot.GRAIN, said.mascot)
    }

    @Test
    fun `пустой день — имя ещё не спрашивают`() = runTest(dispatcher) {
        val vm = screen()

        assertTrue(vm.state.value.feed.none { it is FeedItem.Ask })
    }

    /** Персонажи говорят по одному: на запись — вопрос, и облачко поверх него молчит. */
    @Test
    fun `на первую запись Яйцо спрашивает имя — и облачка поверх нет`() = runTest(dispatcher) {
        val vm = screen()

        vm.onPickPrediction(harness.kefir)
        runCurrent()

        val ask = vm.state.value.feed.filterIsInstance<FeedItem.Ask>().single()
        assertEquals(MascotQuestion.NAME, ask.question)
        assertNull(ask.choice)
        assertTrue(vm.state.value.speech.isEmpty(), "облачко молчит, пока звучит вопрос")
        assertEquals(CueKind.PROUD, vm.state.value.cue?.kind)
    }

    /** Лента — переписка: отвеченный вопрос остаётся в ней, кнопки только гаснут. */
    @Test
    fun `«Не скажу» — вопрос остаётся в ленте с ответом`() = runTest(dispatcher) {
        val vm = screen()
        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()

        vm.onAnswerName(null)
        advanceUntilIdle()

        assertEquals(Choice.NO, vm.state.value.feed.filterIsInstance<FeedItem.Ask>().single().choice)
        assertEquals(true, harness.mascotDao.profileRow.value?.nameAsked)
    }

    @Test
    fun `имя сохраняется вопрос остаётся и Яйцо отвечает под ним`() = runTest(dispatcher) {
        val vm = screen()
        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()

        vm.onAnswerName("  Женя ")
        advanceUntilIdle()

        assertEquals("Женя", harness.mascotDao.profileRow.value?.name)
        val feed = vm.state.value.feed
        val ask = feed.filterIsInstance<FeedItem.Ask>().single()
        assertEquals(Choice.YES, ask.choice)
        val thanks = feed.filterIsInstance<FeedItem.Said>().single()
        assertEquals(Mascot.EGG, thanks.mascot)
        assertTrue("Женя" in thanks.text, thanks.text)
        assertTrue(feed.indexOf(ask) < feed.indexOf(thanks), "ответ Яйца — под вопросом")
    }

    @Test
    fun `разрешение писать Зёрнышко спрашивает со второй записи когда имя уже знает`() = runTest(dispatcher) {
        harness.mascotDao.upsertProfile(MascotProfileEntity(name = "Женя", nameAsked = true))
        val vm = screen()

        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()
        assertTrue(vm.state.value.feed.none { it is FeedItem.Ask }, "одна запись — ещё рано")

        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()

        assertEquals(MascotQuestion.WRITE, vm.state.value.feed.filterIsInstance<FeedItem.Ask>().single().question)
    }

    /** Кнопка погасла не только на экране: второй тап, успевший раньше, телефон не спрашивает. */
    @Test
    fun `«Пишите» спрашивает телефон один раз даже если тапнуть дважды`() = runTest(dispatcher) {
        val vm = askedToWrite()
        val requests = mutableListOf<Unit>()
        backgroundScope.launch { vm.notificationRequests.collect { requests += it } }

        vm.onAnswerWrite(allow = true)
        vm.onAnswerWrite(allow = true)
        advanceUntilIdle()

        assertEquals(1, requests.size)
        assertEquals(WriteConsent.ALLOWED, harness.mascotDao.profileRow.value?.consent)
        assertEquals(Choice.YES, vm.state.value.feed.filterIsInstance<FeedItem.Ask>().single().choice)

        vm.onNotificationsResult(granted = true)
        advanceUntilIdle()

        assertEquals(Mascot.GRAIN, vm.state.value.feed.filterIsInstance<FeedItem.Said>().single().mascot)
    }

    @Test
    fun `«Не надо» — вопрос остаётся с ответом и больше не задаётся`() = runTest(dispatcher) {
        val vm = askedToWrite()

        vm.onAnswerWrite(allow = false)
        advanceUntilIdle()

        assertEquals(WriteConsent.DECLINED, harness.mascotDao.profileRow.value?.consent)
        assertEquals(Choice.NO, vm.state.value.feed.filterIsInstance<FeedItem.Ask>().single().choice)
        assertEquals(Mascot.GRAIN, vm.state.value.feed.filterIsInstance<FeedItem.Said>().single().mascot)

        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()
        assertEquals(1, vm.state.value.feed.count { it is FeedItem.Ask })
    }

    /** Вопрос не тонет среди подсказок: перебор и остаток подождут ответа. */
    @Test
    fun `пока вопрос ждёт ответа перебор ждёт тоже — а после ответа встаёт`() = runTest(dispatcher) {
        harness.goalDao.upsert(DailyGoalEntity(harness.today, kcal = 50, prot = 0, fat = 0, carb = 0))
        val vm = screen()

        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.any { it is FeedItem.Ask })
        assertTrue(vm.state.value.feed.none { it is FeedItem.Over })

        vm.onAnswerName(null)
        advanceUntilIdle()

        assertTrue(vm.state.value.feed.any { it is FeedItem.Over })
    }

    @Test
    fun `записал дальше не ответив — вопрос остаётся но ленту больше не держит`() = runTest(dispatcher) {
        harness.goalDao.upsert(DailyGoalEntity(harness.today, kcal = 50, prot = 0, fat = 0, carb = 0))
        val vm = screen()
        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()

        harness.clock.instant += 1.minutes
        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()

        assertNull(vm.state.value.feed.filterIsInstance<FeedItem.Ask>().single().choice)
        assertTrue(vm.state.value.feed.any { it is FeedItem.Over })
    }

    /** Вернулся в приложение — всё, что персонажи писали, прочитано: ленту он видит. */
    @Test
    fun `возвращение в приложение отмечает сообщения прочитанными`() = runTest(dispatcher) {
        harness.mascotDao.insert(harness.message(Mascot.GRAIN, "Эй!"))
        val vm = screen()

        vm.onResume()
        advanceUntilIdle()

        assertTrue(harness.mascotDao.messages.value.all { it.openedAt != null })
        assertEquals(harness.clock.now().toEpochMilliseconds(), harness.mascotDao.profileRow.value?.lastOpenAt)
    }

    @Test
    fun `открыл из шторки — сообщение прочитано`() = runTest(dispatcher) {
        val id = harness.mascotDao.insert(harness.message(Mascot.BUTTER, "Мур."))
        val vm = screen()

        vm.onOpenedFromMessage(id)
        advanceUntilIdle()

        assertEquals(harness.clock.now().toEpochMilliseconds(), harness.mascotDao.findById(id)?.openedAt)
    }

    /** Имя уже знают, и на вторую запись дня Зёрнышко спросило, можно ли писать. */
    private suspend fun TestScope.askedToWrite(): DiaryViewModel {
        harness.mascotDao.upsertProfile(MascotProfileEntity(name = "Женя", nameAsked = true))
        harness.addEntry("Гречка", 200, MealType.BREAKFAST, minutesAgo = 60)
        val vm = screen()
        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()
        assertEquals(MascotQuestion.WRITE, vm.state.value.feed.filterIsInstance<FeedItem.Ask>().single().question)
        return vm
    }

    // --- Сцена: облачка и сигналы -------------------------------------------------------

    @Test
    fun `третий тык — облачко и оно уходит само`() = runTest(dispatcher) {
        val vm = screen()

        vm.onMascotEvent(MascotEvent.Poked(Mascot.EGG, count = 3))
        runCurrent()

        val bubble = vm.state.value.speech.single()
        assertEquals(Mascot.EGG, bubble.mascot)
        assertTrue(bubble.text.isNotBlank())

        advanceUntilIdle()
        assertTrue(vm.state.value.speech.isEmpty(), "облачко живёт секунды")
    }

    @Test
    fun `у персонажа одно облачко — новое сменяет прошлое`() = runTest(dispatcher) {
        val vm = screen()

        vm.onMascotEvent(MascotEvent.Petted(Mascot.BUTTER))
        runCurrent()
        vm.onMascotEvent(MascotEvent.Petted(Mascot.BUTTER))
        runCurrent()

        assertEquals(1, vm.state.value.speech.count { it.mascot == Mascot.BUTTER })
    }

    @Test
    fun `запись еды — хозяин гордится`() = runTest(dispatcher) {
        val vm = screen()

        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()

        val cue = vm.state.value.cue
        assertEquals(CueKind.PROUD, cue?.kind)
        assertEquals(Mascot.GRAIN, cue?.mascot, "в кефире углеводов больше всего")
    }

    @Test
    fun `цель закрыта точно — праздник`() = runTest(dispatcher) {
        harness.goalDao.upsert(DailyGoalEntity(harness.today, kcal = 2_000, prot = 0, fat = 0, carb = 0))
        harness.addEntry("Обед", grams = 1_850, meal = MealType.LUNCH, kcal100 = 100)
        val vm = screen()

        vm.onPickPrediction(harness.kefir)
        advanceUntilIdle()

        assertEquals(CueKind.CELEBRATE, vm.state.value.cue?.kind)
    }

    @Test
    fun `вернулся через пять часов — встречают`() = runTest(dispatcher) {
        val fiveHoursAgo = harness.clock.now().toEpochMilliseconds() - 5 * 60 * 60 * 1000L
        harness.mascotDao.upsertProfile(MascotProfileEntity(lastOpenAt = fiveHoursAgo))
        val vm = screen()

        vm.onResume()
        advanceUntilIdle()

        assertEquals(CueKind.GREET, vm.state.value.cue?.kind)
    }

    @Test
    fun `открыл из шторки — автор радуется`() = runTest(dispatcher) {
        val id = harness.mascotDao.insert(harness.message(Mascot.BUTTER, "Мур."))
        val vm = screen()

        vm.onOpenedFromMessage(id)
        advanceUntilIdle()

        assertEquals(CueKind.OPENED, vm.state.value.cue?.kind)
        assertEquals(Mascot.BUTTER, vm.state.value.cue?.mascot)
    }

    @Test
    fun `тряска — у всех кружится голова`() = runTest(dispatcher) {
        val vm = screen()

        vm.onPhoneShaken()
        advanceUntilIdle()

        assertEquals(CueKind.DIZZY, vm.state.value.cue?.kind)
        assertEquals(null, vm.state.value.cue?.mascot)
    }

    @Test
    fun `ночью персонажи спят утром — нет`() = runTest(dispatcher) {
        assertFalse(screen().state.value.night, "в девять утра")

        val night = DiaryHarness(now = "2026-10-31T02:00:00Z")
        val vm = night.viewModel(dispatcher).also { backgroundScope.launch { it.state.collect {} } }
        advanceUntilIdle()

        assertTrue(vm.state.value.night)
    }
}
