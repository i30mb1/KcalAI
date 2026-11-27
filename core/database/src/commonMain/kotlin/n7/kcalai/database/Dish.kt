package n7.kcalai.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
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

    /** Какие свои продукты — блюда: их плашки в ленте под плёнкой. */
    @Query("SELECT DISTINCT dishId FROM dish_part")
    fun observeIds(): Flow<List<Long>>
}
