package n7.kcalai.database

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Составляющая своего блюда. Само блюдо — строка `user_food` ([dishId]): для поиска и дневника
 * оно обычный свой продукт, а состав лежит здесь, чтобы его было видно и можно было поправить.
 *
 * КБЖУ — снимком, как продукт был записан: правка справочника состав не переписывает.
 *
 * @param position порядок в блюде — как продукты стояли в пузырьке
 */
@Entity(tableName = "dish_part", indices = [Index("dishId")])
data class DishPartEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dishId: Long,
    val position: Int,
    val name: String,
    val grams: Int,
    val kcal100: Int,
    val prot100: Int,
    val fat100: Int,
    val carb100: Int,
    val fiber100: Int? = null,
)

/**
 * Состав одной записи блюда — снимком, если его поправили для этой записи («сегодня без огурца»).
 * Нет строк — запись берёт состав самого блюда. Рецепт блюда эти строки не меняют.
 *
 * @param entryCreatedAt время записи: id записи после удаления может достаться новой, и чужой состав
 * к ней не пристанет
 * @param removed продукт убран из этой записи: в итог не идёт, но виден зачёркнутым и возвращается тапом —
 * с прежним весом [grams]
 */
@Entity(tableName = "entry_part", indices = [Index("entryId")])
data class EntryPartEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val entryId: Long,
    val entryCreatedAt: Long,
    val position: Int,
    val name: String,
    val grams: Int,
    val kcal100: Int,
    val prot100: Int,
    val fat100: Int,
    val carb100: Int,
    val fiber100: Int? = null,
    @ColumnInfo(defaultValue = "0") val removed: Boolean = false,
)

/** Как выглядит своё блюдо в ленте. Строки нет — как у нового: полосой. */
@Entity(tableName = "dish_look")
data class DishLookEntity(
    @PrimaryKey val dishId: Long,
    /** Имя фольги — [n7.kcalai.model.Foil]. */
    val foil: String,
)

/** Блюдо и его фольга; `null` — не выбирали. */
data class DishLook(val dishId: Long, val foil: String?)

@Dao
interface DishDao {

    @Insert
    suspend fun insert(parts: List<DishPartEntity>)

    @Query("SELECT * FROM dish_part WHERE dishId = :dishId ORDER BY position")
    suspend fun parts(dishId: Long): List<DishPartEntity>

    @Query("DELETE FROM dish_part WHERE dishId = :dishId")
    suspend fun deleteParts(dishId: Long)

    /** Есть ли хоть одно своё блюдо — тогда о них уже не рассказывают. */
    @Query("SELECT EXISTS(SELECT 1 FROM dish_part)")
    suspend fun any(): Boolean

    /** Какие свои продукты — блюда, и какой фольгой блестят их плашки в ленте. */
    @Query("SELECT DISTINCT p.dishId AS dishId, l.foil AS foil FROM dish_part p LEFT JOIN dish_look l ON l.dishId = p.dishId")
    fun observeLooks(): Flow<List<DishLook>>

    @Upsert
    suspend fun setLook(look: DishLookEntity)

    @Query("SELECT foil FROM dish_look WHERE dishId = :dishId")
    suspend fun foil(dishId: Long): String?

    @Insert
    suspend fun insertEntryParts(parts: List<EntryPartEntity>)

    @Query("SELECT * FROM entry_part WHERE entryId = :entryId AND entryCreatedAt = :createdAt ORDER BY position")
    suspend fun entryParts(entryId: Long, createdAt: Long): List<EntryPartEntity>

    @Query("DELETE FROM entry_part WHERE entryId = :entryId")
    suspend fun deleteEntryParts(entryId: Long)
}
