package n7.kcalai.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Обновление с версии 19: у записи появляется своё короткое имя продукта, у прежних его нет. */
class Migration19To20Test {

    private val connection = BundledSQLiteDriver().open(":memory:")

    @AfterTest
    fun close() = connection.close()

    @Test
    fun `записи на месте — своего короткого имени ни у кого нет`() {
        createSqlOf(19).forEach(connection::execSQL)
        connection.execSQL(
            "INSERT INTO diary_entry (dateEpochDay, meal, displayName, grams, kcal100, prot100, fat100, " +
                "carb100, source, foodRef, createdAt, fiber100) " +
                "VALUES (20000, 'SNACK', 'Кешью жареный солёный Global Village 150 г', 30, 600, 1800, 4800, 2600, 'TEXT', " +
                "'barcode:4600000000000', 1000, 300)"
        )

        KcalDatabase_AutoMigration_19_20_Impl().migrate(connection)

        assertEquals(
            "Кешью жареный солёный Global Village 150 г|-",
            connection.text("SELECT displayName || '|' || IFNULL(shortName, '-') FROM diary_entry"),
        )
        assertEquals(
            COLUMN.findAll(createSqlOf(20).single { "`diary_entry`" in it }).map { it.groupValues[1] to it.groupValues[2] }.toList(),
            connection.columns("diary_entry"),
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
