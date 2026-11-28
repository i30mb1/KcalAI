package n7.kcalai.server

import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class ContributionRoutesTest {

    private val db = Db.inMemory()
    private val dataDir = File(System.getProperty("java.io.tmpdir"), "kcal-test-${System.nanoTime()}")

    private fun app(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { kcalServer(db, dataDir) }
        block()
    }

    private val milk =
        """{"gtin":"4600699500001","name":"Молоко 3,2%","kcal100":59,"prot100":290,"fat100":320,"carb100":470,"servingG":250,"createdAt":1757721600000}"""
    private val broken =
        """{"gtin":"4600699500002","name":"Опечатка","kcal100":59,"prot100":290,"fat100":320,"carb100":470,"createdAt":1}"""
    private val absurd =
        """{"gtin":"96385074","name":"Жир","kcal100":950,"prot100":0,"fat100":10000,"carb100":0,"createdAt":1}"""

    private suspend fun ApplicationTestBuilder.send(body: String) =
        client.post("/v1/contributions") {
            header(HttpHeaders.ContentType, "application/json")
            setBody(body)
        }

    @Test
    fun `принятые попадают в ответ и в базу`() = app {
        val response = send("[$milk]")

        assertEquals(HttpStatusCode.Accepted, response.status)
        assertEquals("""{"accepted":["4600699500001"]}""", response.bodyAsText())
        assertEquals(1, db.contributionsFor("4600699500001").size)
    }

    @Test
    fun `битый GTIN и абсурдный КБЖУ не принимаются, остальное — принимается`() = app {
        val response = send("[$milk,$broken,$absurd]")

        assertEquals("""{"accepted":["4600699500001"]}""", response.bodyAsText())
        assertEquals(0, db.contributionsFor("4600699500002").size)
    }

    /** Клетчатка приходит с правкой и хранится рядом с КБЖУ; без неё поле пустое, а не ноль. */
    @Test
    fun `клетчатка принимается и хранится, а без неё — пусто`() = app {
        val withFiber = """{"gtin":"4600699500001","name":"Отруби","kcal100":200,"prot100":1000,"fat100":500,"carb100":3000,"fiber100":4000,"createdAt":1757721600000}"""
        send("[$withFiber]")
        send("[$milk]")

        val stored = db.contributionsFor("4600699500001")
        assertEquals(listOf(4000, null), stored.map { it.fiber100 })
    }

    /** Короткое имя для ленты приходит рядом с названием; без него — пусто, название не трогается. */
    @Test
    fun `короткое имя принимается и хранится, а без него — пусто`() = app {
        val withShort = """{"gtin":"4600699500001","name":"Молоко Простоквашино ультрапастеризованное 3,2% 0,95 л","shortName":" Молоко Простоквашино 3,2% ","kcal100":59,"prot100":290,"fat100":320,"carb100":470,"createdAt":1757721600000}"""
        send("[$withShort]")
        send("[$milk]")

        assertEquals(listOf("Молоко Простоквашино 3,2%", null), db.contributionsFor("4600699500001").map { it.shortName })
    }

    @Test
    fun `повтор того же GTIN — ещё один голос`() = app {
        send("[$milk]")
        send("[$milk]")

        assertEquals(2, db.contributionsFor("4600699500001").size)
    }

    @Test
    fun `не JSON — 400`() = app {
        assertEquals(HttpStatusCode.BadRequest, send("это не json").status)
        assertEquals(HttpStatusCode.BadRequest, send("""{"gtin":"1"}""").status)
    }

    /**
     * Вклад доезжает целиком, а не одним GTIN.
     *
     * В ответе стоит только код, и пока в базу не смотрели, половина полей могла
     * теряться молча: имя и дата нужны для ручной публикации в `product`,
     * и без них голос бесполезен.
     */
    @Test
    fun `имя и дата доезжают до базы`() = app {
        send("[$milk]")

        val stored = db.contributionsFor("4600699500001").single()
        assertEquals("Молоко 3,2%", stored.name)
        assertEquals(1757721600000L, stored.createdAt)
        assertEquals(250, stored.servingG)
        assertEquals(Nutriments(59, 290, 320, 470), stored.nutriments)
    }

    /** Вклад без обязательного поля не принимается: пустое имя публиковать нечем. */
    @Test
    fun `вклад без имени и без даты не принимается`() = app {
        val noName =
            """{"gtin":"4600699500001","kcal100":59,"prot100":290,"fat100":320,"carb100":470,"createdAt":1}"""
        val blankName =
            """{"gtin":"4600699500001","name":"  ","kcal100":59,"prot100":290,"fat100":320,"carb100":470,"createdAt":1}"""
        val noDate =
            """{"gtin":"4600699500001","name":"Молоко","kcal100":59,"prot100":290,"fat100":320,"carb100":470}"""

        assertEquals("""{"accepted":[]}""", send("[$noName,$blankName,$noDate]").bodyAsText())
        assertEquals(0, db.contributionsFor("4600699500001").size)
    }

    /** Сервер открыт в интернет: пачка с телефона — десятки вкладов, а не мегабайты. */
    @Test
    fun `слишком большое тело не читается`() = app {
        val huge = "[" + List(5_000) { milk }.joinToString(",") + "]"

        assertEquals(HttpStatusCode.PayloadTooLarge, send(huge).status)
        assertEquals(0, db.contributionsFor("4600699500001").size)
    }

    @Test
    fun `больше сотни вкладов за раз не принимается`() = app {
        assertEquals(HttpStatusCode.PayloadTooLarge, send("[" + List(101) { milk }.joinToString(",") + "]").status)
    }
}
