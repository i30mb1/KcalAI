package n7.kcalai.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Обновление с версии 20: у своих продуктов, кэша сети и вкладов появляется короткое имя для ленты, у прежних его нет. */
class Migration20To21Test {

    private val connection = BundledSQLiteDriver().open(":memory:")

    @AfterTest
    fun close() = connection.close()

    @Test
    fun `продукты и вклады на месте — короткого имени ни у кого нет`() {
        createSqlOf(20).forEach(connection::execSQL)
        connection.execSQL(
            "INSERT INTO user_food (barcode, name, kcal100, prot100, fat100, carb100, servingG, createdAt, fiber100) " +
                "VALUES ('4600000000000', 'Кешью жареный', 600, 1800, 4800, 2600, 30, 1, 300)"
        )
        connection.execSQL(
            "INSERT INTO cached_product (gtin, name, brand, kcal100, prot100, fat100, carb100, servingG, origin, fetchedAt, fiber100) " +
                "VALUES ('4600699500001', 'Молоко 3,2%', 'Простоквашино', 59, 290, 320, 470, NULL, 'SERVER', 1, NULL)"
        )
        connection.execSQL(
            "INSERT INTO contribution (gtin, name, kcal100, prot100, fat100, carb100, servingG, createdAt, sentAt, fiber100) " +
                "VALUES ('4600000000000', 'Кешью жареный', 600, 1800, 4800, 2600, NULL, 1, NULL, 300)"
        )

        KcalDatabase_AutoMigration_20_21_Impl().migrate(connection)

        assertEquals("Кешью жареный|-", connection.text("SELECT name || '|' || IFNULL(shortName, '-') FROM user_food"))
        assertEquals("Молоко 3,2%|-", connection.text("SELECT name || '|' || IFNULL(shortName, '-') FROM cached_product"))
        assertEquals("Кешью жареный|-", connection.text("SELECT name || '|' || IFNULL(shortName, '-') FROM contribution"))
        for (table in listOf("user_food", "cached_product", "contribution")) {
            assertEquals(
                COLUMN.findAll(createSqlOf(21).single { "`$table`" in it }).map { it.groupValues[1] to it.groupValues[2] }.toList(),
                connection.columns(table),
            )
        }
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
