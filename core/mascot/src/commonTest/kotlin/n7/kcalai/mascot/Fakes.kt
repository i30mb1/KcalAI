package n7.kcalai.mascot

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import n7.kcalai.database.BodyMetricDao
import n7.kcalai.database.BodyMetricEntity
import n7.kcalai.database.Choice
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.database.DiaryDao
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.GoalDao
import n7.kcalai.database.MascotDao
import n7.kcalai.database.MascotMessageEntity
import n7.kcalai.database.MascotProfileEntity
import n7.kcalai.database.MealGapDismissEntity
import n7.kcalai.database.PersonalDao
import n7.kcalai.database.PortionSampleEntity
import n7.kcalai.database.RankerStateEntity
import n7.kcalai.database.RankerWeightEntity
import n7.kcalai.database.SuggestionEventEntity
import n7.kcalai.database.WalkDao
import n7.kcalai.database.WalkEntity
import n7.kcalai.model.MealType

/** Дневник в памяти: тот же порядок, что у Room, — день, время, id. */
internal class FakeDiaryDao : DiaryDao {
    val entries = MutableStateFlow<List<DiaryEntryEntity>>(emptyList())
    private var nextId = 1L

    override suspend fun insert(entry: DiaryEntryEntity): Long {
        val id = if (entry.id != 0L) entry.id else nextId++
        nextId = maxOf(nextId, id + 1)
        entries.value += entry.copy(id = id)
        return id
    }

    override fun observeDay(dateEpochDay: Long): Flow<List<DiaryEntryEntity>> =
        entries.map { all -> all.filter { it.dateEpochDay == dateEpochDay }.sortedWith(ORDER) }

    override suspend fun day(dateEpochDay: Long): List<DiaryEntryEntity> =
        entries.value.filter { it.dateEpochDay == dateEpochDay }.sortedWith(ORDER)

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
    val goals = MutableStateFlow<Map<Long, DailyGoalEntity>>(emptyMap())

    override suspend fun upsert(goal: DailyGoalEntity) {
        goals.value += goal.fromDateEpochDay to goal
    }

    override suspend fun goalFor(dateEpochDay: Long): DailyGoalEntity? =
        goals.value.values.filter { it.fromDateEpochDay <= dateEpochDay }.maxByOrNull { it.fromDateEpochDay }

    override fun observeGoalFor(dateEpochDay: Long): Flow<DailyGoalEntity?> =
        goals.map { all -> all.values.filter { it.fromDateEpochDay <= dateEpochDay }.maxByOrNull { it.fromDateEpochDay } }

    override fun observeAll(): Flow<List<DailyGoalEntity>> = goals.map { all -> all.values.sortedBy { it.fromDateEpochDay } }
}

internal class FakeBodyMetricDao : BodyMetricDao {
    override suspend fun upsert(metric: BodyMetricEntity) = Unit
    override suspend fun since(fromEpochDay: Long): List<BodyMetricEntity> = emptyList()
}

internal class FakePersonalDao : PersonalDao {
    private val dismissed = mutableSetOf<MealGapDismissEntity>()

    override suspend fun insertEvent(event: SuggestionEventEntity): Long = 1
    override suspend fun insertPortionSample(sample: PortionSampleEntity) = Unit
    override suspend fun portionSamples(refKey: String, limit: Int): List<PortionSampleEntity> = emptyList()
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

/** Сообщения и профиль в памяти. */
internal class FakeMascotDao : MascotDao {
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

    override suspend fun lastSaid(topic: String): Long? =
        messages.value.filter { it.topic == topic }.maxOfOrNull { it.createdAt }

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

internal class FakeWalkDao : WalkDao {
    private val rows = MutableStateFlow<List<WalkEntity>>(emptyList())

    override suspend fun upsert(walk: WalkEntity) {
        rows.value = (rows.value.filter { it.startedAt != walk.startedAt } + walk).sortedBy { it.startedAt }
    }

    override suspend fun last(): WalkEntity? = rows.value.lastOrNull()

    override fun observeLast(): Flow<WalkEntity?> = rows.map { it.lastOrNull() }

    override fun observeDays(from: Long, to: Long): Flow<List<WalkEntity>> = rows.map { list -> list.filter { it.dateEpochDay in from..to } }

    override suspend fun day(dateEpochDay: Long): List<WalkEntity> = rows.value.filter { it.dateEpochDay == dateEpochDay }

    override suspend fun markTold(startedAt: Long, at: Long) {
        rows.value = rows.value.map { if (it.startedAt == startedAt) it.copy(toldAt = at) else it }
    }
}
