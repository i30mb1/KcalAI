package n7.kcalai.repositories

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import n7.kcalai.database.DiaryDao
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.DishDao
import n7.kcalai.database.DishPartEntity
import n7.kcalai.database.EntryPartEntity
import n7.kcalai.database.UserFoodDao
import n7.kcalai.database.UserFoodEntity
import n7.kcalai.database.nutriments
import n7.kcalai.model.Dish
import n7.kcalai.model.DishPart
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodRef
import n7.kcalai.model.mix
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
        val id = create(dish, now)

        val first = ordered.first()
        ordered.forEach { diaryDao.delete(it.id) }
        return diaryDao.insert(
            first.copy(
                id = 0,
                displayName = title,
                // Короткое имя досталось бы от первого продукта — и лента звала бы блюдо им.
                shortName = null,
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

    /** Своё блюдо — продукт с КБЖУ на 100 г из состава и составом рядом. @return id продукта */
    private suspend fun create(dish: Dish, now: Long): Long {
        val per100 = dish.nutriments
        val id = userFoodDao.insert(
            UserFoodEntity(
                barcode = null,
                name = dish.name,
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
        return id
    }

    /**
     * Блюдо, которое прислали, — своим блюдом: так его запись под плёнкой и раскрывается в продукты, а в следующий
     * раз оно найдётся поиском. Такое же блюдо уже есть (то же название и те же продукты) — второго не заводим.
     *
     * @return id своего продукта-блюда
     */
    suspend fun adopt(name: String, parts: List<DishPart>, now: Long): Long {
        val title = name.trim()
        val names = parts.map { it.name }
        for (id in dishDao.dishIds()) {
            val food = userFoodDao.findById(id) ?: continue
            if (food.name == title && dishDao.parts(id).map { it.name } == names) return id
        }
        return create(Dish(id = 0, name = title, parts = parts), now)
    }

    /**
     * Состав записи блюда — ровно такой, как прислали: блюдо своё, но в этот раз продукты могли лечь иначе.
     * Совпадает с составом блюда — запись берёт его, своих строк ей не нужно.
     */
    suspend fun fit(entryId: Long, parts: List<DishPart>) {
        val entry = diaryDao.findById(entryId) ?: return
        if (partsOf(entry) == parts) return
        keep(entry, parts)
    }

    /**
     * Состав своего блюда на [grams] — что уходит соседу вместе с едой.
     *
     * @return `null` — продукт не блюдо
     */
    suspend fun partsFor(food: FoodRef, grams: Int): List<DishPart>? {
        val id = (food as? FoodRef.User)?.id ?: return null
        val parts = dishDao.parts(id).map { DishPart(it.name, it.grams, it.nutriments()) }.ifEmpty { return null }
        return parts.scaled(grams)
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

        // Свой состав у записи — это всё блюдо, только поправленное: после правки рецепта она на весь новый рецепт.
        val whole = entry.grams == dish.grams || dishDao.entryParts(entry.id, entry.createdAt).isNotEmpty()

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
        // Эта запись — уже по новому рецепту: свой прежний состав ей больше не нужен.
        dishDao.deleteEntryParts(entry.id)

        val portion = if (whole) edited.grams else entry.grams
        diaryDao.updatePortion(entry.id, edited.name, per100.kcal100, per100.prot100, per100.fat100, per100.carb100, per100.fiber100, portion)
        // Блюдо зовут так, как назвали: чужое короткое имя могло остаться от первого продукта.
        diaryDao.renameEntry(entry.id, null)
        return diaryDao.findById(entry.id)
    }

    /** Есть ли хоть одно своё блюдо. */
    suspend fun any(): Boolean = dishDao.any()

    /** Свои продукты, которые блюда, — потоком: их плашки в ленте под плёнкой. */
    fun observeIds(): Flow<Set<Long>> = dishDao.observeIds().map { it.toSet() }

    /**
     * Те же блюда разово — снимок, а не подписка: по нему решают, рассказывать ли о блюдах дальше.
     *
     * Не `observeIds().first()`: `first` останавливает Room-поток исключением, а на Kotlin/Native
     * каждое исключение раскручивает стек через dyld.
     */
    suspend fun ids(): Set<Long> = dishDao.dishIds().toSet()

    /**
     * Состав записи блюда на её вес: свой, если его поправляли для этой записи, иначе — состав самого блюда.
     * Вес записи меняли целиком («половина») — продукты той же долей.
     *
     * @return `null` — запись не блюдо
     */
    suspend fun partsOf(entry: DiaryEntryEntity): List<DishPart>? {
        val own = dishDao.entryParts(entry.id, entry.createdAt).map { DishPart(it.name, it.grams, it.nutriments(), it.removed) }
        val parts = own.ifEmpty { dishOf(entry)?.parts ?: return null }
        if (own.isEmpty() && parseFoodRef(entry.foodRef) !is FoodRef.User) return null
        return parts.scaled(entry.grams)
    }

    /**
     * Поправили продукт в раскрытом блюде — только для этой записи: «сегодня без огурца». Запись
     * пересчитывается по своему составу, рецепт блюда остаётся прежним. Ноль убирает продукт: он остаётся
     * в составе зачёркнутым, с прежним весом, — тап вернёт его, см. [restorePart].
     *
     * @return запись после правки; `null` — не блюдо или убрали бы последний продукт
     */
    suspend fun setPart(entry: DiaryEntryEntity, index: Int, grams: Int): DiaryEntryEntity? {
        val current = partsOf(entry) ?: return null
        if (index !in current.indices) return null
        return keep(
            entry,
            current.mapIndexed { i, part ->
                when {
                    i != index -> part
                    grams <= 0 -> part.copy(removed = true)
                    else -> part.copy(grams = grams, removed = false)
                }
            },
        )
    }

    /**
     * Тап по продукту раскрытого блюда — в приложении и на странице одинаково: зачеркнуть (сегодня его не было)
     * или вернуть. Последний не зачёркивается: убрать всё — это удалить запись.
     *
     * @return запись после правки; `null` — не блюдо или это последний продукт
     */
    suspend fun togglePart(entry: DiaryEntryEntity, index: Int): DiaryEntryEntity? {
        val part = partsOf(entry)?.getOrNull(index) ?: return null
        return if (part.removed) restorePart(entry, index) else setPart(entry, index, 0)
    }

    /** Вернуть убранный продукт в эту запись — с тем весом, что был. */
    suspend fun restorePart(entry: DiaryEntryEntity, index: Int): DiaryEntryEntity? {
        val current = partsOf(entry) ?: return null
        if (index !in current.indices) return null
        return keep(entry, current.mapIndexed { i, part -> if (i == index) part.copy(removed = false) else part })
    }

    /** Свой состав записи — в базу, сама запись — по нему. Всё убрано — не сохраняется. */
    private suspend fun keep(entry: DiaryEntryEntity, parts: List<DishPart>): DiaryEntryEntity? {
        if (parts.none { !it.removed }) return null
        val per100 = mix(parts)

        dishDao.deleteEntryParts(entry.id)
        dishDao.insertEntryParts(
            parts.mapIndexed { i, part ->
                EntryPartEntity(
                    entryId = entry.id,
                    entryCreatedAt = entry.createdAt,
                    position = i,
                    name = part.name,
                    grams = part.grams,
                    kcal100 = part.nutriments.kcal100,
                    prot100 = part.nutriments.prot100,
                    fat100 = part.nutriments.fat100,
                    carb100 = part.nutriments.carb100,
                    fiber100 = part.nutriments.fiber100,
                    removed = part.removed,
                )
            }
        )
        diaryDao.updatePortion(
            entry.id, entry.displayName, per100.kcal100, per100.prot100, per100.fat100, per100.carb100, per100.fiber100,
            grams = parts.filterNot { it.removed }.sumOf { it.grams },
        )
        return diaryDao.findById(entry.id)
    }
}

/** Состав на другой вес — продукты той же долей. Убранное в вес не входит и с ним не растягивается: вернут — с тем весом, что был. */
private fun List<DishPart>.scaled(grams: Int): List<DishPart> {
    val total = filterNot { it.removed }.sumOf { it.grams }
    if (total <= 0 || total == grams) return this
    return map { part ->
        if (part.removed) part else part.copy(grams = ((part.grams.toLong() * grams + total / 2) / total).toInt().coerceAtLeast(1))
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

private fun EntryPartEntity.nutriments(): Nutriments =
    Nutriments(kcal100 = kcal100, prot100 = prot100, fat100 = fat100, carb100 = carb100, fiber100 = fiber100)
