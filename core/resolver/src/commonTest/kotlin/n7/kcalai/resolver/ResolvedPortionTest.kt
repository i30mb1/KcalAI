package n7.kcalai.resolver

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import n7.kcalai.database.CachedProductDao
import n7.kcalai.database.CachedProductEntity
import n7.kcalai.database.ContributionDao
import n7.kcalai.database.ContributionEntity
import n7.kcalai.database.UserFoodDao
import n7.kcalai.database.UserFoodEntity
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.FoodRef
import n7.kcalai.model.Nutriments
import n7.kcalai.personal.PersonalContext
import n7.kcalai.personal.Personalization
import n7.kcalai.repositories.FoodDbSource
import n7.kcalai.repositories.FoodRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Один продукт — один вес: и набранный в строке, и пришедший со сканера. */
class ResolvedPortionTest {

    /** Что знает о порции персонализация. */
    private var personal = emptyMap<String, Int>()

    /** Вес последней записи в дневнике. */
    private var last: Int? = null

    private val personalization = object : Personalization {
        override suspend fun portionUnits(food: FoodCandidate): Map<String, Int> = personal
        override suspend fun lastGrams(ref: FoodRef): Int? = last
        override suspend fun rerank(candidates: List<FoodCandidate>, context: PersonalContext) = candidates
    }

    private val mix = FoodCandidate(FoodRef.User(1), "Asia Mix", Nutriments(100, 100, 100, 100), servingG = null)

    /** Свой продукт находится без справочника: выдача из одного набирается им. */
    private fun resolver(servingG: Int?) = TextFoodResolver(
        foods = FoodRepository(
            foodDb = FoodDbSource { error("справочник не нужен") },
            userFoodDao = OneFood(
                UserFoodEntity(
                    id = 1, barcode = null, name = "Asia Mix", kcal100 = 100, prot100 = 100, fat100 = 100, carb100 = 100,
                    servingG = servingG, createdAt = 0,
                )
            ),
            cachedProductDao = NoCache,
            contributionDao = NoQueue,
            remote = { null },
            dispatcher = Dispatchers.Unconfined,
        ),
        personalization = personalization,
    )

    /** Вес из поиска и со сканера — и обязан совпасть. */
    private fun offered(servingG: Int?): Int = runBlocking {
        val resolver = resolver(servingG)
        val typed = resolver.suggest("asia mix", limit = 1).single().grams
        val scanned = resolver.resolve(mix.copy(servingG = servingG), EntrySource.BARCODE).grams
        assertEquals(typed, scanned, "поиск и сканер разошлись")
        scanned
    }

    @Test
    fun `личная порция важнее порции справочника`() {
        personal = mapOf(Units.PORTION to 200)

        assertEquals(200, offered(servingG = 30))
        assertEquals(200, offered(servingG = null))
    }

    @Test
    fun `личной порции нет — порция справочника а без неё сто грамм`() {
        assertEquals(30, offered(servingG = 30))
        assertEquals(100, offered(servingG = null))
        assertEquals(100, offered(servingG = 0))
    }

    /** Записанное до того, как порции стали запоминаться, работает сразу. */
    @Test
    fun `порции не знаем никакой — вес последней записи вместо ста грамм`() {
        last = 180

        assertEquals(180, offered(servingG = null))
        assertEquals(30, offered(servingG = 30))
        personal = mapOf(Units.PORTION to 200)
        assertEquals(200, offered(servingG = null))
    }

    /** В записи — всё съеденное, а не одна порция. */
    @Test
    fun `вес последней записи на количество не умножается`() = runBlocking {
        last = 180
        suspend fun typed(text: String) = resolver(null).suggest(text, limit = 1).single().grams

        assertEquals(200, typed("asia mix 2 порции"))
        assertEquals(200, typed("asia mix 2 пачки"))
        assertEquals(50, typed("немного asia mix"))
        assertEquals(180, typed("asia mix 3"), "число непонятное — как будто не названо")
    }

    /** Просить дописать вес — пока человек его не назвал и справочник не знает. */
    @Test
    fun `на скане угаданы сотня и вес прошлой записи`() = runBlocking {
        assertTrue(resolver(null).resolve(mix, EntrySource.BARCODE).gramsGuessed)
        assertTrue(resolver(0).resolve(mix.copy(servingG = 0), EntrySource.BARCODE).gramsGuessed)
        assertFalse(resolver(30).resolve(mix.copy(servingG = 30), EntrySource.BARCODE).gramsGuessed)
        last = 180
        assertTrue(resolver(null).resolve(mix, EntrySource.BARCODE).gramsGuessed)
        personal = mapOf(Units.PORTION to 200)
        assertFalse(resolver(null).resolve(mix, EntrySource.BARCODE).gramsGuessed)
    }

    /** Вес порции подставили мы: запомнив его, память порций выучила бы собственную догадку. */
    @Test
    fun `подставленный вес единицей не сопровождается`() = runBlocking {
        assertNull(resolver(null).resolve(mix, EntrySource.BARCODE).portionUnit)
        assertNull(resolver(null).suggest("asia mix", limit = 1).single().portionUnit)
        assertNull(resolver(null).suggest("порция asia mix", limit = 1).single().portionUnit)
        assertEquals(Units.PORTION, resolver(null).suggest("asia mix 200", limit = 1).single().portionUnit)
    }
}

private class OneFood(private val food: UserFoodEntity) : UserFoodDao {
    override suspend fun insert(food: UserFoodEntity): Long = error("не пишем")
    override suspend fun update(food: UserFoodEntity) = error("не пишем")
    override suspend fun findByBarcode(barcode: String): UserFoodEntity? = null
    override suspend fun findById(id: Long): UserFoodEntity? = food.takeIf { it.id == id }
    override suspend fun all(): List<UserFoodEntity> = listOf(food)
}

private object NoCache : CachedProductDao {
    override suspend fun insert(product: CachedProductEntity) = Unit
    override suspend fun findByGtin(gtin: String): CachedProductEntity? = null
}

private object NoQueue : ContributionDao {
    override suspend fun insert(contribution: ContributionEntity): Long = 0
    override suspend fun dropPending(gtin: String) = Unit
    override suspend fun pending(limit: Int): List<ContributionEntity> = emptyList()
    override suspend fun pendingCount(): Int = 0
    override suspend fun markSent(ids: List<Long>, sentAt: Long) = Unit
}
