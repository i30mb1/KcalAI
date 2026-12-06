package n7.kcalai.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Обновление с версии 22: фольгу блюд откатили — её таблица уходит, состав блюд остаётся. */
class Migration22To23Test {

    private val connection = BundledSQLiteDriver().open(":memory:")

    @AfterTest
    fun close() = connection.close()

    @Test
    fun `таблицы фольги нет — состав блюда на месте`() {
        createSqlOf(22).forEach(connection::execSQL)
        connection.execSQL(
            "INSERT INTO dish_part (dishId, position, name, grams, kcal100, prot100, fat100, carb100, fiber100) " +
                "VALUES (3, 0, 'Пюре картофельное', 200, 90, 200, 330, 1400, NULL)"
        )
        connection.execSQL("INSERT INTO dish_look (dishId, foil) VALUES (3, 'PEARL')")

        KcalDatabase_AutoMigration_22_23_Impl().migrate(connection)

        assertEquals("Пюре картофельное", connection.text("SELECT name FROM dish_part"))
        assertEquals("0", connection.text("SELECT COUNT(*) FROM sqlite_master WHERE name = 'dish_look'"))
    }

    private fun SQLiteConnection.text(sql: String): String =
        prepare(sql).use { statement ->
            check(statement.step()) { "пусто: $sql" }
            statement.getText(0)
        }

    private fun createSqlOf(version: Int): List<String> =
        CREATE_TABLE.findAll(File("schemas/n7.kcalai.database.KcalDatabase/$version.json").readText())
            .map { match -> match.groupValues[2].replace("\${TABLE_NAME}", match.groupValues[1]) }
            .toList()

    private companion object {
        val CREATE_TABLE = Regex(""""tableName": "(\w+)",\s+"createSql": "([^"]*)"""")
    }
}
