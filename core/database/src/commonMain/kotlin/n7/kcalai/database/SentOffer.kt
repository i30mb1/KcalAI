package n7.kcalai.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Еда, которую человек отправил другому, — в его же переписке.
 *
 * В базе, а не в сессии экрана: ответ приходит, когда получатель решит, и карточка обязана его дождаться,
 * даже если приложение закрывали.
 *
 * @param replyKey номер отправки: уезжает с едой и возвращается с ответом
 * @param toName кому; `null` — ссылкой, и кто по ней запишет, не узнать
 * @param parts состав своего блюда — JSON-массивом, как в пакете; `null` — не блюдо
 * @param delivered телефон получателя принял еду
 * @param choice что он ответил; `null` — ещё не ответил
 */
@Entity(tableName = "sent_offer", indices = [Index("dateEpochDay"), Index("replyKey", unique = true)])
data class SentOfferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val replyKey: String,
    val toName: String?,
    val displayName: String,
    val grams: Int,
    val kcal100: Int,
    val prot100: Int,
    val fat100: Int,
    val carb100: Int,
    /** `null` — клетчатка неизвестна, а не ноль. */
    val fiber100: Int? = null,
    val parts: String? = null,
    val dateEpochDay: Long,
    val createdAt: Long,
    val delivered: Boolean = false,
    val choice: Choice? = null,
    /** Когда карточку убрали из переписки корзинкой. */
    val hiddenAt: Long? = null,
)

@Dao
interface SentOfferDao {

    @Insert
    suspend fun insert(offer: SentOfferEntity): Long

    /** Отправленное за день — в его переписку. */
    @Query("SELECT * FROM sent_offer WHERE dateEpochDay = :dateEpochDay ORDER BY createdAt, id")
    fun observeDay(dateEpochDay: Long): Flow<List<SentOfferEntity>>

    @Query("SELECT * FROM sent_offer WHERE id = :id")
    suspend fun findById(id: Long): SentOfferEntity?

    @Query("UPDATE sent_offer SET delivered = 1 WHERE id = :id")
    suspend fun markDelivered(id: Long)

    @Query("SELECT count(*) FROM sent_offer WHERE replyKey = :key")
    suspend fun countKey(key: String): Int

    /** Ответ получателя. Первый и остаётся: пришедший повторно ничего не меняет. */
    @Query("UPDATE sent_offer SET choice = :choice, delivered = 1 WHERE replyKey = :key AND choice IS NULL")
    suspend fun answer(key: String, choice: Choice)

    @Query("UPDATE sent_offer SET hiddenAt = :at WHERE id = :id")
    suspend fun hide(id: Long, at: Long)
}
