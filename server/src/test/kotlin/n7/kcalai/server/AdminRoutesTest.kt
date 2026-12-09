package n7.kcalai.server

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.io.File
import java.sql.DriverManager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Панель разработчика: очередь вкладов, публикация в `product`, сессии съёмки.
 * Открыта только с этого компьютера — сервер смотрит в интернет.
 */
class AdminRoutesTest {

    private val db = Db.inMemory()
    private val dataDir = File(System.getProperty("java.io.tmpdir"), "kcal-test-${System.nanoTime()}").apply { mkdirs() }

    private fun app(local: Boolean = true, seedBuild: SeedBuildJob? = null, block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application { kcalServer(db, dataDir, isLocal = { local }, seedBuild = seedBuild) }
        block()
    }

    /** Сборка справочника, которая идёт сразу, в том же потоке. */
    private fun seedBuild(result: () -> String) = SeedBuildJob(SeedBuilder(result), launch = { it() })

    private fun contribute(name: String, kcal: Int, prot: Int = 290, fat: Int = 320, carb: Int = 470, gtin: String = MILK, at: Long = 1) =
        db.insertContribution(Contribution(gtin, name, Nutriments(kcal, prot, fat, carb), servingG = 250, createdAt = at), receivedAt = at)

    private suspend fun ApplicationTestBuilder.json(path: String) = Json.parseToJsonElement(client.get(path).bodyAsText())

    private suspend fun ApplicationTestBuilder.postJson(path: String, body: String = "{}") =
        client.post(path) {
            header(HttpHeaders.ContentType, "application/json")
            setBody(body)
        }

    @Test
    fun `из интернета панель не открывается`() = app(local = false) {
        assertEquals(HttpStatusCode.Forbidden, client.get("/admin").status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/admin/api/queue").status)
        assertEquals(HttpStatusCode.Forbidden, postJson("/admin/api/gtin/$MILK/reject").status)
    }

    @Test
    fun `страница панели отдаётся`() = app {
        val page = client.get("/admin")

        assertEquals(HttpStatusCode.OK, page.status)
        assertTrue(page.bodyAsText().contains("<html"))
    }

    @Test
    fun `в очереди — код число голосов и последнее название`() = app {
        contribute("Молоко", kcal = 59, at = 1)
        contribute("Молоко 3,2%", kcal = 60, at = 2)

        val queue = json("/admin/api/queue").jsonArray

        assertEquals(1, queue.size)
        val item = queue[0].jsonObject
        assertEquals(MILK, item.str("gtin"))
        assertEquals(2, item["count"]!!.jsonPrimitive.int)
        assertEquals("Молоко 3,2%", item.str("name"))
    }

    @Test
    fun `карточка кода предлагает медиану голосов`() = app {
        contribute("Молоко", kcal = 58)
        contribute("Молоко", kcal = 60)
        contribute("Молоко 3,2%", kcal = 600, at = 3)

        val card = json("/admin/api/gtin/$MILK").jsonObject

        assertEquals(3, card["contributions"]!!.jsonArray.size)
        val suggestion = card["suggestion"]!!.jsonObject
        assertEquals(60, suggestion["kcal100"]!!.jsonPrimitive.int)
        assertEquals("Молоко 3,2%", suggestion.str("name"))
        assertEquals(250, suggestion["servingG"]!!.jsonPrimitive.int)
    }

    @Test
    fun `карточка показывает товар из справочника для сверки`() = app {
        seed(MILK, "Молоко Простоквашино 3,2%", kcal = 59)
        contribute("Молоко", kcal = 59)

        val seed = json("/admin/api/gtin/$MILK").jsonObject["seed"]!!.jsonObject

        assertEquals("Молоко Простоквашино 3,2%", seed.str("name"))
        assertEquals(59, seed["kcal100"]!!.jsonPrimitive.int)
    }

    @Test
    fun `опубликованный товар отдаётся телефону и уходит из очереди`() = app {
        contribute("Молоко", kcal = 59)

        val published = postJson(
            "/admin/api/gtin/$MILK/publish",
            """{"name":"Молоко 3,2%","brand":"Простоквашино","kcal100":59,"prot100":290,"fat100":320,"carb100":470,"servingG":250}""",
        )

        assertEquals(HttpStatusCode.OK, published.status)
        assertEquals(
            """{"gtin":"$MILK","name":"Молоко 3,2%","brand":"Простоквашино","kcal100":59,"prot100":290,"fat100":320,"carb100":470,"servingG":250}""",
            client.get("/v1/products/$MILK").bodyAsText(),
        )
        assertEquals(JsonArray(emptyList()), json("/admin/api/queue"))
        assertEquals(MILK, json("/admin/api/products").jsonArray.single().jsonObject.str("gtin"))
    }

    /**
     * Телефон прочёл код неверно — в карточке он поправлен: товар публикуется под верным кодом,
     * а присланный неверный уходит из очереди отклонённым, голоса за ним остаются в истории.
     */
    @Test
    fun `поправленный в карточке код публикует товар под ним`() = app {
        contribute("Молоко", kcal = 59, gtin = MISREAD)

        val published = postJson(
            "/admin/api/gtin/$MISREAD/publish",
            """{"gtin":"$MILK","name":"Молоко","kcal100":59,"prot100":290,"fat100":320,"carb100":470}""",
        )

        assertEquals(HttpStatusCode.OK, published.status)
        assertEquals(HttpStatusCode.OK, client.get("/v1/products/$MILK").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/v1/products/$MISREAD").status)
        assertEquals(JsonArray(emptyList()), json("/admin/api/queue"))
        assertEquals("rejected", json("/admin/api/gtin/$MISREAD").jsonObject["decision"]!!.jsonObject.str("verdict"))
    }

    /** Код поправлен у уже опубликованного: под неверным товар телефону больше не отдаётся. */
    @Test
    fun `поправленный код опубликованного товара снимает его с неверного`() = app {
        contribute("Молоко", kcal = 59, gtin = MISREAD)
        val milk = """"name":"Молоко","kcal100":59,"prot100":290,"fat100":320,"carb100":470"""
        postJson("/admin/api/gtin/$MISREAD/publish", "{$milk}")

        postJson("/admin/api/gtin/$MISREAD/publish", """{"gtin":"$MILK",$milk}""")

        assertEquals(HttpStatusCode.NotFound, client.get("/v1/products/$MISREAD").status)
        assertEquals(listOf(MILK), json("/admin/api/products").jsonArray.map { it.jsonObject.str("gtin") })
    }

    /** Неверный поправленный код не публикуется вовсе — ни под ним, ни под присланным. */
    @Test
    fun `поправленный код с неверной контрольной цифрой не публикуется`() = app {
        contribute("Молоко", kcal = 59)

        val published = postJson(
            "/admin/api/gtin/$MILK/publish",
            """{"gtin":"4600699500002","name":"Молоко","kcal100":59,"prot100":290,"fat100":320,"carb100":470}""",
        )

        assertEquals(HttpStatusCode.BadRequest, published.status)
        assertEquals(1, json("/admin/api/queue").jsonArray.size)
    }

    /** Клетчатка видна у каждого голоса, а к публикации предложена медиана тех, кто её прислал. */
    @Test
    fun `клетчатка голосов видна в карточке и в предложении`() = app {
        val psyllium = Nutriments(42, 290, 10, 730)
        db.insertContribution(Contribution(MILK, "Псиллиум", psyllium, null, createdAt = 1, fiber100 = 8000), receivedAt = 1)
        db.insertContribution(Contribution(MILK, "Псиллиум", psyllium, null, createdAt = 2, fiber100 = 8500), receivedAt = 2)
        db.insertContribution(Contribution(MILK, "Псиллиум", psyllium, null, createdAt = 3), receivedAt = 3)

        val card = json("/admin/api/gtin/$MILK").jsonObject

        assertEquals(
            listOf("8000", "8500", "null"),
            card["contributions"]!!.jsonArray.map { it.jsonObject["fiber100"].toString() },
        )
        assertEquals(8000, card["suggestion"]!!.jsonObject["fiber100"]!!.jsonPrimitive.int)
    }

    @Test
    fun `опубликованная клетчатка отдаётся телефону и видна в опубликованном`() = app {
        postJson(
            "/admin/api/gtin/$MILK/publish",
            """{"name":"Псиллиум","kcal100":42,"prot100":290,"fat100":10,"carb100":730,"fiber100":8500}""",
        )

        val forPhone = Json.parseToJsonElement(client.get("/v1/products/$MILK").bodyAsText()).jsonObject
        assertEquals(8500, forPhone["fiber100"]!!.jsonPrimitive.int)
        assertEquals(8500, json("/admin/api/products").jsonArray.single().jsonObject["fiber100"]!!.jsonPrimitive.int)
    }

    /** Короткое имя — как клетчатка: видно в голосах, предлагается последнее присланное, публикуется и уходит телефону. */
    @Test
    fun `короткое имя видно в карточке публикуется и отдаётся телефону`() = app {
        val milk = Nutriments(59, 290, 320, 470)
        db.insertContribution(Contribution(MILK, "Молоко Простоквашино 3,2% 0,95 л", milk, null, createdAt = 1, shortName = "Молоко Простоквашино"), receivedAt = 1)
        db.insertContribution(Contribution(MILK, "Молоко Простоквашино 3,2% 0,95 л", milk, null, createdAt = 2), receivedAt = 2)

        val card = json("/admin/api/gtin/$MILK").jsonObject
        assertEquals(listOf("\"Молоко Простоквашино\"", "null"), card["contributions"]!!.jsonArray.map { it.jsonObject["shortName"].toString() })
        assertEquals("Молоко Простоквашино", card["suggestion"]!!.jsonObject["shortName"]!!.jsonPrimitive.content)

        postJson(
            "/admin/api/gtin/$MILK/publish",
            """{"name":"Молоко Простоквашино 3,2% 0,95 л","shortName":"Молоко 3,2%","kcal100":59,"prot100":290,"fat100":320,"carb100":470}""",
        )

        val forPhone = Json.parseToJsonElement(client.get("/v1/products/$MILK").bodyAsText()).jsonObject
        assertEquals("Молоко 3,2%", forPhone["shortName"]!!.jsonPrimitive.content)
        assertEquals("Молоко 3,2%", json("/admin/api/products").jsonArray.single().jsonObject["shortName"]!!.jsonPrimitive.content)
    }

    /**
     * Голос пришёл без клетчатки и порции, разработчик вписал их и опубликовал. Новых голосов нет —
     * карточка предлагает опубликованное, а не старые голоса: иначе вписанное пропадает из формы,
     * и следующее «Обновить» стирает его.
     */
    @Test
    fun `карточка опубликованного без новых голосов предлагает опубликованное`() = app {
        db.insertContribution(Contribution(MILK, "Протеиновый напиток", Nutriments(60, 1200, 0, 250), null, createdAt = 1), receivedAt = 1)
        postJson(
            "/admin/api/gtin/$MILK/publish",
            """{"name":"Протеиновый напиток","shortName":"Протеин","kcal100":60,"prot100":1200,"fat100":0,"carb100":250,"fiber100":150,"servingG":250}""",
        )

        val suggestion = json("/admin/api/gtin/$MILK").jsonObject["suggestion"]!!.jsonObject

        assertEquals(150, suggestion["fiber100"]!!.jsonPrimitive.int)
        assertEquals(250, suggestion["servingG"]!!.jsonPrimitive.int)
        assertEquals("Протеин", suggestion.str("shortName"))
    }

    /** Новый голос без клетчатки и порции не стирает их: чего голоса не знают, берётся из опубликованного, а нет его — из справочника. */
    @Test
    fun `чего нет в новых голосах — предложено из опубликованного и справочника`() = app {
        seed(MILK, "Псиллиум", kcal = 42, fiber = 1200, serving = 5)
        db.upsertProduct(Product(MILK, "Псиллиум", null, Nutriments(42, 290, 10, 730), servingG = null, fiber100 = 8500), now = 1)
        db.insertContribution(Contribution(MILK, "Псиллиум", Nutriments(42, 290, 10, 730), null, createdAt = 2), receivedAt = 2)

        val suggestion = json("/admin/api/gtin/$MILK").jsonObject["suggestion"]!!.jsonObject

        assertEquals(8500, suggestion["fiber100"]!!.jsonPrimitive.int)
        assertEquals(5, suggestion["servingG"]!!.jsonPrimitive.int)
    }

    /** Клетчатка за пределами не выбрасывается молча — публикация отказывает, как с абсурдным КБЖУ. */
    @Test
    fun `клетчатка больше 100 г не публикуется`() = app {
        val response = postJson(
            "/admin/api/gtin/$MILK/publish",
            """{"name":"Псиллиум","kcal100":42,"prot100":290,"fat100":10,"carb100":730,"fiber100":15000}""",
        )

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/v1/products/$MILK").status)
    }

    @Test
    fun `клетчатка справочника видна в карточке для сверки`() = app {
        seed(MILK, "Псиллиум", kcal = 42, fiber = 1200)

        val seed = json("/admin/api/gtin/$MILK").jsonObject["seed"]!!.jsonObject

        assertEquals(1200, seed["fiber100"]!!.jsonPrimitive.int)
    }

    @Test
    fun `абсурдное КБЖУ не публикуется`() = app {
        val response = postJson(
            "/admin/api/gtin/$MILK/publish",
            """{"name":"Жир","kcal100":950,"prot100":0,"fat100":10000,"carb100":0}""",
        )

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(HttpStatusCode.NotFound, client.get("/v1/products/$MILK").status)
    }

    @Test
    fun `отклонённый код уходит из очереди и не публикуется а голоса остаются в истории`() = app {
        contribute("Мусор", kcal = 1)

        assertEquals(HttpStatusCode.OK, postJson("/admin/api/gtin/$MILK/reject").status)

        assertEquals(JsonArray(emptyList()), json("/admin/api/queue"))
        assertEquals(HttpStatusCode.NotFound, client.get("/v1/products/$MILK").status)
        assertEquals(1, json("/admin/api/gtin/$MILK").jsonObject["contributions"]!!.jsonArray.size)
    }

    @Test
    fun `новый голос после решения возвращает код в очередь`() = app {
        contribute("Мусор", kcal = 1, at = 1)
        postJson("/admin/api/gtin/$MILK/reject")
        contribute("Молоко", kcal = 59, at = 2)

        val queue = json("/admin/api/queue").jsonArray

        assertEquals(1, queue.single().jsonObject["count"]!!.jsonPrimitive.int)
    }

    @Test
    fun `снятый с публикации товар телефону больше не отдаётся`() = app {
        db.upsertProduct(Product(MILK, "Молоко", null, Nutriments(59, 290, 320, 470), null), now = 1)

        assertEquals(HttpStatusCode.OK, postJson("/admin/api/products/$MILK/delete").status)

        assertEquals(HttpStatusCode.NotFound, client.get("/v1/products/$MILK").status)
    }

    @Test
    fun `опубликованное после сборки справочника ждёт кнопки`() = app(seedBuild = seedBuild { "" }) {
        db.upsertProduct(Product(MILK, "Молоко", null, Nutriments(59, 290, 320, 470), null), now = 1)

        val seed = json("/admin/api/seed").jsonObject

        assertEquals("idle", seed.str("phase"))
        assertEquals(1, seed["pending"]!!.jsonPrimitive.int)
    }

    @Test
    fun `кнопка собирает справочник и показывает итог сборки`() = app(seedBuild = seedBuild { "войдёт в релиз" }) {
        db.upsertProduct(Product(MILK, "Молоко", null, Nutriments(59, 290, 320, 470), null), now = 1)

        assertEquals(HttpStatusCode.Accepted, postJson("/admin/api/seed/build").status)

        val seed = json("/admin/api/seed").jsonObject
        assertEquals("done", seed.str("phase"))
        assertEquals("войдёт в релиз", seed.str("message"))
        assertEquals(0, seed["pending"]!!.jsonPrimitive.int)
    }

    @Test
    fun `сбой сборки виден в панели а опубликованное всё ещё ждёт`() = app(seedBuild = seedBuild { error("build_seed.py упал") }) {
        db.upsertProduct(Product(MILK, "Молоко", null, Nutriments(59, 290, 320, 470), null), now = 1)

        postJson("/admin/api/seed/build")

        val seed = json("/admin/api/seed").jsonObject
        assertEquals("failed", seed.str("phase"))
        assertTrue(seed.str("message").contains("build_seed.py упал"))
        assertEquals(1, seed["pending"]!!.jsonPrimitive.int)
    }

    @Test
    fun `вторая сборка не запускается пока идёт первая`() = app(seedBuild = SeedBuildJob(SeedBuilder { "" }, launch = {})) {
        assertEquals(HttpStatusCode.Accepted, postJson("/admin/api/seed/build").status)

        assertEquals(HttpStatusCode.Conflict, postJson("/admin/api/seed/build").status)
        assertEquals("running", json("/admin/api/seed").jsonObject.str("phase"))
    }

    @Test
    fun `без репозитория рядом кнопки справочника нет`() = app {
        assertEquals("false", json("/admin/api/seed").jsonObject["available"].toString())
        assertEquals(HttpStatusCode.NotFound, postJson("/admin/api/seed/build").status)
    }

    @Test
    fun `сессии съёмки видны с расшифровкой и кадрами`() = app {
        File(dataDir, "scans/scan-1").apply { mkdirs() }.also {
            File(it, "readings.txt").writeText("ккал 59")
            File(it, "frame-00.jpg").writeBytes(byteArrayOf(1, 2, 3))
        }

        val scan = json("/admin/api/scans").jsonArray.single().jsonObject

        assertEquals("scan-1", scan.str("id"))
        assertEquals("ккал 59", scan.str("readings"))
        assertEquals("frame-00.jpg", scan["frames"]!!.jsonArray.single().jsonPrimitive.content)
        assertEquals(HttpStatusCode.OK, client.get("/admin/scans/scan-1/frame-00.jpg").status)
    }

    @Test
    fun `за пределы каталога съёмок кадр не читается`() = app {
        File(dataDir, "kcal-server.db").writeText("секрет")

        assertEquals(HttpStatusCode.NotFound, client.get("/admin/scans/..%2F/kcal-server.db").status)
        assertEquals(HttpStatusCode.NotFound, client.get("/admin/scans/scan-1/..%2F..%2Fkcal-server.db").status)
    }

    private fun seed(gtin: String, name: String, kcal: Int, fiber: Int? = null, serving: Int? = null) {
        val dir = File(dataDir, "seed").apply { mkdirs() }
        DriverManager.getConnection("jdbc:sqlite:${File(dir, "seed.db").path}").use { c ->
            c.createStatement().use {
                it.executeUpdate(
                    "CREATE TABLE product_seed (barcode TEXT PRIMARY KEY, name TEXT NOT NULL, brand TEXT, kcal100 INTEGER NOT NULL, " +
                        "prot100 INTEGER NOT NULL, fat100 INTEGER NOT NULL, carb100 INTEGER NOT NULL, fiber100 INTEGER, serving_g INTEGER, " +
                        "popularity INTEGER NOT NULL DEFAULT 0)"
                )
                it.executeUpdate("INSERT INTO product_seed VALUES ('$gtin', '$name', NULL, $kcal, 290, 320, 470, ${fiber ?: "NULL"}, ${serving ?: "NULL"}, 0)")
            }
        }
    }

    private fun JsonObject.str(key: String) = this[key]!!.jsonPrimitive.content

    private companion object {
        const val MILK = "4600699500001"

        /** Верный по контрольной цифре, но не тот: так телефон читает код с мятой пачки. */
        const val MISREAD = "4630015181294"
    }
}
