package n7.kcalai.repositories

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import n7.kcalai.database.CachedProductDao
import n7.kcalai.database.CachedProductEntity
import n7.kcalai.database.ContributionDao
import n7.kcalai.database.ContributionEntity
import n7.kcalai.model.Nutriments
import kotlin.test.Test
import kotlin.test.assertEquals

/** Продукт, заведённый руками после промаха скана: что осело у человека и что ушло остальным. */
class FoodRepositoryTest {

    private val userFoods = FakeUserFoods()
    private val contributions = QueuedContributions()

    private val food = FoodRepository(
        foodDb = { error("справочник для своего продукта не нужен") },
        userFoodDao = userFoods,
        cachedProductDao = NoCache,
        contributionDao = contributions,
        remote = { null },
        dispatcher = Dispatchers.Unconfined,
    )

    /** Клетчатка с пачки — часть карточки: она и в своём продукте, и во вкладе. */
    @Test
    fun `клетчатка своего продукта остаётся в нём и уходит вкладом`() = runBlocking {
        val psyllium = Nutriments(kcal100 = 200, prot100 = 200, fat100 = 50, carb100 = 8500, fiber100 = 7000)

        val saved = food.saveOwnProduct("4607001234567", "Псиллиум", psyllium, now = 1)

        assertEquals(7000, saved.nutriments.fiber100)
        assertEquals(7000, userFoods.findByBarcode("4607001234567")!!.fiber100)
        assertEquals(7000, contributions.queued.single().fiber100)
    }

    /** Пересохранили ту же пачку, вписав клетчатку, пока прежнее не ушло: уйдёт только поправленное. */
    @Test
    fun `клетчатка вписанная при пересохранении уходит вкладом`() = runBlocking {
        val without = Nutriments(kcal100 = 200, prot100 = 200, fat100 = 50, carb100 = 8500)
        food.saveOwnProduct("4607001234567", "Псиллиум", without, now = 1)

        food.saveOwnProduct("4607001234567", "Псиллиум", without.copy(fiber100 = 7000), now = 2)

        assertEquals(listOf(7000), contributions.queued.map { it.fiber100 })
        assertEquals(7000, userFoods.findByBarcode("4607001234567")!!.fiber100)
    }

    /** Короткое имя, данное при заведении, — у продукта и у кандидата, и уходит вкладом вместе с названием. */
    @Test
    fun `короткое имя своего продукта остаётся в нём и уходит вкладом`() = runBlocking {
        val milk = Nutriments(kcal100 = 59, prot100 = 290, fat100 = 320, carb100 = 470)

        val saved = food.saveOwnProduct("4600699500001", "Молоко Простоквашино ультрапастеризованное 3,2%", milk, now = 1, shortName = " Молоко Простоквашино ")

        assertEquals("Молоко Простоквашино", saved.shortName)
        assertEquals("Молоко Простоквашино", userFoods.findByBarcode("4600699500001")!!.shortName)
        assertEquals("Молоко Простоквашино", contributions.queued.single().shortName)
    }
}

private object NoCache : CachedProductDao {
    override suspend fun insert(product: CachedProductEntity) = Unit
    override suspend fun findByGtin(gtin: String): CachedProductEntity? = null
}

private class QueuedContributions : ContributionDao {
    val queued = mutableListOf<ContributionEntity>()

    override suspend fun insert(contribution: ContributionEntity): Long {
        queued += contribution
        return queued.size.toLong()
    }

    override suspend fun dropPending(gtin: String) {
        queued.removeAll { it.gtin == gtin && it.sentAt == null }
    }

    override suspend fun pending(limit: Int): List<ContributionEntity> = queued.take(limit)
    override suspend fun pendingCount(): Int = queued.size
    override suspend fun markSent(ids: List<Long>, sentAt: Long) = Unit
}
