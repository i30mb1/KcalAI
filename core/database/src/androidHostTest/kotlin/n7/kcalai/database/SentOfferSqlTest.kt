package n7.kcalai.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Ответ получателя встаёт в свою отправку — и только один раз: ответ может прийти повторно, если «принято»
 * потерялось в дороге. Запросы взяты из `SentOfferDao` и `PeerOfferDao` дословно.
 */
class SentOfferSqlTest {

    private val connection = BundledSQLiteDriver().open(":memory:").apply {
        createSqlOf(26).forEach(::execSQL)
    }

    @AfterTest
    fun close() = connection.close()

    @Test
    fun `ответ находит свою отправку и второй её не меняет`() {
        sent(id = 1, key = "a")
        sent(id = 2, key = "b")

        answer("a", "YES")
        answer("a", "NO")

        assertEquals("YES", text("SELECT choice FROM sent_offer WHERE id = 1"))
        assertEquals(1, count("SELECT delivered FROM sent_offer WHERE id = 1"), "ответили — значит дошло")
        assertEquals(null, text("SELECT choice FROM sent_offer WHERE id = 2"))
    }

    /** Отвечать надо на то, на что человек уже ответил, а отправитель об этом ещё не знает. */
    @Test
    fun `кому ещё не ответили`() {
        received(1, key = "'a'", choice = "'YES'", repliedAt = "NULL")
        received(2, key = "'b'", choice = "NULL", repliedAt = "NULL")
        received(3, key = "'c'", choice = "'NO'", repliedAt = "5")
        received(4, key = "NULL", choice = "'YES'", repliedAt = "NULL")
        received(5, key = "'e'", choice = "'NO'", repliedAt = "NULL", createdAt = 10)

        val ids = text(
            "SELECT group_concat(id) FROM (SELECT id FROM peer_offer WHERE choice IS NOT NULL AND replyKey IS NOT NULL " +
                "AND repliedAt IS NULL AND createdAt >= 100 ORDER BY createdAt, id)"
        )

        assertEquals("1", ids)
    }

    private fun sent(id: Long, key: String) = connection.execSQL(
        "INSERT INTO sent_offer (id, replyKey, toName, displayName, grams, kcal100, prot100, fat100, carb100, dateEpochDay, createdAt, delivered) " +
            "VALUES ($id, '$key', 'Аня', 'Гречка', 200, 110, 420, 110, 2130, 20000, 1000, 0)"
    )

    private fun received(id: Long, key: String, choice: String, repliedAt: String, createdAt: Long = 1000) = connection.execSQL(
        "INSERT INTO peer_offer (id, fromName, displayName, grams, kcal100, prot100, fat100, carb100, dateEpochDay, createdAt, choice, replyKey, repliedAt) " +
            "VALUES ($id, 'Аня', 'Гречка', 200, 110, 420, 110, 2130, 20000, $createdAt, $choice, $key, $repliedAt)"
    )

    private fun answer(key: String, choice: String) =
        connection.execSQL("UPDATE sent_offer SET choice = '$choice', delivered = 1 WHERE replyKey = '$key' AND choice IS NULL")

    private fun text(sql: String): String? = connection.prepare(sql).use { statement ->
        check(statement.step())
        if (statement.isNull(0)) null else statement.getText(0)
    }

    private fun count(sql: String): Int = connection.prepare(sql).use { statement ->
        check(statement.step())
        statement.getInt(0)
    }

    private fun createSqlOf(version: Int): List<String> =
        CREATE_TABLE.findAll(File("schemas/n7.kcalai.database.KcalDatabase/$version.json").readText())
            .map { match -> match.groupValues[2].replace("\${TABLE_NAME}", match.groupValues[1]) }
            .toList()

    private companion object {
        val CREATE_TABLE = Regex(""""tableName": "(\w+)",\s+"createSql": "([^"]*)"""")
    }
}
