package n7.kcalai.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Обновление с версии 16 заводит пустую таблицу состава своих блюд и не трогает дневник и свои продукты. */
class Migration16To17Test {

    private val connection = BundledSQLiteDriver().open(":memory:")

    @AfterTest
    fun close() = connection.close()

    @Test
    fun `дневник и свои продукты на месте — блюд пока нет`() {
        createSqlOf(16).forEach(connection::execSQL)
        connection.execSQL(
            "INSERT INTO diary_entry (dateEpochDay, meal, displayName, grams, kcal100, prot100, fat100, " +
                "carb100, source, foodRef, createdAt, fiber100) " +
                "VALUES (20000, 'LUNCH', 'Гречка отварная', 200, 110, 420, 110, 2130, 'TEXT', 'generic:1', 1000, 280)"
        )
        connection.execSQL(
            "INSERT INTO user_food (barcode, name, kcal100, prot100, fat100, carb100, servingG, createdAt, fiber100) " +
                "VALUES (NULL, 'Сырник домашний', 220, 1500, 900, 1800, 120, 1000, NULL)"
        )

        KcalDatabase_AutoMigration_16_17_Impl().migrate(connection)

        assertEquals("Гречка отварная", connection.text("SELECT displayName FROM diary_entry"))
        assertEquals("Сырник домашний", connection.text("SELECT name FROM user_food"))
        assertEquals("0", connection.text("SELECT COUNT(*) FROM dish_part"))
        assertEquals(
            COLUMN.findAll(createSqlOf(17).single { "`dish_part`" in it }).map { it.groupValues[1] to it.groupValues[2] }.toList(),
            connection.columns("dish_part"),
        )
    }

    private fun SQLiteConnection.columns(table: String): List<Pair<String, String>> =
        prepare("PRAGMA table_info($table)").use { statement ->
            buildList {
                while (statement.step()) add(statement.getText(1) to statement.getText(2))
            }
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
        val COLUMN = Regex("""`(\w+)` (INTEGER|TEXT|REAL|BLOB)""")
    }
}
