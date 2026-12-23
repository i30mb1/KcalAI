package n7.kcalai.feature.diary

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import n7.kcalai.assistant.FoodAssistant
import n7.kcalai.database.BodyMetricDao
import n7.kcalai.database.BodyMetricEntity
import n7.kcalai.database.Choice
import n7.kcalai.database.CachedProductDao
import n7.kcalai.database.CachedProductEntity
import n7.kcalai.database.ContributionDao
import n7.kcalai.database.ContributionEntity
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.database.DiaryDao
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.DishDao
import n7.kcalai.database.DishPartEntity
import n7.kcalai.database.EntryPartEntity
import n7.kcalai.database.GoalDao
import n7.kcalai.database.MealGapDismissEntity
import n7.kcalai.database.PersonalDao
import n7.kcalai.database.PortionSampleEntity
import n7.kcalai.database.RankerStateEntity
import n7.kcalai.database.RankerWeightEntity
import n7.kcalai.database.SuggestionEventEntity
import n7.kcalai.database.UserFoodDao
import n7.kcalai.database.UserFoodEntity
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.FoodRef
import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import n7.kcalai.personal.PersonalRepository
import n7.kcalai.repositories.DaySteps
import n7.kcalai.model.TreadmillSample
import n7.kcalai.model.Walk
import n7.kcalai.repositories.TreadmillPairing
import n7.kcalai.repositories.DiaryRepository
import n7.kcalai.repositories.DishRepository
import n7.kcalai.repositories.FoodDbSource
import n7.kcalai.repositories.FoodRepository
import n7.kcalai.repositories.RemoteProductSource
import n7.kcalai.resolver.TextFoodResolver
import n7.kcalai.model.Mascot
import n7.kcalai.mascot.MascotBrain
import n7.kcalai.mascot.FactsBuilder
import n7.kcalai.database.MascotProfileEntity
import n7.kcalai.database.MascotMessageEntity
import n7.kcalai.database.PeerOfferDao
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.database.SentOfferDao
import n7.kcalai.database.SentOfferEntity
import n7.kcalai.database.MascotDao
import n7.kcalai.database.Delivery
import kotlin.random.Random

/**
 * Экранная модель дневника со всем окружением в памяти.
 *
 * Репозитории настоящие, подменено только хранилище: проверяется то, что видит
 * человек, — лента, строка ввода, записи дня, — а не то, в каком порядке модель
 * дёргает зависимости. Справочника нет вовсе: поиск по нему падает, и модель
 * обязана пережить это так же, как переживает сбой на устройстве.
 */
internal class DiaryHarness(now: String = "2026-10-31T09:00:00Z") {

    val clock = MutableClock(Instant.parse(now))
    val zone = TimeZone.UTC

    val diaryDao = FakeDiaryDao()
    val goalDao = FakeGoalDao()
    val bodyMetricDao = FakeBodyMetricDao()
    val userFoodDao = FakeUserFoodDao()
    val mascotDao = FakeMascotDao()
    val peerOfferDao = FakePeerOfferDao()
    val sentOfferDao = FakeSentOfferDao()
    val dishDao = FakeDishDao()

    /** Одна на все экраны: отказ от подсказки переживает перезапуск, как в настоящей базе. */
    val personalDao = FakePersonalDao()

    /** Справочник по умолчанию не открывается: экрану он нужен в редких тестах. */
    var foodDb = FoodDbSource { error("справочник в этих тестах не открывается") }

    /** Сеть по умолчанию молчит — промах по коду. */
    var remote = RemoteProductSource { null }

    val today: Long get() = clock.now().toLocalDateTime(zone).date.toEpochDays()

    fun viewModel(
        dispatcher: CoroutineDispatcher,
        outbox: DiaryOutbox? = null,
        assistant: FoodAssistant? = null,
        peerOffers: PeerOfferDao? = null,
        peers: NearbyPeers? = null,
        browsers: Browsers? = null,
        daySteps: ((Long) -> Flow<DaySteps>)? = null,
        weekSteps: ((Long) -> Flow<List<Pair<Long, Int>>>)? = null,
        treadmillSeen: Flow<Boolean> = MutableStateFlow(false),
        treadmill: TreadmillPairing? = null,
        walks: ((Long) -> Flow<List<Walk>>)? = null,
        treadmillLive: Flow<TreadmillSample?> = MutableStateFlow(null),
        homeWidget: HomeWidget? = null,
    ): DiaryViewModel {
        val personal = PersonalRepository(diaryDao, personalDao, bodyMetricDao, goalDao, zone)
        val food = FoodRepository(
            foodDb = foodDb,
            userFoodDao = userFoodDao,
            cachedProductDao = FakeCachedProductDao(),
            contributionDao = FakeContributionDao(),
            remote = remote,
            dispatcher = dispatcher,
        )
        val brain = MascotBrain(
            dao = mascotDao,
            facts = FactsBuilder(diaryDao, goalDao, personal, zone),
            diaryDao = diaryDao,
            zone = zone,
            random = Random(1),
        )
        return DiaryViewModel(
            diary = DiaryRepository(diaryDao, goalDao, FakeContributionDao(), userFoodDao),
            resolver = TextFoodResolver(food, personal),
            personal = personal,
            food = food,
            brain = brain,
            dishes = DishRepository(userFoodDao, dishDao, diaryDao),
            outbox = outbox,
            peerOffers = peerOffers,
            sentOffers = sentOfferDao,
            peers = peers,
            browsers = browsers,
            assistant = assistant,
            daySteps = daySteps,
            weekSteps = weekSteps,
            treadmillSeen = treadmillSeen,
            treadmill = treadmill,
            walks = walks,
            treadmillLive = treadmillLive,
            homeWidget = homeWidget,
            clock = clock,
            zone = zone,
        )
    }

    /**
     * Запись, сделанная раньше, чем открылся экран.
     *
     * @param daysAgo в какой день она лежит; время — тот же час, что сейчас, но в тот день
     */
    suspend fun addEntry(
        name: String,
        grams: Int,
        meal: MealType,
        minutesAgo: Int = 30,
        daysAgo: Int = 0,
        kcal100: Int = 110,
        prot100: Int = 420,
        fat100: Int = 110,
        carb100: Int = 2_130,
        foodRef: String = "generic:7",
    ): DiaryEntryEntity {
        val entry = DiaryEntryEntity(
            dateEpochDay = today - daysAgo,
            meal = meal,
            displayName = name,
            grams = grams,
            kcal100 = kcal100,
            prot100 = prot100,
            fat100 = fat100,
            carb100 = carb100,
            source = EntrySource.TEXT,
            foodRef = foodRef,
            createdAt = clock.now().toEpochMilliseconds() - minutesAgo * 60_000L - daysAgo * DAY_MS,
        )
        val id = diaryDao.insert(entry)
        return entry.copy(id = id)
    }

    /** Сообщение персонажа, пришедшее раньше, чем открылся экран. */
    fun message(mascot: Mascot, text: String, minutesAgo: Int = 30) = MascotMessageEntity(
        mascot = mascot,
        topic = "LONG_GAP",
        text = text,
        lineIds = "",
        delivery = Delivery.NOTIFICATION,
        dateEpochDay = today,
        createdAt = clock.now().toEpochMilliseconds() - minutesAgo * 60_000L,
    )

    /** Продукт, который предложила бы модель: с порцией, чтобы его можно было записать тапом. */
    val kefir = FoodCandidate(
        ref = FoodRef.Generic(42),
        displayName = "Кефир 1%",
        nutriments = Nutriments(kcal100 = 40, prot100 = 300, fat100 = 100, carb100 = 400),
        servingG = 250,
    )

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}

/** Очередь отправки, у которой сервер то отвечает, то нет. Отправленное из очереди уходит. */
internal class FakeOutbox(
    var count: OutboxCount,
    var serverUp: Boolean,
    override val retriesInBackground: Boolean = true,
) : DiaryOutbox {
    /** Сколько раз отправляли. */
    var sends = 0

    /** Что отклонено «Не сейчас». */
    var declined: OutboxCount? = null

    override suspend fun pending(): OutboxCount = count
    override suspend fun reachable(): Boolean = serverUp
    override suspend fun declined(): OutboxCount? = declined
    override suspend fun decline(count: OutboxCount) {
        declined = count
    }

    /** День последнего ответа. */
    var answeredOn: Long? = null
    override suspend fun answeredOn(): Long? = answeredOn
    override suspend fun answered(day: Long) {
        answeredOn = day
    }

    override suspend fun send(): OutboxResult {
        sends++
        if (!serverUp) return OutboxResult.Unreachable
        val sent = count
        count = OutboxCount(scans = 0, products = 0)
        return OutboxResult.Sent(sent.scans, sent.products)
    }
}

internal class MutableClock(var instant: Instant) : Clock {
    override fun now(): Instant = instant
}

/** Как Room с автоключом: ноль — выдать новый id, иначе вставить с переданным. */
internal class FakeDiaryDao : DiaryDao {

    private val entries = MutableStateFlow<List<DiaryEntryEntity>>(emptyList())
    private var nextId = 1L

    /** База ещё не ответила на запрос дня — как на холодном старте, пока она открывается. */
    private val dayGate = MutableStateFlow(true)

    fun holdDay() {
        dayGate.value = false
    }

    fun releaseDay() {
        dayGate.value = true
    }

    fun entriesOn(dateEpochDay: Long): List<DiaryEntryEntity> =
        entries.value.filter { it.dateEpochDay == dateEpochDay }.sortedWith(ORDER)

    override suspend fun day(dateEpochDay: Long): List<DiaryEntryEntity> = entriesOn(dateEpochDay)

    override suspend fun insert(entry: DiaryEntryEntity): Long {
        val id = if (entry.id != 0L) entry.id else nextId++
        nextId = maxOf(nextId, id + 1)
        entries.value += entry.copy(id = id)
        return id
    }

    override fun observeDay(dateEpochDay: Long): Flow<List<DiaryEntryEntity>> =
        combine(dayGate, entries) { open, all -> open to all }
            .filter { (open, _) -> open }
            .map { (_, all) -> all.filter { it.dateEpochDay == dateEpochDay }.sortedWith(ORDER) }

    override suspend fun delete(id: Long) {
        entries.value = entries.value.filter { it.id != id }
    }

    override suspend fun recordedDays(): List<Long> = entries.value.map { it.dateEpochDay }.distinct().sortedDescending()

    override suspend fun countOf(foodRef: String): Int = entries.value.count { it.foodRef == foodRef }

    override suspend fun countNamed(name: String): Int = entries.value.count { it.foodRef == null && it.displayName == name }

    override suspend fun since(fromEpochDay: Long): List<DiaryEntryEntity> =
        entries.value.filter { it.dateEpochDay >= fromEpochDay }.sortedWith(ORDER)

    override fun observeSince(fromEpochDay: Long): Flow<List<DiaryEntryEntity>> =
        entries.map { all -> all.filter { it.dateEpochDay >= fromEpochDay }.sortedWith(ORDER) }

    override suspend fun findById(id: Long): DiaryEntryEntity? = entries.value.find { it.id == id }

    override suspend fun updateGrams(id: Long, grams: Int) {
        entries.value = entries.value.map { if (it.id == id) it.copy(grams = grams) else it }
    }

    override suspend fun updateMeal(id: Long, meal: MealType) {
        entries.value = entries.value.map { if (it.id == id) it.copy(meal = meal) else it }
    }


    override suspend fun renameFood(foodRef: String, shortName: String?) {
        entries.value = entries.value.map { if (it.foodRef == foodRef) it.copy(shortName = shortName) else it }
    }

    override suspend fun renameEntry(id: Long, shortName: String?) {
        entries.value = entries.value.map { if (it.id == id) it.copy(shortName = shortName) else it }
    }

    override suspend fun shortNameOf(foodRef: String): String? =
        entries.value.filter { it.foodRef == foodRef && it.shortName != null }.maxByOrNull { it.id }?.shortName

    override suspend fun lastGramsOf(foodRef: String): Int? =
        entries.value.filter { it.foodRef == foodRef }.maxWithOrNull(compareBy({ it.dateEpochDay }, { it.createdAt }, { it.id }))?.grams

    override suspend fun updateProduct(id: Long, name: String, kcal: Int, prot: Int, fat: Int, carb: Int, fiber: Int?) {
        entries.value = entries.value.map {
            if (it.id == id) it.copy(displayName = name, kcal100 = kcal, prot100 = prot, fat100 = fat, carb100 = carb, fiber100 = fiber) else it
        }
    }

    override suspend fun updatePortion(id: Long, name: String, kcal: Int, prot: Int, fat: Int, carb: Int, fiber: Int?, grams: Int) {
        entries.value = entries.value.map {
            if (it.id == id) it.copy(displayName = name, kcal100 = kcal, prot100 = prot, fat100 = fat, carb100 = carb, fiber100 = fiber, grams = grams) else it
        }
    }

    private companion object {
        val ORDER = compareBy<DiaryEntryEntity>({ it.dateEpochDay }, { it.createdAt }, { it.id })
    }
}

internal class FakeGoalDao : GoalDao {

    private val goals = MutableStateFlow<Map<Long, DailyGoalEntity>>(emptyMap())

    override suspend fun upsert(goal: DailyGoalEntity) {
        goals.value += goal.fromDateEpochDay to goal
    }

    override suspend fun goalFor(dateEpochDay: Long): DailyGoalEntity? = current(goals.value, dateEpochDay)

    override fun observeGoalFor(dateEpochDay: Long): Flow<DailyGoalEntity?> =
        goals.map { current(it, dateEpochDay) }

    override fun observeAll(): Flow<List<DailyGoalEntity>> =
        goals.map { all -> all.values.sortedBy { it.fromDateEpochDay } }

    private fun current(all: Map<Long, DailyGoalEntity>, day: Long): DailyGoalEntity? =
        all.values.filter { it.fromDateEpochDay <= day }.maxByOrNull { it.fromDateEpochDay }
}

internal class FakeBodyMetricDao : BodyMetricDao {

    val weights = mutableMapOf<Long, Int>()

    override suspend fun upsert(metric: BodyMetricEntity) {
        weights[metric.dateEpochDay] = metric.weightGrams
    }

    override suspend fun since(fromEpochDay: Long): List<BodyMetricEntity> =
        weights.filterKeys { it >= fromEpochDay }.map { (day, grams) -> BodyMetricEntity(day, grams, 0) }
}

internal class FakeUserFoodDao : UserFoodDao {

    private val foods = mutableListOf<UserFoodEntity>()

    fun add(barcode: String?, name: String, kcal100: Int, servingG: Int? = null): UserFoodEntity =
        UserFoodEntity(
            id = foods.size + 1L,
            barcode = barcode,
            name = name,
            kcal100 = kcal100,
            prot100 = 2_500,
            fat100 = 2_700,
            carb100 = 200,
            servingG = servingG,
            createdAt = 0,
        ).also { foods += it }

    override suspend fun insert(food: UserFoodEntity): Long {
        val stored = food.copy(id = foods.size + 1L)
        foods += stored
        return stored.id
    }

    override suspend fun update(food: UserFoodEntity) {
        // Не `replaceAll`: на Kotlin/Native он ещё экспериментальный, а подмена
        // одной строки по индексу того не стоит.
        foods.indices.forEach { i -> if (foods[i].id == food.id) foods[i] = food }
    }

    /**
     * Поиск по коду ждёт этого сигнала — как ждёт ответа сети на устройстве.
     * `null` — отвечает сразу. Нужно, чтобы застать экран посреди поиска.
     */
    var slowLookup: CompletableDeferred<Unit>? = null

    override suspend fun findByBarcode(barcode: String): UserFoodEntity? {
        slowLookup?.await()
        return foods.find { it.barcode == barcode }
    }

    override suspend fun findById(id: Long): UserFoodEntity? = foods.find { it.id == id }

    override suspend fun all(): List<UserFoodEntity> = foods.toList()
}

/** Состав своих блюд в памяти. */
internal class FakeDishDao : DishDao {
    private val rows = MutableStateFlow<List<DishPartEntity>>(emptyList())

    override suspend fun insert(parts: List<DishPartEntity>) {
        rows.value += parts.mapIndexed { i, part -> part.copy(id = rows.value.size + i + 1L) }
    }

    override suspend fun parts(dishId: Long): List<DishPartEntity> = rows.value.filter { it.dishId == dishId }.sortedBy { it.position }

    override suspend fun deleteParts(dishId: Long) {
        rows.value = rows.value.filter { it.dishId != dishId }
    }

    override suspend fun any(): Boolean = rows.value.isNotEmpty()

    override fun observeIds(): Flow<List<Long>> = rows.map { all -> all.map { it.dishId }.distinct() }

    override suspend fun dishIds(): List<Long> = rows.value.map { it.dishId }.distinct()

    private val entryRows = mutableListOf<EntryPartEntity>()

    override suspend fun insertEntryParts(parts: List<EntryPartEntity>) {
        parts.forEach { entryRows += it.copy(id = entryRows.size + 1L) }
    }

    override suspend fun entryParts(entryId: Long, createdAt: Long): List<EntryPartEntity> =
        entryRows.filter { it.entryId == entryId && it.entryCreatedAt == createdAt }.sortedBy { it.position }

    override suspend fun deleteEntryParts(entryId: Long) {
        entryRows.removeAll { it.entryId == entryId }
    }
}

internal class FakeCachedProductDao : CachedProductDao {
    private val products = mutableMapOf<String, CachedProductEntity>()

    override suspend fun insert(product: CachedProductEntity) {
        products[product.gtin] = product
    }

    override suspend fun findByGtin(gtin: String): CachedProductEntity? = products[gtin]
}

internal class FakeContributionDao : ContributionDao {
    private val queue = mutableListOf<ContributionEntity>()

    override suspend fun insert(contribution: ContributionEntity): Long {
        queue += contribution.copy(id = queue.size + 1L)
        return queue.size.toLong()
    }

    override suspend fun dropPending(gtin: String) {
        queue.removeAll { it.gtin == gtin && it.sentAt == null }
    }

    override suspend fun pending(limit: Int): List<ContributionEntity> =
        queue.filter { it.sentAt == null }.take(limit)

    override suspend fun pendingCount(): Int = queue.count { it.sentAt == null }

    override suspend fun markSent(ids: List<Long>, sentAt: Long) {
        queue.indices.forEach { i -> if (queue[i].id in ids) queue[i] = queue[i].copy(sentAt = sentAt) }
    }
}

/** Журнал подтверждений и порции копятся как в настоящей базе, веса ранжирования — стартовые. */
internal class FakePersonalDao : PersonalDao {
    private val dismissed = mutableListOf<MealGapDismissEntity>()
    private var nextId = 1L

    val events = mutableListOf<SuggestionEventEntity>()
    val samples = mutableListOf<PortionSampleEntity>()

    override suspend fun insertEvent(event: SuggestionEventEntity): Long {
        events += event.copy(id = nextId)
        return nextId++
    }

    override suspend fun insertPortionSample(sample: PortionSampleEntity) {
        samples += sample.copy(id = nextId++)
    }

    /** Как настоящая база, отвечает не сразу: экран за это время успевает нарисоваться. */
    override suspend fun portionSamples(refKey: String, limit: Int): List<PortionSampleEntity> {
        delay(1)
        return samples.filter { it.refKey == refKey }
            .sortedWith(compareByDescending<PortionSampleEntity> { it.createdAt }.thenByDescending { it.id })
            .take(limit)
    }

    override suspend fun trimPortionSamples(refKey: String, keep: Int) = Unit
    override suspend fun rankerWeights(): List<RankerWeightEntity> = emptyList()
    override suspend fun upsertRankerWeights(weights: List<RankerWeightEntity>) = Unit
    override suspend fun rankerState(): RankerStateEntity? = null
    override suspend fun upsertRankerState(state: RankerStateEntity) = Unit

    private var planDeclined: Long? = null
    override suspend fun declinePlan(decline: n7.kcalai.database.PlanDeclineEntity) {
        planDeclined = decline.dateEpochDay
    }
    override suspend fun planDeclinedOn(): Long? = planDeclined

    override suspend fun dismissMealGap(dismiss: MealGapDismissEntity) {
        dismissed += dismiss
    }

    override suspend fun dismissedMeals(dateEpochDay: Long): List<MealType> =
        dismissed.filter { it.dateEpochDay == dateEpochDay }.map { it.meal }

    override suspend fun trimDismissed(beforeEpochDay: Long) {
        dismissed.removeAll { it.dateEpochDay < beforeEpochDay }
    }
}

/** Сообщения и профиль персонажей в памяти. */
/** Предложения соседа: отвечаются по id и один раз, как в настоящем запросе. */
internal class FakePeerOfferDao : PeerOfferDao {

    val offers = MutableStateFlow<List<PeerOfferEntity>>(emptyList())
    private var nextId = 1L

    override suspend fun insert(offer: PeerOfferEntity): Long {
        val id = nextId++
        offers.value += offer.copy(id = id)
        return id
    }

    override fun observeDay(dateEpochDay: Long): Flow<List<PeerOfferEntity>> =
        offers.map { all -> all.filter { it.dateEpochDay == dateEpochDay }.sortedWith(compareBy({ it.createdAt }, { it.id })) }

    override suspend fun findById(id: Long): PeerOfferEntity? = offers.value.find { it.id == id }

    // Настоящий запрос уходит в поток базы — пока он идёт, успевает начаться следующий.
    override suspend fun countSame(day: Long, from: String, food: String, grams: Int): Int {
        val same = offers.value.count { it.dateEpochDay == day && it.fromName == from && it.displayName == food && it.grams == grams }
        yield()
        return same
    }

    override suspend fun hide(id: Long, at: Long) {
        offers.value = offers.value.map { if (it.id == id && it.choice != null) it.copy(hiddenAt = at) else it }
    }

    override suspend fun answer(id: Long, choice: Choice): Int {
        val waiting = offers.value.count { it.id == id && it.choice == null }
        offers.value = offers.value.map { if (it.id == id && it.choice == null) it.copy(choice = choice) else it }
        return waiting
    }

    override suspend fun waitingCount(day: Long): Int = offers.value.count { it.dateEpochDay == day && it.choice == null }

    override suspend fun repeat(day: Long, from: String, food: String, grams: Int, key: String?): Int {
        fun same(it: PeerOfferEntity) =
            it.dateEpochDay == day && it.fromName == from && it.displayName == food && it.grams == grams && it.choice == null
        val waiting = offers.value.count(::same)
        offers.value = offers.value.map { if (same(it)) it.copy(replyKey = key ?: it.replyKey) else it }
        return waiting
    }

    override suspend fun countKey(key: String): Int = offers.value.count { it.replyKey == key }

    override suspend fun unreplied(since: Long): List<PeerOfferEntity> =
        offers.value.filter { it.choice != null && it.replyKey != null && it.repliedAt == null && it.createdAt >= since }

    override suspend fun markReplied(id: Long, at: Long) {
        offers.value = offers.value.map { if (it.id == id) it.copy(repliedAt = at) else it }
    }
}

/** Отправленная еда в памяти. */
internal class FakeSentOfferDao : SentOfferDao {

    private val sent = MutableStateFlow<List<SentOfferEntity>>(emptyList())

    override suspend fun insert(offer: SentOfferEntity): Long {
        val id = sent.value.size + 1L
        sent.value += offer.copy(id = id)
        return id
    }

    override fun observeDay(dateEpochDay: Long): Flow<List<SentOfferEntity>> =
        sent.map { all -> all.filter { it.dateEpochDay == dateEpochDay } }

    override suspend fun findById(id: Long): SentOfferEntity? = sent.value.find { it.id == id }

    override suspend fun countKey(key: String): Int = sent.value.count { it.replyKey == key }

    override suspend fun markDelivered(id: Long) = change({ it.id == id }) { it.copy(delivered = true) }

    override suspend fun answer(key: String, choice: Choice) =
        change({ it.replyKey == key && it.choice == null }) { it.copy(choice = choice, delivered = true) }

    override suspend fun hide(id: Long, at: Long) = change({ it.id == id }) { it.copy(hiddenAt = at) }

    private fun change(which: (SentOfferEntity) -> Boolean, how: (SentOfferEntity) -> SentOfferEntity) {
        sent.value = sent.value.map { if (which(it)) how(it) else it }
    }
}

internal class FakeMascotDao : MascotDao {

    override suspend fun lastSaid(topic: String): Long? =
        messages.value.filter { it.topic == topic }.maxOfOrNull { it.createdAt }

    val messages = MutableStateFlow<List<MascotMessageEntity>>(emptyList())
    val profileRow = MutableStateFlow<MascotProfileEntity?>(null)
    private var nextId = 1L

    override suspend fun insert(message: MascotMessageEntity): Long {
        val id = nextId++
        messages.value += message.copy(id = id)
        return id
    }

    override fun observeDay(dateEpochDay: Long): Flow<List<MascotMessageEntity>> =
        messages.map { all -> all.filter { it.dateEpochDay == dateEpochDay }.sortedWith(compareBy({ it.createdAt }, { it.id })) }

    override suspend fun day(dateEpochDay: Long): List<MascotMessageEntity> =
        messages.value.filter { it.dateEpochDay == dateEpochDay }.sortedWith(compareBy({ it.createdAt }, { it.id }))

    override suspend fun recent(limit: Int): List<MascotMessageEntity> =
        messages.value.sortedWith(compareByDescending<MascotMessageEntity> { it.createdAt }.thenByDescending { it.id }).take(limit)

    override suspend fun findById(id: Long): MascotMessageEntity? = messages.value.find { it.id == id }

    override suspend fun hide(id: Long, at: Long) {
        messages.value = messages.value.map { if (it.id == id) it.copy(hiddenAt = at) else it }
    }

    override suspend fun history(topic: String, limit: Int): List<MascotMessageEntity> =
        messages.value.filter { it.topic == topic }
            .sortedWith(compareByDescending<MascotMessageEntity> { it.createdAt }.thenByDescending { it.id }).take(limit)

    override suspend fun markOpened(id: Long, at: Long) {
        messages.value = messages.value.map { if (it.id == id && it.openedAt == null) it.copy(openedAt = at) else it }
    }

    override suspend fun markAllOpened(at: Long) {
        messages.value = messages.value.map { if (it.openedAt == null) it.copy(openedAt = at) else it }
    }

    override suspend fun answer(topic: String, choice: Choice): Int {
        val waiting = messages.value.count { it.topic == topic && it.choice == null }
        messages.value = messages.value.map { if (it.topic == topic && it.choice == null) it.copy(choice = choice) else it }
        return waiting
    }

    override fun observeProfile(): Flow<MascotProfileEntity?> = profileRow

    override suspend fun profile(): MascotProfileEntity? = profileRow.value

    override suspend fun upsertProfile(profile: MascotProfileEntity) {
        profileRow.value = profile
    }
}
