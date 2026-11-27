package n7.kcalai.repositories

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import n7.kcalai.database.DiaryDao
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.DishDao
import n7.kcalai.database.DishPartEntity
import n7.kcalai.database.UserFoodDao
import n7.kcalai.database.UserFoodEntity
import n7.kcalai.database.nutriments
import n7.kcalai.model.Dish
import n7.kcalai.model.DishPart
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodRef
import n7.kcalai.model.Nutriments
import n7.kcalai.model.parseFoodRef
import n7.kcalai.model.serialize

/**
 * Свои блюда: пузырёк, сохранённый под одним названием.
 *
 * Блюдо — обычный свой продукт: КБЖУ на 100 г из состава, порция — общий вес. Поэтому оно само
 * находится поиском и встаёт в подсказки; состав лежит рядом, чтобы его было видно и можно поправить.
 * Кода у блюда нет, и в общую базу оно не уходит.
 */
class DishRepository(
    private val userFoodDao: UserFoodDao,
    private val dishDao: DishDao,
    private val diaryDao: DiaryDao,
) {

    /**
     * Записи пузырька — одним блюдом: заводится свой продукт с составом, а записи становятся одной —
     * на месте первой, в её приём, весом всего набора.
     *
     * @return id записи блюда; `null` — продукт один или названия нет
     */
    suspend fun save(name: String, entries: List<DiaryEntryEntity>, now: Long): Long? {
        val title = name.trim()
        if (title.isEmpty() || entries.size < 2) return null
        val ordered = entries.sortedWith(compareBy({ it.createdAt }, { it.id }))
        val dish = Dish(id = 0, name = title, parts = ordered.map { DishPart(it.displayName, it.grams, it.nutriments()) })
        val per100 = dish.nutriments

        val id = userFoodDao.insert(
            UserFoodEntity(
                barcode = null,
                name = title,
                kcal100 = per100.kcal100,
                prot100 = per100.prot100,
                fat100 = per100.fat100,
                carb100 = per100.carb100,
                servingG = dish.grams,
                createdAt = now,
                fiber100 = per100.fiber100,
            )
        )
        dishDao.insert(dish.parts.toRows(id))

        val first = ordered.first()
        ordered.forEach { diaryDao.delete(it.id) }
        return diaryDao.insert(
            first.copy(
                id = 0,
                displayName = title,
                grams = dish.grams,
                kcal100 = per100.kcal100,
                prot100 = per100.prot100,
                fat100 = per100.fat100,
                carb100 = per100.carb100,
                fiber100 = per100.fiber100,
                source = EntrySource.MANUAL,
                foodRef = FoodRef.User(id).serialize(),
            )
        )
    }

    /** Блюдо записи; `null` — запись не блюдо. */
    suspend fun dishOf(entry: DiaryEntryEntity): Dish? {
        val id = (parseFoodRef(entry.foodRef) as? FoodRef.User)?.id ?: return null
        val parts = dishDao.parts(id).takeIf { it.isNotEmpty() } ?: return null
        val food = userFoodDao.findById(id) ?: return null
        return Dish(id = id, name = food.name, parts = parts.map { DishPart(it.name, it.grams, it.nutriments()) })
    }

    /**
     * Поправили блюдо из записи: название и вес составляющих ([grams] — по порядку состава, ноль убирает).
     * Меняется само блюдо — следующие записи будут уже такими — и эта запись. Прошлые записи остаются
     * как были: дневник хранит снимки.
     *
     * Съели всё блюдо — запись и после правки на всё блюдо; часть — вес записи прежний.
     *
     * @return запись после правки; `null` — не блюдо или в составе ничего не осталось
     */
    suspend fun update(entry: DiaryEntryEntity, name: String, grams: List<Int>): DiaryEntryEntity? {
        val dish = dishOf(entry) ?: return null
        val parts = dish.parts.zip(grams) { part, g -> part.copy(grams = g) }.filter { it.grams > 0 }
        if (parts.isEmpty()) return null
        val edited = dish.copy(name = name.trim().ifEmpty { dish.name }, parts = parts)
        val per100 = edited.nutriments

        val food = userFoodDao.findById(dish.id) ?: return null
        userFoodDao.update(
            food.copy(
                name = edited.name,
                kcal100 = per100.kcal100,
                prot100 = per100.prot100,
                fat100 = per100.fat100,
                carb100 = per100.carb100,
                fiber100 = per100.fiber100,
                servingG = edited.grams,
            )
        )
        dishDao.deleteParts(dish.id)
        dishDao.insert(parts.toRows(dish.id))

        val portion = if (entry.grams == dish.grams) edited.grams else entry.grams
        diaryDao.updateProduct(entry.id, edited.name, per100.kcal100, per100.prot100, per100.fat100, per100.carb100, per100.fiber100)
        diaryDao.updateGrams(entry.id, portion)
        return diaryDao.findById(entry.id)
    }

    /** Есть ли хоть одно своё блюдо. */
    suspend fun any(): Boolean = dishDao.any()

    /** Свои продукты, которые блюда, — потоком: их плашки в ленте под плёнкой. */
    fun observeIds(): Flow<Set<Long>> = dishDao.observeIds().map { it.toSet() }

    suspend fun ids(): Set<Long> = observeIds().first()

    /**
     * Раскрыть запись блюда: на её месте снова продукты состава, каждый своей записью, — чтобы поправить
     * съеденное сегодня. Съели часть блюда — продукты той же частью. Само блюдо остаётся как было.
     *
     * @return раскрыто ли; `false` — запись не блюдо
     */
    suspend fun unfold(entry: DiaryEntryEntity): Boolean {
        val dish = dishOf(entry) ?: return false
        diaryDao.delete(entry.id)
        dish.parts.forEachIndexed { index, part ->
            val grams = if (dish.grams > 0) ((part.grams.toLong() * entry.grams + dish.grams / 2) / dish.grams).toInt() else part.grams
            diaryDao.insert(
                entry.copy(
                    id = 0,
                    displayName = part.name,
                    grams = grams.coerceAtLeast(1),
                    kcal100 = part.nutriments.kcal100,
                    prot100 = part.nutriments.prot100,
                    fat100 = part.nutriments.fat100,
                    carb100 = part.nutriments.carb100,
                    fiber100 = part.nutriments.fiber100,
                    foodRef = null,
                    // На месте блюда и в том же порядке, что в составе.
                    createdAt = entry.createdAt + index,
                )
            )
        }
        return true
    }
}

private fun List<DishPart>.toRows(dishId: Long): List<DishPartEntity> = mapIndexed { index, part ->
    DishPartEntity(
        dishId = dishId,
        position = index,
        name = part.name,
        grams = part.grams,
        kcal100 = part.nutriments.kcal100,
        prot100 = part.nutriments.prot100,
        fat100 = part.nutriments.fat100,
        carb100 = part.nutriments.carb100,
        fiber100 = part.nutriments.fiber100,
    )
}

private fun DishPartEntity.nutriments(): Nutriments =
    Nutriments(kcal100 = kcal100, prot100 = prot100, fat100 = fat100, carb100 = carb100, fiber100 = fiber100)
