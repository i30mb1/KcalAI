package n7.kcalai.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Обновление с версии 9 добавляет клетчатку вкладам — и не трогает очередь:
 * неотправленный продукт остаётся неотправленным, отправленный — отправленным.
 *
 * Клетчатка у старых вкладов пустая, а не ноль: человек её не указывал.
 * База собирается настоящим SQLite по выгруженной схеме прошлой версии,
 * и по ней проходит сгенерированная миграция.
 */
class Migration9To10Test {

    private val connection = BundledSQLiteDriver().open(":memory:")

    @AfterTest
    fun close() = connection.close()

    @Test
    fun `очередь вкладов на месте, клетчатка у неё неизвестна, таблица совпадает со схемой версии 10`() {
        createSqlOf(9).forEach(connection::execSQL)
        connection.execSQL(
            "INSERT INTO contribution (gtin, name, kcal100, prot100, fat100, carb100, servingG, createdAt, sentAt) " +
                "VALUES ('4600000000017', 'Хлебцы ржаные', 310, 1100, 200, 5700, 30, 1000, NULL)"
        )
        connection.execSQL(
            "INSERT INTO diary_entry (dateEpochDay, meal, displayName, grams, kcal100, prot100, fat100, " +
                "carb100, source, foodRef, createdAt, fiber100) " +
                "VALUES (20000, 'LUNCH', 'Гречка отварная', 200, 110, 420, 110, 2130, 'TEXT', 'generic:1', 1000, 270)"
        )

        KcalDatabase_AutoMigration_9_10_Impl().migrate(connection)

        assertEquals("Хлебцы ржаные", connection.text("SELECT name FROM contribution"))
        assertTrue(connection.isNull("SELECT sentAt FROM contribution"), "неотправленный вклад так и ждёт отправки")
        assertTrue(connection.isNull("SELECT fiber100 FROM contribution"), "у старого вклада клетчатка неизвестна")
        assertEquals("270", connection.text("SELECT fiber100 FROM diary_entry"))

        // Столбцы, а не текст CREATE: ALTER TABLE дописывает столбец своими словами.
        assertEquals(
            COLUMN.findAll(createSqlOf(10).single { "`contribution`" in it }).map { it.groupValues[1] to it.groupValues[2] }.toList(),
            connection.columns("contribution"),
        )
    }

    /** Имя и тип каждого столбца — по порядку, как их видит SQLite. */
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

    private fun SQLiteConnection.isNull(sql: String): Boolean =
        prepare(sql).use { statement ->
            check(statement.step()) { "пусто: $sql" }
            statement.isNull(0)
        }

    /** Таблицы версии [version] из `schemas/`: без индексов и служебной таблицы Room — здесь они не нужны. */
    private fun createSqlOf(version: Int): List<String> =
        CREATE_TABLE.findAll(File("schemas/n7.kcalai.database.KcalDatabase/$version.json").readText())
            .map { match ->
                match.groupValues[2].replace("\${TABLE_NAME}", match.groupValues[1])
            }
            .toList()

    private companion object {
        val CREATE_TABLE = Regex(""""tableName": "(\w+)",\s+"createSql": "([^"]*)"""")

        /** Столбец в CREATE TABLE: `имя` ТИП. */
        val COLUMN = Regex("""`(\w+)` (INTEGER|TEXT|REAL|BLOB)""")
    }
}
