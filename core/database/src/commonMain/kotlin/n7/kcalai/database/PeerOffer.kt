package n7.kcalai.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Что сосед предложил записать.
 *
 * До подтверждения в дневник не попадает ничего: предложение живёт здесь и стоит
 * сообщением в ленте. Иначе каждому, кто читает `diary_entry` — шести моделям
 * персонализации, графику недели, фактам персонажей, — пришлось бы объяснять,
 * что часть записей ненастоящая.
 *
 * Снимок, а не ссылка: числа приехали с чужого телефона, и там они уже были
 * снимком — ссылка на строку чужой базы ничего не значит. Из ссылок переносим
 * только [gtin]: код товара глобален.
 *
 * Журнал, а не проекция — как очередь вкладов: отвеченное не удаляется, лента
 * переписка, и из неё ничего не пропадает.
 *
 * @param fromName как назвался отправитель. Подпись, а не удостоверение.
 * @param choice `null` — ждёт ответа, и кнопки живые
 */
@Entity(tableName = "peer_offer", indices = [Index("dateEpochDay"), Index("createdAt")])
data class PeerOfferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fromName: String,
    val displayName: String,
    val grams: Int,
    val kcal100: Int,
    val prot100: Int,
    val fat100: Int,
    val carb100: Int,
    /** `null` — на пачке клетчатки не было. Это не ноль: ноль занизил бы недобор. */
    val fiber100: Int? = null,
    val gtin: String? = null,
    /** Состав своего блюда отправителя — JSON-массивом, как пришёл в пакете; `null` — не блюдо. */
    val parts: String? = null,
    val dateEpochDay: Long,
    val createdAt: Long,
    val choice: Choice? = null,
    /** Когда отвеченное предложение убрали из переписки корзинкой. */
    val hiddenAt: Long? = null,
)

@Dao
interface PeerOfferDao {

    @Insert
    suspend fun insert(offer: PeerOfferEntity): Long

    /** Предложения одного дня — в его переписку. */
    @Query("SELECT * FROM peer_offer WHERE dateEpochDay = :dateEpochDay ORDER BY createdAt, id")
    fun observeDay(dateEpochDay: Long): Flow<List<PeerOfferEntity>>

    @Query("SELECT * FROM peer_offer WHERE id = :id")
    suspend fun findById(id: Long): PeerOfferEntity?

    /** Сколько за день пришло такой же еды от того же человека — ссылку в чате открывают и повторно. */
    @Query("SELECT count(*) FROM peer_offer WHERE dateEpochDay = :day AND fromName = :from AND displayName = :food AND grams = :grams")
    suspend fun countSame(day: Long, from: String, food: String, grams: Int): Int

    /**
     * Ответ — по id, а не по теме: предложений бывает несколько разных сразу,
     * и ответ на гречку не должен накрывать творог.
     *
     * @return сколько строк получили ответ; ноль — ответ уже дан, второй не принимается
     */
    @Query("UPDATE peer_offer SET choice = :choice WHERE id = :id AND choice IS NULL")
    suspend fun answer(id: Long, choice: Choice): Int

    /** Убрать отвеченное предложение из переписки корзинкой. */
    @Query("UPDATE peer_offer SET hiddenAt = :at WHERE id = :id AND choice IS NOT NULL")
    suspend fun hide(id: Long, at: Long)

    /** Сколько предложений за день ждёт ответа — по ним считается предел: вчерашние человек в ленте уже не видит. */
    @Query("SELECT count(*) FROM peer_offer WHERE dateEpochDay = :day AND choice IS NULL")
    suspend fun waitingCount(day: Long): Int

    /** Сколько за день ждёт ответа такой же еды от того же человека: повтор до ответа — та же тарелка. */
    @Query(
        "SELECT count(*) FROM peer_offer WHERE dateEpochDay = :day AND fromName = :from AND displayName = :food " +
            "AND grams = :grams AND choice IS NULL",
    )
    suspend fun countWaiting(day: Long, from: String, food: String, grams: Int): Int
}
