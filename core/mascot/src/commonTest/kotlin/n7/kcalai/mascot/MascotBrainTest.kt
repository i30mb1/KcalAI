package n7.kcalai.mascot

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import n7.kcalai.database.Choice
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.database.Delivery
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.MascotMessageEntity
import n7.kcalai.database.MascotProfileEntity
import n7.kcalai.database.WriteConsent
import n7.kcalai.database.heightOrDefault
import n7.kcalai.database.stepsGoalOrDefault
import n7.kcalai.model.DEFAULT_HEIGHT_CM
import n7.kcalai.model.DEFAULT_STEPS_GOAL
import n7.kcalai.mascot.voice.Topic
import n7.kcalai.model.BackgroundModel
import n7.kcalai.model.EntrySource
import n7.kcalai.model.Mascot
import n7.kcalai.model.MealType
import n7.kcalai.model.ModelDelivery
import n7.kcalai.model.PageGrace
import n7.kcalai.model.Walk
import n7.kcalai.model.WalkTotals
import n7.kcalai.personal.PersonalRepository

/**
 * Мозг персонажей: пишет первым, отвечает на ответы и реагирует на касания и еду.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MascotBrainTest {

    private val zone = TimeZone.UTC
    private val diary = FakeDiaryDao()
    private val goals = FakeGoalDao()
    private val mascots = FakeMascotDao()

    /** Когда пришли просьбы, ждущие ответа: браузер просится в дневник, сосед предлагает еду. */
    private val asking = MutableStateFlow<List<Long>>(emptyList())

    /** Сколько шагов было в какой день; по умолчанию шагомера нет. */
    private var walkedOn: (Long) -> Int = { 0 }

    private fun brain(zone: TimeZone = this.zone) = MascotBrain(
        dao = mascots,
        facts = FactsBuilder(diary, goals, PersonalRepository(diary, FakePersonalDao(), FakeBodyMetricDao(), goals, zone), zone),
        diaryDao = diary,
        zone = zone,
        random = Random(1),
        asking = { asking },
        daySteps = { walkedOn(it) },
    )

    /** Пятница, 16:00. */
    private val now = Instant.parse("2026-11-06T16:00:00Z")
    private val today = LocalDate(2026, 11, 6).toEpochDays()

    private suspend fun allow() = mascots.upsertProfile(MascotProfileEntity(consent = WriteConsent.ALLOWED))

    private suspend fun eat(name: String, at: Instant, prot100: Int = 420, carb100: Int = 2_130): DiaryEntryEntity {
        val entry = DiaryEntryEntity(
            dateEpochDay = at.toEpochMilliseconds() / DAY_MS,
            meal = MealType.LUNCH,
            displayName = name,
            grams = 200,
            kcal100 = 110,
            prot100 = prot100,
            fat100 = 110,
            carb100 = carb100,
            source = EntrySource.TEXT,
            foodRef = "generic:${name.hashCode() and 0xffff}",
            createdAt = at.toEpochMilliseconds(),
        )
        return entry.copy(id = diary.insert(entry))
    }

    // --- Серия и итог недели ----------------------------------------------------------------

    /** Знакомы: имя названо, писать разрешили — вопросов на запись не будет. */
    private suspend fun known() = mascots.upsertProfile(MascotProfileEntity(name = "Женя", nameAsked = true, consent = WriteConsent.ALLOWED))

    /** Понедельник, 9 ноября: прошлая неделя — 2–8 ноября. */
    private val monday = Instant.parse("2026-11-09T09:00:00Z")

    @Test
    fun `третий день подряд с записями — Яйцо отмечает серию сообщением в ленте`() = runTest {
        known()
        eat("Гречка", now - 2.days)
        eat("Кефир", now - 1.days)

        val reaction = brain().react(MascotEvent.Ate(eat("Творог", now)), now)

        val said = mascots.messages.value.single { it.topic == Topic.STREAK_DAY.name }
        assertEquals(Mascot.EGG, said.mascot)
        assertEquals(today, said.dateEpochDay)
        assertTrue("три дня" in said.text.lowercase(), said.text)
        assertNull(reaction?.speech, "на шаг человека — одно сообщение: облачка вдобавок нет")
    }

    @Test
    fun `серию отмечают раз в день и только в круглые дни`() = runTest {
        known()
        eat("Гречка", now - 2.days)
        eat("Кефир", now - 1.days)
        val brain = brain()

        brain.react(MascotEvent.Ate(eat("Творог", now)), now)
        brain.react(MascotEvent.Ate(eat("Яблоко", now + 1.hours)), now + 1.hours)
        brain.react(MascotEvent.Ate(eat("Гречка", now + 1.days)), now + 1.days)

        assertEquals(1, mascots.messages.value.count { it.topic == Topic.STREAK_DAY.name }, "четвёртый день — не повод")
    }

    @Test
    fun `итог прошлой недели — Масло на запись новой недели и только раз`() = runTest {
        known()
        goals.upsert(DailyGoalEntity(fromDateEpochDay = 0, kcal = 220, prot = 10, fat = 5, carb = 40))
        eat("Гречка", Instant.parse("2026-11-02T13:00:00Z"))
        eat("Гречка", Instant.parse("2026-11-04T13:00:00Z"))
        eat("Творог", Instant.parse("2026-11-06T13:00:00Z"), prot100 = 1_800, carb100 = 300)
        val brain = brain()

        brain.react(MascotEvent.Ate(eat("Кефир", monday)), monday)
        brain.react(MascotEvent.Ate(eat("Яблоко", monday + 2.hours)), monday + 2.hours)

        val said = mascots.messages.value.single { it.topic == Topic.WEEK_SUMMARY.name }
        assertEquals(Mascot.BUTTER, said.mascot)
        assertTrue("три дня" in said.text.lowercase(), said.text)
    }

    /** Шаги — одним из вариантов того же итога, без второго сообщения: названы — так верно. */
    @Test
    fun `в итоге недели — и шаги`() = runTest {
        known()
        eat("Гречка", Instant.parse("2026-11-04T13:00:00Z"))
        eat("Кефир", Instant.parse("2026-11-05T13:00:00Z"))
        val lastMonday = LocalDate(2026, 11, 2).toEpochDays()
        walkedOn = { day -> if (day in lastMonday until lastMonday + 7) (if (day < lastMonday + 2) 9_000 else 2_000) else 99_999 }

        brain().react(MascotEvent.Ate(eat("Творог", monday)), monday)

        val said = mascots.messages.value.single { it.topic == Topic.WEEK_SUMMARY.name }
        val text = said.text.replace(' ', ' ').replace(' ', ' ')
        if ("шаг" in text) assertTrue("28 000" in text, text)
        assertTrue("два дня" in text.lowercase() || "2 дня" in text, text)
    }

    /** Свой шагомер хранит десять дней: с четверга прошлая неделя видна уже не вся — о шагах молчат. */
    @Test
    fun `итог не в начале недели — без шагов`() = runTest {
        known()
        eat("Гречка", Instant.parse("2026-11-04T13:00:00Z"))
        eat("Кефир", Instant.parse("2026-11-05T13:00:00Z"))
        walkedOn = { 9_000 }
        val thursday = monday + 3.days

        brain().react(MascotEvent.Ate(eat("Творог", thursday)), thursday)

        val said = mascots.messages.value.single { it.topic == Topic.WEEK_SUMMARY.name }
        assertFalse("шаг" in said.text.lowercase(), said.text)
    }

    /** Цель шагов — праздник без сообщения: персонажи подпрыгивают, раз в день, а лента не растёт. */
    @Test
    fun `за цель шагов подпрыгивают раз в день без сообщения`() = runTest {
        started()
        val brain = brain()

        val first = brain.react(MascotEvent.StepsGoal, now)
        assertEquals(CueKind.CELEBRATE, first?.cue?.kind)
        assertNull(first?.speech)
        assertNull(brain.react(MascotEvent.StepsGoal, now + 2.hours))
        assertTrue(brain.messages(today).first().isEmpty())

        assertEquals(CueKind.CELEBRATE, brain.react(MascotEvent.StepsGoal, now + 1.days)?.cue?.kind)
    }

    @Test
    fun `за прошлую неделю меньше двух дней — итога нет`() = runTest {
        known()
        eat("Гречка", Instant.parse("2026-11-04T13:00:00Z"))

        brain().react(MascotEvent.Ate(eat("Кефир", monday)), monday)

        assertTrue(mascots.messages.value.none { it.topic == Topic.WEEK_SUMMARY.name })
    }

    @Test
    fun `итог недели и серия в один шаг не звучат — сначала итог и серия на следующий`() = runTest {
        known()
        // суббота и воскресенье: за неделю два дня, а с понедельником — третий подряд
        eat("Гречка", Instant.parse("2026-11-07T13:00:00Z"))
        eat("Кефир", Instant.parse("2026-11-08T13:00:00Z"))
        val brain = brain()

        brain.react(MascotEvent.Ate(eat("Творог", monday)), monday)
        assertEquals(listOf(Topic.WEEK_SUMMARY.name), mascots.messages.value.map { it.topic })

        brain.react(MascotEvent.Ate(eat("Яблоко", monday + 2.hours)), monday + 2.hours)
        assertEquals(listOf(Topic.WEEK_SUMMARY.name, Topic.STREAK_DAY.name), mascots.messages.value.map { it.topic })
    }

    @Test
    fun `вопрос важнее итога и серии`() = runTest {
        eat("Гречка", now - 2.days)
        eat("Кефир", now - 1.days)

        brain().react(MascotEvent.Ate(eat("Творог", now)), now)

        assertEquals(listOf(MascotQuestion.NAME), mascots.messages.value.map { it.question })
    }

    // --- Пишет первым ---------------------------------------------------------------------

    @Test
    fun `без согласия не пишет`() = runTest {
        eat("Гречка", now - 4.hours)

        assertNull(brain().write(now, notificationsEnabled = true))
        mascots.upsertProfile(MascotProfileEntity(consent = WriteConsent.DECLINED))
        assertNull(brain().write(now, notificationsEnabled = true))
    }

    @Test
    fun `при выключенных уведомлениях не пишет и не тратит бюджет`() = runTest {
        allow()
        eat("Гречка", now - 4.hours)

        assertNull(brain().write(now, notificationsEnabled = false))
        assertTrue(mascots.messages.value.isEmpty())
    }

    @Test
    fun `пишет по поводу — и кладёт в шторку`() = runTest {
        allow()
        eat("Гречка", now - 4.hours)

        val written = brain().write(now, notificationsEnabled = true)

        assertNotNull(written)
        assertEquals(Topic.LONG_GAP.name, written.message.topic)
        assertEquals(Delivery.NOTIFICATION, written.message.delivery)
        assertEquals(today, written.message.dateEpochDay)
        assertEquals(listOf(written.message), mascots.messages.value)
        assertEquals(listOf(written.message), written.thread)
    }

    @Test
    fun `написанное ложится в день по местной зоне`() = runTest {
        // 21:30 по UTC — это уже 00:30 субботы в Москве.
        val lateUtc = Instant.parse("2026-11-06T21:30:00Z")

        val written = brain(TimeZone.of("Europe/Moscow")).write(Topic.EMPTY_DAY, Mascot.EGG, lateUtc)

        assertEquals(LocalDate(2026, 11, 7).toEpochDays(), written?.message?.dateEpochDay)
    }

    @Test
    fun `второе сообщение не повторяет варианты первого`() = runTest {
        eat("Гречка", now - 4.days)
        val brain = brain()

        val first = brain.write(Topic.COMEBACK, Mascot.GRAIN, now)
        val second = brain.write(Topic.COMEBACK, Mascot.GRAIN, now + 1.hours)

        assertNotNull(first)
        assertNotNull(second)
        assertNotEquals(first.message.text, second.message.text)
        assertTrue((first.message.lineIds.split(',') intersect second.message.lineIds.split(',').toSet()).isEmpty())
    }

    // --- Возвращение ----------------------------------------------------------------------

    @Test
    fun `открытие приложения отмечает прочитанным и помнит время`() = runTest {
        mascots.insert(message(Mascot.GRAIN))

        brain().onAppOpened(now)

        assertTrue(mascots.messages.value.all { it.openedAt == now.toEpochMilliseconds() })
        assertEquals(now.toEpochMilliseconds(), mascots.profileRow.value?.lastOpenAt)
    }

    @Test
    fun `вернулся через пять часов — встречают`() = runTest {
        mascots.upsertProfile(MascotProfileEntity(lastOpenAt = (now - 5.hours).toEpochMilliseconds()))

        val reaction = brain().onAppOpened(now)

        assertEquals(CueKind.GREET, reaction?.cue?.kind)
        assertNotNull(reaction?.speech)
    }

    @Test
    fun `час назад — не встречают ночью — тем более`() = runTest {
        mascots.upsertProfile(MascotProfileEntity(lastOpenAt = (now - 1.hours).toEpochMilliseconds()))
        assertNull(brain().onAppOpened(now))

        val night = Instant.parse("2026-11-07T02:00:00Z")
        mascots.upsertProfile(MascotProfileEntity(lastOpenAt = (night - 9.hours).toEpochMilliseconds()))
        assertNull(brain().onAppOpened(night))
    }

    // --- Реакции --------------------------------------------------------------------------

    @Test
    fun `третий тык — реплика первый и второй — молча`() = runTest {
        val brain = brain()

        assertNull(brain.react(MascotEvent.Poked(Mascot.EGG, 1), now)?.speech)
        assertNull(brain.react(MascotEvent.Poked(Mascot.EGG, 2), now)?.speech)
        assertEquals(Mascot.EGG, brain.react(MascotEvent.Poked(Mascot.EGG, 3), now)?.speech?.mascot)
    }

    @Test
    fun `еда — гордится хозяин новая — с репликой`() = runTest {
        mascots.upsertProfile(MascotProfileEntity(name = "Женя", nameAsked = true))
        val curd = eat("Творог", now, prot100 = 1_700, carb100 = 300)

        val reaction = brain().react(MascotEvent.Ate(curd), now)

        assertEquals(Cue(CueKind.PROUD, Mascot.EGG), reaction?.cue)
        assertEquals(Mascot.EGG, reaction?.speech?.mascot)
    }

    @Test
    fun `открыл из шторки — отмечено прочитанным автор радуется`() = runTest {
        val id = mascots.insert(message(Mascot.BUTTER))

        val reaction = brain().react(MascotEvent.Opened(id), now)

        assertEquals(now.toEpochMilliseconds(), mascots.findById(id)?.openedAt)
        assertEquals(Cue(CueKind.OPENED, Mascot.BUTTER), reaction?.cue)
        assertEquals(Mascot.BUTTER, reaction?.speech?.mascot)
    }

    /** «Записать» в шторке — это ответ: сообщение прочитано, и в переписке оно стоит первым. */
    @Test
    fun `ответ из шторки — сообщение прочитано и находится`() = runTest {
        val id = mascots.insert(message(Mascot.GRAIN))
        val brain = brain()

        brain.markOpened(id, now)

        assertEquals(now.toEpochMilliseconds(), brain.message(id)?.openedAt)
    }

    @Test
    fun `тряска — не чаще раза в десять секунд`() = runTest {
        val brain = brain()

        assertEquals(CueKind.DIZZY, brain.react(MascotEvent.Shaken, now)?.cue?.kind)
        assertNull(brain.react(MascotEvent.Shaken, now + 5.seconds))
        assertEquals(CueKind.DIZZY, brain.react(MascotEvent.Shaken, now + 11.seconds)?.cue?.kind)
    }

    // --- Вопросы: по одному ---------------------------------------------------------------

    /** Персонажи говорят по одному: на запись — либо вопрос, либо облачко, а не оба разом. */
    @Test
    fun `на первую запись Яйцо спрашивает имя — вопросом в ленте и без облачка`() = runTest {
        val buckwheat = eat("Гречка", now)

        val reaction = brain().react(MascotEvent.Ate(buckwheat), now)

        assertNull(reaction?.speech, "облачко молчит, пока звучит вопрос")
        assertEquals(Cue(CueKind.PROUD, Mascot.GRAIN), reaction?.cue, "хозяин еды всё равно гордится")
        val asked = mascots.messages.value.single()
        assertEquals(MascotQuestion.NAME, asked.question)
        assertEquals(Mascot.EGG, asked.mascot)
        assertEquals(Delivery.FEED, asked.delivery)
        assertEquals(today, asked.dateEpochDay)
        assertNull(asked.choice)
    }

    @Test
    fun `без ответа вопрос не повторяют в тот же день — только назавтра`() = runTest {
        val brain = brain()

        brain.react(MascotEvent.Ate(eat("Гречка", now)), now)
        val second = brain.react(MascotEvent.Ate(eat("Кефир", now + 1.hours)), now + 1.hours)

        assertEquals(1, mascots.messages.value.count { it.question == MascotQuestion.NAME })
        assertNotNull(second?.speech, "вопрос уже задан — на запись снова отвечает облачко")

        brain.react(MascotEvent.Ate(eat("Гречка", now + 1.days)), now + 1.days)
        val again = mascots.messages.value.filter { it.question == MascotQuestion.NAME }
        assertEquals(2, again.size)
        assertEquals(NAME_AGAIN, again.last().text, "знакомиться заново незачем")

        for (day in 2..4) brain.react(MascotEvent.Ate(eat("Гречка", now + day.days)), now + day.days)
        assertEquals(3, mascots.messages.value.count { it.question == MascotQuestion.NAME }, "трижды не ответил — больше не спрашивают")
    }

    /** Ответ на имя — один ответ Яйца. Второй вопрос вслед за ним был бы двумя репликами разом. */
    @Test
    fun `разрешение писать спрашивают со следующей записью — не вслед за ответом на имя`() = runTest {
        val brain = brain()
        brain.react(MascotEvent.Ate(eat("Гречка", now - 2.hours)), now - 2.hours)
        brain.react(MascotEvent.Ate(eat("Кефир", now - 1.hours)), now - 1.hours)

        brain.answerName("Женя", now)

        assertTrue(mascots.messages.value.none { it.question == MascotQuestion.WRITE })

        val reaction = brain.react(MascotEvent.Ate(eat("Сыр", now + 1.hours)), now + 1.hours)

        assertEquals(MascotQuestion.WRITE, mascots.messages.value.last().question)
        assertEquals(Mascot.GRAIN, mascots.messages.value.last().mascot)
        assertNull(reaction?.speech)
    }

    @Test
    fun `на прошлый день не спрашивают`() = runTest {
        val yesterday = eat("Гречка", now - 1.days)

        brain().react(MascotEvent.Ate(yesterday), now)

        assertTrue(mascots.messages.value.none { it.question != null })
    }

    @Test
    fun `ответ ложится в сам вопрос и второй раз его не принимают`() = runTest {
        val brain = brain()
        brain.react(MascotEvent.Ate(eat("Гречка", now)), now)

        assertTrue(brain.answerName(null, now))
        assertEquals(Choice.NO, mascots.messages.value.single { it.question == MascotQuestion.NAME }.choice)

        assertFalse(brain.answerName("Женя", now), "на отвеченный вопрос второй раз не отвечают")
        assertNull(mascots.profileRow.value?.name)
        assertTrue(mascots.messages.value.none { it.topic == Topic.NAME_THANKS.name })
    }

    @Test
    fun `вопрос держит слово пока он после последней записи и без ответа`() = runTest {
        val brain = brain()
        val entry = eat("Гречка", now)
        brain.react(MascotEvent.Ate(entry), now)
        val said = mascots.messages.value

        assertTrue(awaitsAnswer(said, lastEntryAt = entry.createdAt))
        assertFalse(awaitsAnswer(said, lastEntryAt = (now + 1.minutes).toEpochMilliseconds()), "записал дальше, не ответив")
        brain.answerName(null, now)
        assertFalse(awaitsAnswer(mascots.messages.value, lastEntryAt = entry.createdAt))
    }

    // --- Фоновая докачка ------------------------------------------------------------------

    /** Новость о фоновой работе не перебивает знакомство: до первой записи на экране только оно. */
    @Test
    fun `новость ждёт пока человек не начнёт вести дневник`() = runTest {
        val brain = brain()

        val said = async { brain.report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now)) }
        advanceTimeBy(1.days)
        runCurrent()
        assertTrue(mascots.messages.value.isEmpty())

        eat("Гречка", now)
        advanceUntilIdle()

        assertEquals(Topic.SEARCH_READY.name, said.await()?.topic)
    }

    @Test
    fun `пока вопрос ждёт ответа новость ждёт тоже`() = runTest {
        val brain = brain()
        brain.react(MascotEvent.Ate(eat("Гречка", now - 10.minutes)), now - 10.minutes)

        val said = async { brain.report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now)) }
        advanceUntilIdle()
        assertFalse(said.isCompleted)

        brain.answerName(null, now)
        advanceUntilIdle()

        assertEquals(Topic.SEARCH_READY.name, said.await()?.topic)
    }

    /** На «Пишите» телефон ещё показывает своё окно, и Зёрнышко ответит после него: новость между ними — чужое слово. */
    @Test
    fun `только что ответил на давний вопрос — новость даёт договорить`() = runTest {
        val brain = brain()
        started()
        eat("Гречка", now - 10.minutes)
        mascots.insert(
            message(Mascot.GRAIN).copy(
                topic = MascotQuestion.WRITE.topic,
                createdAt = (now - 5.minutes).toEpochMilliseconds(), delivery = Delivery.FEED,
            ),
        )
        val before = testScheduler.currentTime

        assertTrue(brain.answerWrite(allow = true, now))
        brain.report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now))

        assertTrue(testScheduler.currentTime - before >= 60_000, "ждали ${testScheduler.currentTime - before} мс")
    }

    /** Просьба браузера пустить в дневник — тоже вопрос: новость его не перебивает. */
    @Test
    fun `пока просьба ждёт ответа новость ждёт тоже`() = runTest {
        val brain = brain()
        started()
        eat("Гречка", now - 10.minutes)
        asking.value = listOf((now - 5.minutes).toEpochMilliseconds())

        val said = async { brain.offerWeb(used = { false }, clock = at(now)) }
        advanceUntilIdle()
        assertFalse(said.isCompleted)

        asking.value = emptyList()
        advanceUntilIdle()

        assertEquals(MascotQuestion.WEB, said.await()?.question)
    }

    /** Ответ Яйца на имя и новость о поиске в одну секунду — два сообщения разом. */
    @Test
    fun `новость не приходит вслед за другим сообщением — сначала пауза`() = runTest {
        started()
        mascots.insert(message(Mascot.EGG).copy(createdAt = now.toEpochMilliseconds(), delivery = Delivery.FEED))
        val before = testScheduler.currentTime

        val said = brain().report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now))

        assertNotNull(said)
        assertTrue(testScheduler.currentTime - before >= 60_000, "ждали ${testScheduler.currentTime - before} мс")
    }

    @Test
    fun `говорить не о чем — очереди не ждут`() = runTest {
        started()
        brain().report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now))
        val before = testScheduler.currentTime

        assertNull(brain().report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now)))
        assertEquals(before, testScheduler.currentTime)
    }

    /** Сообщение попадает в ленту дня, а не в шторку: оно не тратит бюджет уведомлений. */
    @Test
    fun `докачку умного поиска Яйцо докладывает в ленту`() = runTest {
        started()
        val said = brain().report(BackgroundModel.SEARCH, ModelDelivery.DOWNLOADING, at(now))

        assertEquals(Topic.SEARCH_LOADING.name, said?.topic)
        assertEquals(Mascot.EGG, said?.mascot)
        assertEquals(Delivery.FEED, said?.delivery)
        assertEquals(today, said?.dateEpochDay)
    }

    @Test
    fun `кто о чём сообщает`() = runTest {
        started()
        val brain = brain()

        assertEquals(Mascot.BUTTER, brain.report(BackgroundModel.SEARCH, ModelDelivery.WAITING_FOR_WIFI, at(now))?.mascot)
        assertEquals(Mascot.BUTTER, brain.report(BackgroundModel.SEARCH, ModelDelivery.FAILED, at(now))?.mascot)
        assertEquals(Mascot.GRAIN, brain.report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now))?.mascot)
        assertEquals(
            Topic.ASSISTANT_READY.name,
            brain.report(BackgroundModel.ASSISTANT, ModelDelivery.READY, at(now))?.topic,
        )
    }

    /** Статус приходит при каждом запуске, а рассказать надо один раз. */
    @Test
    fun `о начале докачки сообщают один раз и после перезапуска тоже`() = runTest {
        started()
        brain().report(BackgroundModel.SEARCH, ModelDelivery.DOWNLOADING, at(now))

        assertNull(brain().report(BackgroundModel.SEARCH, ModelDelivery.DOWNLOADING, at(now + 2.days)))
    }

    @Test
    fun `о том что докачалось сообщают один раз`() = runTest {
        started()
        brain().report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now))

        assertNull(brain().report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now + 2.days)))
    }

    /** Обновление приложения докачивает пак заново, но человек уже всё знает. */
    @Test
    fun `докачанное не начинает разговор заново`() = runTest {
        started()
        brain().report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now))

        assertNull(brain().report(BackgroundModel.SEARCH, ModelDelivery.DOWNLOADING, at(now + 2.days)))
        assertNull(brain().report(BackgroundModel.SEARCH, ModelDelivery.WAITING_FOR_WIFI, at(now + 2.days)))
        assertNull(brain().report(BackgroundModel.SEARCH, ModelDelivery.FAILED, at(now + 2.days)))
    }

    /** Сбой может повторяться часами, и каждый раз жаловаться незачем. */
    @Test
    fun `о сбое говорят не чаще раза в день`() = runTest {
        started()
        brain().report(BackgroundModel.SEARCH, ModelDelivery.FAILED, at(now))

        assertNull(brain().report(BackgroundModel.SEARCH, ModelDelivery.FAILED, at(now + 3.hours)))
        assertNotNull(brain().report(BackgroundModel.SEARCH, ModelDelivery.FAILED, at(now + 1.days)))
    }

    @Test
    fun `поиск и нейросеть докачиваются и обсуждаются порознь`() = runTest {
        started()
        brain().report(BackgroundModel.SEARCH, ModelDelivery.READY, at(now))

        assertEquals(
            Topic.ASSISTANT_LOADING.name,
            brain().report(BackgroundModel.ASSISTANT, ModelDelivery.DOWNLOADING, at(now))?.topic,
        )
    }

    // --- Приложение новое ---------------------------------------------------------------

    /** Первый день занят знакомством, именем и вопросом про уведомления — ещё одно сообщение там лишнее. */
    @Test
    fun `в первый день о новизне приложения молчат`() = runTest {
        eat("Гречка", now - 2.hours)

        assertNull(brain().tellAppIsNew(at(now)))
        assertTrue(mascots.messages.value.isEmpty())
    }

    @Test
    fun `со второго дня Масло зовёт писать разработчику — в ленту и с почтой`() = runTest {
        started()

        val said = brain().tellAppIsNew(at(now))

        assertNotNull(said)
        assertEquals(Topic.APP_NEW.name, said.topic)
        assertEquals(Mascot.BUTTER, said.mascot)
        assertEquals(Delivery.FEED, said.delivery)
        assertTrue(FEEDBACK_EMAIL in said.text, said.text)
    }

    @Test
    fun `о новизне приложения говорят один раз за всю жизнь`() = runTest {
        started()
        brain().tellAppIsNew(at(now))

        assertNull(brain().tellAppIsNew(at(now + 3.days)))
    }

    /** По немногу каждый день: сегодня персонажи уже говорили — скажут в другой день. */
    @Test
    fun `если сегодня уже говорили — ждут другого дня`() = runTest {
        started()
        mascots.insert(message(Mascot.EGG).copy(delivery = Delivery.FEED))

        assertNull(brain().tellAppIsNew(at(now)))
        assertNotNull(brain().tellAppIsNew(at(now + 1.days)))
    }

    // --- Страница дневника в браузере ----------------------------------------------------

    /** Сколько держать страницу, когда телефон убран, — выбирают на странице, хранится в профиле. */
    @Test
    fun `запас страницы хранится в профиле`() = runTest {
        assertEquals(PageGrace.MIN_5, brain().profile.first().pageGrace, "по умолчанию — пять минут")

        brain().setPageGrace(PageGrace.FOREVER)

        assertEquals(PageGrace.FOREVER, mascots.profileRow.value?.pageGrace)
    }

    /** Цель шагов и рост — из шита шагов, хранятся в профиле; пока их не задали — 8 000 и 175 см. */
    @Test
    fun `цель шагов и рост хранятся в профиле`() = runTest {
        val fresh = brain().profile.first()
        assertEquals(DEFAULT_STEPS_GOAL, fresh.stepsGoalOrDefault)
        assertEquals(DEFAULT_HEIGHT_CM, fresh.heightOrDefault)

        brain().setSteps(goal = 10_000, heightCm = 182)

        assertEquals(10_000, mascots.profileRow.value?.stepsGoal)
        assertEquals(182, mascots.profileRow.value?.heightCm)
    }

    /** Рост, названный помощнику цели, второй раз не спрашивают: по нему же меряется шаг. */
    @Test
    fun `рост из помощника цели запоминается — цель шагов не трогается`() = runTest {
        brain().setSteps(goal = 6_000, heightCm = 170)

        brain().setHeight(158)

        assertEquals(158, mascots.profileRow.value?.heightCm)
        assertEquals(6_000, mascots.profileRow.value?.stepsGoal)
    }

    /** Имя меняют и со страницы: оно же больше не спрашивается — человек его уже назвал. */
    @Test
    fun `имя меняется в профиле и больше не спрашивается`() = runTest {
        brain().setName("Женя")

        assertEquals("Женя", mascots.profileRow.value?.name)
        assertEquals(true, mascots.profileRow.value?.nameAsked)
    }

    /** Итог прогулки по дорожке — одной репликой Зёрнышка в ленте: сколько прошли и сколько до цели. */
    @Test
    fun `после прогулки Зёрнышко пишет в ленту сколько прошли`() = runTest {
        started()
        val walk = Walk(startedAt = 0, seenAt = 0, distanceM = 2140, kcal = 90, elapsedS = 32 * 60, steps = 3242.4, topSpeedKmh = 4.5)

        val said = brain().tellWalk(walk, WalkTotals(steps = 5242, distanceM = 3500, elapsedS = 3000, kcal = 150, walks = 2), goal = 8000, clock = at(now))

        assertNotNull(said)
        assertEquals(Topic.WALK_DONE.name, said.topic)
        assertEquals(Mascot.GRAIN, said.mascot)
        assertEquals(Delivery.FEED, said.delivery)
        assertTrue("3 242 шага" in said.text && "2,1 км" in said.text && "2 758 шагов" in said.text, said.text)
    }

    @Test
    fun `прогулка добрала цель дня — Зёрнышко говорит о цели`() = runTest {
        started()
        val walk = Walk(startedAt = 0, seenAt = 0, distanceM = 2140, kcal = 90, elapsedS = 32 * 60, steps = 3242.0, topSpeedKmh = 4.5)

        val said = brain().tellWalk(walk, WalkTotals(steps = 8100, distanceM = 6000, elapsedS = 5000, kcal = 250, walks = 3), goal = 8000, clock = at(now))

        assertEquals(Topic.WALK_GOAL.name, said?.topic)
        assertTrue("8 100 шагов" in said!!.text, said.text)
    }

    /** Функцию предлагают, а не навязывают: сначала — что она даёт и «рассказать?», без адреса. */
    @Test
    fun `дневник с компьютера Зёрнышко предлагает вопросом без инструкции`() = runTest {
        started()

        val said = brain().offerWeb(used = { false }, clock = at(now))

        assertNotNull(said)
        assertEquals(MascotQuestion.WEB, said.question)
        assertEquals(Mascot.GRAIN, said.mascot)
        assertFalse(PAGE in said.text, said.text)
    }

    /** «Да» — и только тогда инструкция с адресом. */
    @Test
    fun `на «да» — инструкция с адресом страницы`() = runTest {
        started()
        val brain = brain()
        brain.offerWeb(used = { false }, clock = at(now))

        assertTrue(brain.answerWeb(yes = true, address = PAGE, now = now + 1.minutes))

        val reply = mascots.messages.value.last()
        assertEquals(Topic.WEB_ADDRESS.name, reply.topic)
        assertTrue(PAGE in reply.text, reply.text)
        assertFalse(brain.answerWeb(yes = true, address = PAGE, now = now + 2.minutes), "второй тап ничего не запускает")
    }

    @Test
    fun `на «нет» — без адреса и как вернуться к этому`() = runTest {
        started()
        val brain = brain()
        brain.offerWeb(used = { false }, clock = at(now))

        brain.answerWeb(yes = false, address = PAGE, now = now + 1.minutes)

        val reply = mascots.messages.value.last()
        assertEquals(Topic.WEB_LATER.name, reply.topic)
        assertFalse(PAGE in reply.text)
    }

    /** Не пользуются — первые пять недель напоминают раз в неделю, дальше раз в месяц; пользуются — молчат. */
    @Test
    fun `предложение страницы — раз в неделю пять недель и дальше раз в месяц`() = runTest {
        started()
        val brain = brain()
        assertNotNull(brain.offerWeb(used = { false }, clock = at(now)))

        assertNull(brain.offerWeb(used = { false }, clock = at(now + 6.days)), "через шесть дней — рано")
        for (week in 1..4) {
            eat("Гречка", now + (week * 7).days - 1.hours)
            assertNotNull(brain.offerWeb(used = { false }, clock = at(now + (week * 7).days)), "неделя $week — снова")
        }
        eat("Гречка", now + 35.days - 1.hours)
        assertNull(brain.offerWeb(used = { false }, clock = at(now + 35.days)), "пять раз спросили — дальше раз в месяц")
        eat("Гречка", now + 58.days - 1.hours)
        assertNotNull(brain.offerWeb(used = { false }, clock = at(now + 58.days)), "через месяц после пятого — снова")
        assertNull(brain.offerWeb(used = { true }, clock = at(now + 100.days)), "уже пользуются — молчат")
    }

    // --- Поделиться едой ----------------------------------------------------------------------

    @Test
    fun `поделиться предлагают с именем раз в месяц и пока не делился сам`() = runTest {
        started()
        val brain = brain()
        assertNull(brain.offerShare(clock = at(now)), "без имени не видно, кто прислал")

        known()
        val first = brain.offerShare(clock = at(now))
        assertEquals(MascotQuestion.SHARE, first?.question)
        assertEquals(MascotQuestion.SHARE.text, first?.text)
        assertTrue(brain.answerShare(yes = true, now))
        assertFalse(brain.answerShare(yes = false, now), "второй тап ничего не запускает")

        assertNull(brain.offerShare(clock = at(now + 20.days)), "через три недели — рано")
        eat("Гречка", now + 31.days - 1.hours)
        assertNotNull(brain.offerShare(clock = at(now + 31.days)))
        brain.markShared(now + 32.days)
        assertNull(brain.offerShare(clock = at(now + 70.days)), "уже делится — молчат")
        assertTrue(brain.messages(today + 32).first().isEmpty(), "отметка в переписке не видна")
    }

    /** Он только что видел, как это удобно, — и вопрос об этом. */
    @Test
    fun `записал присланное — предлагают отправить и своё`() = runTest {
        started()
        known()

        assertEquals(SHARE_BACK, brain().offerShare(received = true, clock = at(now))?.text)
    }

    /** Отказ повторяется с каждым «поделиться», а разговор о нём — нет. */
    @Test
    fun `о поиске рядом без разрешения говорят раз в месяц`() = runTest {
        val brain = brain()

        assertEquals(Topic.NEARBY_DENIED.name, brain.answerNoNearby(now)?.topic)
        assertNull(brain.answerNoNearby(now + 1.minutes))
        assertNotNull(brain.answerNoNearby(now + 31.days))
    }

    // --- Пропущенный день ---------------------------------------------------------------------

    @Test
    fun `вчера пусто а позавчера писали — Яйцо предлагает дописать и открывает тот день`() = runTest {
        eat("Гречка", now - 2.days)
        eat("Кефир", now - 1.hours)
        val brain = brain()

        assertEquals(MascotQuestion.YESTERDAY, brain.offerYesterday(at(now))?.question)
        assertEquals(today - 1, brain.answerYesterday(yes = true, now))
        assertNull(brain.answerYesterday(yes = true, now), "второй тап ничего не запускает")

        eat("Гречка", now + 38.days)
        eat("Гречка", now + 40.days - 1.hours)
        assertNull(brain.offerYesterday(at(now + 40.days)), "один раз открыл — дальше знает сам")
    }

    @Test
    fun `не помнит — снова не раньше чем через месяц`() = runTest {
        eat("Гречка", now - 2.days)
        eat("Кефир", now - 1.hours)
        val brain = brain()
        brain.offerYesterday(at(now))
        assertNull(brain.answerYesterday(yes = false, now))

        eat("Гречка", now + 2.days - 1.hours)
        assertNull(brain.offerYesterday(at(now + 2.days)))
        eat("Гречка", now + 33.days)
        eat("Гречка", now + 35.days - 1.hours)
        assertNotNull(brain.offerYesterday(at(now + 35.days)))
    }

    @Test
    fun `навёрстывать не просят — когда дней пропущено несколько или сегодня пусто`() = runTest {
        eat("Гречка", now - 4.days)
        eat("Кефир", now - 1.hours)
        assertNull(brain().offerYesterday(at(now)))

        diary.entries.value = emptyList()
        eat("Гречка", now - 2.days)
        assertNull(brain().offerYesterday(at(now)))
    }

    // --- Вес ----------------------------------------------------------------------------------

    private val morning = Instant.parse("2026-11-06T09:00:00Z")

    private suspend fun weekOfEating() {
        for (ago in 1..6) eat("Гречка", morning - ago.days)
        eat("Кефир", morning - 5.minutes)
    }

    @Test
    fun `вес предлагают утром после первой записи и один раз за жизнь`() = runTest {
        weekOfEating()
        val brain = brain()
        assertNull(brain.offerWeight(weighed = { true }, clock = at(morning)), "вес уже пишет")
        assertNull(brain.offerWeight(weighed = { false }, clock = at(now)), "после полудня — не время")

        assertEquals(MascotQuestion.WEIGHT, brain.offerWeight(weighed = { false }, clock = at(morning))?.question)
        assertTrue(brain.answerWeight(yes = true, now = morning))
        assertEquals(Topic.WEIGHT_HOW.name, mascots.messages.value.last().topic)

        for (day in 60..66) eat("Гречка", morning + day.days)
        assertNull(brain.offerWeight(weighed = { false }, clock = at(morning + 66.days)), "второй раз не спрашивают")
    }

    @Test
    fun `дневник ведут от случая к случаю — о весе молчат`() = runTest {
        eat("Гречка", morning - 1.days)
        eat("Кефир", morning - 5.minutes)

        assertNull(brain().offerWeight(weighed = { false }, clock = at(morning)))
    }

    @Test
    fun `посчитанный расход называют один раз`() = runTest {
        started()
        val brain = brain()

        val said = brain.tellTdee(2_350, at(now))

        assertTrue("2350 ккал" in said!!.text, said.text)
        assertNull(brain.tellTdee(2_400, at(now + 1.days)))
    }

    @Test
    fun `о вопросах дневнику рассказывают один раз`() = runTest {
        started()
        val brain = brain()

        assertEquals(Topic.ASK_DIARY.name, brain.tellAskDiary(at(now))?.topic)
        assertNull(brain.tellAskDiary(at(now + 1.days)))
    }

    /** Своё блюдо Яйцо предлагает вопросом — «рассказать?», без инструкции, — когда в дне уже несколько продуктов. */
    @Test
    fun `своё блюдо Яйцо предлагает вопросом на несколько продуктов за день`() = runTest {
        started()
        eat("Гречка", now - 30.minutes)
        eat("Курица", now - 29.minutes)

        val said = brain().offerDish(used = { false }, clock = at(now))

        assertNotNull(said)
        assertEquals(MascotQuestion.DISH, said.question)
        assertEquals(Mascot.EGG, said.mascot)
        assertFalse("калори" in said.text.lowercase(), said.text)
    }

    @Test
    fun `один продукт за день или блюда уже есть — о блюдах молчат`() = runTest {
        started()
        eat("Гречка", now - 30.minutes)

        assertNull(brain().offerDish(used = { false }, clock = at(now)), "один продукт — набора нет")
        eat("Курица", now - 29.minutes)
        assertNull(brain().offerDish(used = { true }, clock = at(now)), "блюда уже заводят")
    }

    @Test
    fun `на «да» про блюдо — как его завести и второй тап ничего не запускает`() = runTest {
        started()
        eat("Гречка", now - 30.minutes)
        eat("Курица", now - 29.minutes)
        val brain = brain()
        brain.offerDish(used = { false }, clock = at(now))

        assertTrue(brain.answerDish(yes = true, now = now + 1.minutes))

        val reply = mascots.messages.value.last()
        assertEquals(Topic.DISH_HOW.name, reply.topic)
        assertEquals(Mascot.EGG, reply.mascot)
        assertFalse(brain.answerDish(yes = true, now = now + 2.minutes))
    }

    @Test
    fun `на «нет» про блюдо — без ответа и переписка не зарастает`() = runTest {
        started()
        eat("Гречка", now - 30.minutes)
        eat("Курица", now - 29.minutes)
        val brain = brain()
        brain.offerDish(used = { false }, clock = at(now))

        assertTrue(brain.answerDish(yes = false, now = now + 1.minutes))

        assertEquals(MascotQuestion.DISH, mascots.messages.value.last().question)
    }

    @Test
    fun `блюдо сохранили — Яйцо подтверждает`() = runTest {
        started()

        val said = brain().dishSaved("Гречка с курицей", now)

        assertEquals(Topic.DISH_SAVED.name, said?.topic)
        assertTrue("гречка с курицей" in said!!.text.lowercase(), said.text)
        assertEquals(Mascot.EGG, said?.mascot)
    }

    /** Человек спросил — отвечают сразу и сколько угодно раз: он хочет освежить в памяти. */
    @Test
    fun `по просьбе адрес называют снова`() = runTest {
        started()
        brain().answerWebAddress(PAGE, now)

        val again = brain().answerWebAddress(PAGE, now + 1.hours)

        assertEquals(Topic.WEB_ADDRESS.name, again?.topic)
        assertTrue(PAGE in again!!.text)
    }

    /** Нейросеть качает система, и ждать Wi-Fi там не о чем: своей такой темы у неё нет. */
    @Test
    fun `нейросеть про Wi-Fi не говорит`() = runTest {
        started()
        assertNull(brain().report(BackgroundModel.ASSISTANT, ModelDelivery.WAITING_FOR_WIFI, at(now)))
    }

    @Test
    fun `ответ на имя — по имени и в ленту`() = runTest {
        asked(MascotQuestion.NAME)

        assertTrue(brain().answerName("Женя", now))

        assertEquals("Женя", mascots.profileRow.value?.name)
        assertEquals(true, mascots.profileRow.value?.nameAsked)
        assertEquals(Choice.YES, mascots.messages.value.single { it.question == MascotQuestion.NAME }.choice)
        val thanks = mascots.messages.value.single { it.topic == Topic.NAME_THANKS.name }
        assertTrue("Женя" in thanks.text, thanks.text)
        assertEquals(Mascot.EGG, thanks.mascot)
        assertEquals(Delivery.FEED, thanks.delivery)
    }

    @Test
    fun `«Не скажу» — второй раз не спрашивают`() = runTest {
        asked(MascotQuestion.NAME)

        assertTrue(brain().answerName(null, now))

        assertEquals(true, mascots.profileRow.value?.nameAsked)
        assertNull(mascots.profileRow.value?.name)
        assertEquals(Choice.NO, mascots.messages.value.single().choice, "Яйцо не благодарит — не за что")
    }

    @Test
    fun `«Пишите» ждёт ответа телефона а Зёрнышко отвечает по итогу`() = runTest {
        asked(MascotQuestion.WRITE)
        val brain = brain()

        assertTrue(brain.answerWrite(allow = true, now))
        assertEquals(WriteConsent.ALLOWED, mascots.profileRow.value?.consent)
        assertEquals(Choice.YES, mascots.messages.value.single().choice, "ответит телефон — тогда и Зёрнышко")
        assertEquals(Topic.WRITE_YES.name, brain.notificationsResult(granted = true, now)?.topic)
        assertEquals(Topic.WRITE_DENIED.name, brain.notificationsResult(granted = false, now)?.topic)
    }

    @Test
    fun `«Не надо» — согласие отозвано Зёрнышко обещает молчать`() = runTest {
        asked(MascotQuestion.WRITE)

        assertTrue(brain().answerWrite(allow = false, now))

        assertEquals(WriteConsent.DECLINED, mascots.profileRow.value?.consent)
        val reply = mascots.messages.value.last()
        assertEquals(Topic.WRITE_NO.name, reply.topic)
        assertEquals(Mascot.GRAIN, reply.mascot)
    }

    /** Корзинка убирает сообщение из переписки, но персонажи помнят, что уже говорили. */
    @Test
    fun `скрытое сообщение уходит из переписки но не из памяти`() = runTest {
        started()
        val brain = brain()
        val said = brain.stepsResult(granted = true, now)!!

        brain.hide(said.id, now)

        assertTrue(brain.messages(today).first().none { it.id == said.id })
        assertTrue(said.id in mascots.recent(10).map { it.id }, "персонажи помнят сказанное")
    }

    /** Адрес страницы — то, что потом ищут: удалишь — и забудешь, как открыть дневник с компьютера. */
    @Test
    fun `сообщение с адресом страницы не скрывается`() = runTest {
        started()
        val brain = brain()
        val said = brain.answerWebAddress(PAGE, now)!!

        brain.hide(said.id, now)

        assertTrue(brain.messages(today).first().any { it.id == said.id })
    }

    @Test
    fun `вопрос без ответа корзинкой не скрывается`() = runTest {
        val id = asked(MascotQuestion.STEPS)

        brain().hide(id, now)

        assertEquals(1, brain().messages(today).first().size)
    }

    // --- Старше трёх месяцев -----------------------------------------------------------------

    /** Дневник читают за девяносто дней, и сотый день серии не поздравили бы никогда. */
    @Test
    fun `сотый день серии отмечают`() = runTest {
        known()
        for (ago in 1..99) eat("Гречка", now - ago.days)
        mascots.insert(message(Mascot.BUTTER).copy(topic = Topic.WEEK_SUMMARY.name, createdAt = (now - 1.days).toEpochMilliseconds()))

        brain().react(MascotEvent.Ate(eat("Творог", now)), now)

        assertTrue("100" in mascots.messages.value.single { it.topic == Topic.STREAK_DAY.name }.text)
    }

    // --- Предложения: не навязываться ---------------------------------------------------------

    /** Функции предлагают, а не навязывают: новичок за один день получал четыре вопроса подряд. */
    @Test
    fun `в день — одно предложение на всех и следующее только назавтра`() = runTest {
        started()
        val brain = brain()
        brain.offerWeb(used = { false }, clock = at(now))
        brain.answerWeb(yes = false, address = null, now = now)

        assertNull(brain.offerSteps(used = { false }, clock = at(now + 3.hours)), "сегодня уже предлагали")
        eat("Гречка", now + 1.days - 1.hours)
        assertNotNull(brain.offerSteps(used = { false }, clock = at(now + 1.days)))
    }

    @Test
    fun `в первый день дневника не предлагают ничего`() = runTest {
        eat("Гречка", now - 1.hours)

        assertNull(brain().offerWeb(used = { false }, clock = at(now)))
    }

    /** Имя и «можно писать?» — знакомство, а не функция: предложение они не съедают. */
    @Test
    fun `вопрос об имени предложению не мешает`() = runTest {
        started()
        mascots.insert(message(Mascot.EGG).copy(topic = MascotQuestion.NAME.topic, choice = Choice.NO, createdAt = (now - 2.hours).toEpochMilliseconds()))

        assertNotNull(brain().offerWeb(used = { false }, clock = at(now)))
    }

    // --- Виджет -----------------------------------------------------------------------------

    /** Повод — привычная еда: на виджете она и будет под рукой. Предлагают один раз за всю жизнь. */
    @Test
    fun `виджет предлагают после привычной еды и один раз`() = runTest {
        started()
        val brain = brain()

        assertNull(brain.offerWidget(eat("Шаурма", now), placed = { false }, clock = at(now)), "ел впервые — не повод")
        val usual = eat("Гречка", now)
        assertNull(brain.offerWidget(usual, placed = { true }, clock = at(now)), "виджет уже стоит")

        assertEquals(MascotQuestion.WIDGET, brain.offerWidget(usual, placed = { false }, clock = at(now))?.question)
        assertTrue(brain.answerWidget(yes = false, now))
        eat("Гречка", now + 60.days - 1.days)
        assertNull(brain.offerWidget(eat("Гречка", now + 60.days), placed = { false }, clock = at(now + 60.days)), "второй раз не спрашивают")
    }

    /** Живой виджет — с тремя: просятся втроём, но спрашивают всё равно один раз. */
    @Test
    fun `где виджет живой — просятся втроём и второго вопроса нет`() = runTest {
        started()
        val brain = brain()
        val usual = eat("Гречка", now)

        assertEquals(MascotQuestion.WIDGET_TRIO, brain.offerWidget(usual, placed = { false }, trio = true, clock = at(now))?.question)
        assertTrue(brain.answerWidget(yes = true, now))
        assertFalse(brain.answerWidget(yes = true, now))
        eat("Гречка", now + 1.days - 1.hours)
        assertNull(brain.offerWidget(eat("Гречка", now + 1.days), placed = { false }, clock = at(now + 1.days)))
    }

    @Test
    fun `на вопрос про виджет ответ — один`() = runTest {
        asked(MascotQuestion.WIDGET)
        val brain = brain()

        assertTrue(brain.answerWidget(yes = true, now))
        assertFalse(brain.answerWidget(yes = true, now))
    }

    /** Шаги — функция, и её предлагают: пока телефон их не отдаёт, раз в месяц, не чаще; отдаёт — молчат. */
    @Test
    fun `шаги предлагают раз в месяц пока телефон их не считает`() = runTest {
        started()
        val brain = brain()

        assertEquals(MascotQuestion.STEPS.topic, brain.offerSteps(used = { false }, clock = at(now))?.topic)
        assertTrue(brain.answerSteps(yes = false, now + 1.minutes))
        assertNull(brain.offerSteps(used = { false }, clock = at(now + 20.days)), "через три недели — рано")
        eat("Гречка", now + 31.days - 1.hours)
        assertNotNull(brain.offerSteps(used = { false }, clock = at(now + 31.days)), "через месяц — снова")
        assertNull(brain.offerSteps(used = { true }, clock = at(now + 70.days)), "уже считает — молчат")
    }

    /** Первый день занят знакомством: шаги — когда дневник уже ведут. */
    @Test
    fun `в первый день про шаги не спрашивают`() = runTest {
        eat("Гречка", now - 1.hours)

        assertNull(brain().offerSteps(used = { false }, clock = at(now)))
    }

    @Test
    fun `на вопрос про шаги ответ — один`() = runTest {
        started()
        val brain = brain()
        brain.offerSteps(used = { false }, clock = at(now))

        assertTrue(brain.answerSteps(yes = true, now))
        assertFalse(brain.answerSteps(yes = false, now + 1.minutes))
    }

    @Test
    fun `на «Не надо» про шаги Зёрнышко отвечает сразу и на «Считай» — после ответа телефона`() = runTest {
        asked(MascotQuestion.STEPS)
        val brain = brain()
        brain.answerSteps(yes = false, now)
        assertEquals(Topic.STEPS_NO.name, mascots.messages.value.last().topic)

        assertEquals(Topic.STEPS_YES.name, brain.stepsResult(granted = true, now)?.topic)
        assertEquals(Topic.STEPS_FAILED.name, brain.stepsResult(granted = false, now)?.topic)
    }

    /**
     * Лента спрашивает только про шаги телефона. Дорожку человек подключает сам — в окошке шагов: вопрос о ней
     * в ленте открывал поиск Bluetooth у того, кто хотел просто считать шаги.
     */
    @Test
    fun `о беговой дорожке лента не спрашивает — её подключают в окошке шагов`() {
        assertEquals(emptyList(), MascotQuestion.entries.filter { "дорожк" in it.text.lowercase() })
    }

    /** И про шаги, и про компьютер пора спросить в одну секунду: говорят всё равно по одному. */
    @Test
    fun `два предложения разом не задаются — второе ждёт другого дня`() = runTest {
        started()
        val brain = brain()

        val web = async { brain.offerWeb(used = { false }, clock = at(now)) }
        val steps = async { brain.offerSteps(used = { false }, clock = at(now)) }
        advanceUntilIdle()

        assertEquals(listOf(MascotQuestion.WEB), mascots.messages.value.mapNotNull { it.question })
        assertFalse(steps.isCompleted)

        brain.answerWeb(yes = false, address = null, now = now + 1.minutes)
        advanceUntilIdle()

        assertEquals(MascotQuestion.WEB, web.await()?.question)
        assertNull(steps.await(), "пока ждали, сегодня уже предложили другое")
    }

    @Test
    fun `выбор дорожки в окошке шагов Зёрнышко подтверждает`() = runTest {
        val brain = brain()

        assertEquals(Topic.TREADMILL_YES.name, brain.treadmillResult(chosen = "Umay-TM-F2AF", now = now)?.topic)
        assertEquals(Topic.TREADMILL_FAILED.name, brain.treadmillResult(chosen = null, now = now)?.topic)
    }

    /** Выбранную дорожку называют по имени: подключили не ту, из зала, — видно сразу. */
    @Test
    fun `выбранную дорожку Зёрнышко называет по имени`() = runTest {
        val said = brain().treadmillResult(chosen = "Umay-TM-F2AF", now = now)
        assertTrue("Umay-TM-F2AF" in said!!.text, said.text)
    }

    @Test
    fun `дорожку сменили — Зёрнышко называет новую и говорит что прежнюю забыл`() = runTest {
        val said = brain().treadmillResult(chosen = "WalkingPad-C2", now = now, before = "Umay-TM-F2AF")
        assertEquals(Topic.TREADMILL_CHANGED.name, said?.topic)
        assertTrue("WalkingPad-C2" in said!!.text, said.text)
    }

    @Test
    fun `ту же дорожку выбрали снова — это не смена`() = runTest {
        assertEquals(Topic.TREADMILL_YES.name, brain().treadmillResult(chosen = "WalkingPad-C2", now = now, before = "WalkingPad-C2")?.topic)
    }

    @Test
    fun `дорожку забыли — Зёрнышко называет её`() = runTest {
        val said = brain().answerTreadmillForgot("Umay-TM-F2AF", now)
        assertEquals(Topic.TREADMILL_FORGOT.name, said?.topic)
        assertTrue("Umay-TM-F2AF" in said!!.text, said.text)
    }

    /** «Вижу дорожку» — по имени и один раз после выбора: каждая прогулка и так кончается итогом. */
    @Test
    fun `подключилась дорожка — Зёрнышко называет её один раз после выбора`() = runTest {
        started()
        val brain = brain()
        brain.treadmillResult(chosen = "Umay-TM-F2AF", now = now)

        val seen = brain.tellTreadmillSeen("Umay-TM-F2AF", at(now + 1.hours))
        assertEquals(Topic.TREADMILL_SEEN.name, seen?.topic)
        assertTrue("Umay-TM-F2AF" in seen!!.text, seen.text)
        assertNull(brain.tellTreadmillSeen("Umay-TM-F2AF", at(now + 3.hours)))

        brain.treadmillResult(chosen = "WalkingPad-C2", now = now + 4.hours, before = "Umay-TM-F2AF")
        assertTrue("WalkingPad-C2" in brain.tellTreadmillSeen("WalkingPad-C2", at(now + 5.hours))!!.text)
    }

    /** Дорожку выбрали ещё до этой реплики: о ней скажут при первом подключении — и больше не будут. */
    @Test
    fun `дорожку выбрали давно — назовут при первом подключении`() = runTest {
        started()
        val brain = brain()
        assertEquals(Topic.TREADMILL_SEEN.name, brain.tellTreadmillSeen("Umay-TM-F2AF", at(now))?.topic)
        assertNull(brain.tellTreadmillSeen("Umay-TM-F2AF", at(now + 1.hours)))
    }

    /** Повторный тап по «Пишите» не должен второй раз спрашивать телефон. */
    @Test
    fun `на отвеченный вопрос про сообщения второй ответ не принимается`() = runTest {
        asked(MascotQuestion.WRITE)
        val brain = brain()
        brain.answerWrite(allow = true, now)

        assertFalse(brain.answerWrite(allow = false, now + 1.minutes))
        assertEquals(WriteConsent.ALLOWED, mascots.profileRow.value?.consent)
        assertEquals(Choice.YES, mascots.messages.value.single().choice)
    }

    @Test
    fun `«Не надо» переспрашивают через месяц`() {
        fun declined(ago: kotlin.time.Duration) =
            MascotProfileEntity(consent = WriteConsent.DECLINED, consentAt = (now - ago).toEpochMilliseconds())

        assertTrue(MascotProfileEntity().asksToWrite(now))
        assertFalse(MascotProfileEntity(consent = WriteConsent.ALLOWED).asksToWrite(now))
        assertFalse(declined(10.days).asksToWrite(now))
        assertTrue(declined(31.days).asksToWrite(now))
    }

    /** Часы, стоящие на [instant]: паузу между сообщениями отсчитывает виртуальное время теста. */
    private val PAGE = "http://192.168.1.5:47800/"

    /** Вчерашний обед из двух блюд — то, что можно повторить. [now] — 16:00, а обед предлагают в его часы. */
    private suspend fun lunchedYesterday(daysAgo: Int = 1) {
        eat("Гречка", noon - daysAgo.days)
        eat("Кефир", noon - daysAgo.days + 1.minutes)
    }

    private val noon = Instant.parse("2026-11-06T13:00:00Z")

    @Test
    fun `блюда сверх трёх считают словами`() = runTest {
        lunchedYesterday()
        eat("Суп", noon - 1.days + 2.minutes)
        eat("Компот", noon - 1.days + 3.minutes)

        assertEquals("Обед как вчера: гречка, кефир, суп и ещё одно блюдо? Запишу всё сразу.", brain().offerRepeat(at(noon))?.text)
    }

    @Test
    fun `вчерашний приём предлагают повторить вопросом с его блюдами`() = runTest {
        lunchedYesterday()

        val said = brain().offerRepeat(at(noon))

        assertEquals(MascotQuestion.REPEAT, said?.question)
        assertEquals("Обед как вчера: гречка, кефир? Запишу всё сразу.", said?.text)
    }

    @Test
    fun `повторять нечего или приём уже записан — молчат`() = runTest {
        eat("Гречка", noon - 1.days)
        assertNull(brain().offerRepeat(at(noon)), "одно блюдо и так стоит в подсказках")

        eat("Кефир", noon - 1.days)
        eat("Суп", noon - 30.minutes)
        assertNull(brain().offerRepeat(at(noon)), "обед уже записан")
    }

    @Test
    fun `не в часы приёма не предлагают`() = runTest {
        lunchedYesterday()

        assertNull(brain().offerRepeat(at(now)))
    }

    @Test
    fun `«да» отдаёт что и куда повторить и только раз`() = runTest {
        lunchedYesterday()
        val brain = brain()
        brain.offerRepeat(at(noon))

        assertEquals(RepeatMeal(MealType.LUNCH, today), brain.answerRepeat(yes = true, now))
        assertNull(brain.answerRepeat(yes = true, now), "второй тап ничего не запускает")
    }

    /** Отказались — спрашивают реже: через два дня, потом через четыре. Согласились — снова каждый день. */
    @Test
    fun `после отказов спрашивают всё реже`() = runTest {
        val brain = brain()
        // День вопроса пуст, а в канун него — обед из двух блюд.
        suspend fun askedAfter(days: Int): Boolean {
            diary.entries.value = emptyList()
            val day = noon + days.days
            eat("Гречка", day - 1.days)
            eat("Кефир", day - 1.days + 1.minutes)
            return brain.offerRepeat(at(day)) != null
        }

        assertTrue(askedAfter(0))
        brain.answerRepeat(yes = false, now)
        assertFalse(askedAfter(1))
        assertTrue(askedAfter(2))
        brain.answerRepeat(yes = false, now)
        assertFalse(askedAfter(5))
        assertTrue(askedAfter(6))
        brain.answerRepeat(yes = true, now)
        assertTrue(askedAfter(7))
    }

    private fun at(instant: Instant): Clock = object : Clock {
        override fun now(): Instant = instant
    }

    /** Человек уже ведёт дневник: вчера была запись, и знакомство позади. */
    private suspend fun started() {
        eat("Гречка", now - 1.days)
    }

    /** Вопрос, заданный минуту назад и ждущий ответа. */
    private suspend fun asked(question: MascotQuestion) = mascots.insert(
        MascotMessageEntity(
            mascot = question.mascot,
            topic = question.topic,
            text = question.text,
            lineIds = "",
            delivery = Delivery.FEED,
            dateEpochDay = today,
            createdAt = (now - 1.minutes).toEpochMilliseconds(),
        )
    )

    private fun message(mascot: Mascot) = MascotMessageEntity(
        mascot = mascot,
        topic = Topic.LONG_GAP.name,
        text = "Уже три часа без еды.",
        lineIds = "",
        delivery = Delivery.NOTIFICATION,
        dateEpochDay = today,
        createdAt = (now - 2.hours).toEpochMilliseconds(),
    )

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
