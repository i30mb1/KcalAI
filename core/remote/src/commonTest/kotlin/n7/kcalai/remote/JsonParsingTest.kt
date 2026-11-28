package n7.kcalai.remote

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import n7.kcalai.database.ContributionEntity
import n7.kcalai.model.Nutriments
import n7.kcalai.model.ProductOrigin

/**
 * Разбор ответов — единственное, что в источниках можно проверить без сети,
 * и ровно то место, где чужой JSON ломает всё тихо.
 */
class JsonParsingTest {

    @Test
    fun `карточка OFF в наших единицах`() {
        val body = """
            {"status":1,"product":{
              "product_name":"Milk","product_name_ru":"Молоко 3,2%","brands":"Домик в деревне, ВБД",
              "serving_quantity":"250",
              "nutriments":{"energy-kcal_100g":59,"proteins_100g":2.9,"fat_100g":3.2,"carbohydrates_100g":4.7}
            }}
        """.trimIndent()

        val product = parseOffProduct("4600699500001", body)!!

        assertEquals("Молоко 3,2%", product.name)
        assertEquals("Домик в деревне", product.brand)
        assertEquals(Nutriments(kcal100 = 59, prot100 = 290, fat100 = 320, carb100 = 470), product.nutriments)
        assertEquals(250, product.servingG)
        assertEquals(ProductOrigin.OFF, product.origin)
    }

    /** Клетчатка в OFF приходит тем же блоком; нет поля — не ноль, а неизвестно. */
    @Test
    fun `клетчатка из OFF а без поля — неизвестна`() {
        fun body(fiber: String) = """
            {"status":1,"product":{"product_name":"Хлебцы ржаные",
              "nutriments":{"energy-kcal_100g":310,"proteins_100g":11,"fat_100g":2,"carbohydrates_100g":57$fiber}
            }}
        """.trimIndent()

        assertEquals(1650, parseOffProduct("4600000000017", body(""","fiber_100g":16.5"""))!!.nutriments!!.fiber100)
        assertNull(parseOffProduct("4600000000017", body(""))!!.nutriments!!.fiber100)
    }

    @Test
    fun `пустое русское название уступает общему`() {
        val body = """{"status":1,"product":{"product_name":"Milk","product_name_ru":"  ",
            "nutriments":{"energy-kcal_100g":59}}}"""

        assertEquals("Milk", parseOffProduct("1", body)!!.name)
    }

    @Test
    fun `калории из килоджоулей если ккал нет`() {
        val body = """{"status":1,"product":{"product_name":"X","nutriments":{"energy-kj_100g":418.4}}}"""

        assertEquals(100, parseOffProduct("1", body)!!.nutriments!!.kcal100)
    }

    @Test
    fun `status 0 — товара нет`() {
        assertNull(parseOffProduct("1", """{"status":0}"""))
    }

    @Test
    fun `битый JSON — не исключение а промах`() {
        assertNull(parseOffProduct("1", "<html>502</html>"))
        assertNull(parseServerProduct("1", "{"))
        assertNull(parseManifest("http://s", "[]"))
        assertEquals(emptySet(), parseAccepted("oops"))
    }

    /**
     * Мусорные числа не показываются, но товар по-прежнему известен по названию:
     * карточка нового продукта откроется с ним, и справочник предложит похожий.
     */
    @Test
    fun `КБЖУ вне допустимого — остаётся только название`() {
        val body = """{"status":1,"product":{"product_name":"X","nutriments":{"energy-kcal_100g":5000}}}"""

        val product = parseOffProduct("1", body)!!

        assertEquals("X", product.name)
        assertNull(product.nutriments)
    }

    /** В российском разделе OFF это частый случай: фото и название есть, таблицу никто не вбил. */
    @Test
    fun `название без КБЖУ — товар известен по имени`() {
        val body = """{"status":1,"product":{"product_name_ru":"Творог 5%","brands":"Простоквашино","nutriments":{}}}"""

        val product = parseOffProduct("4600000000017", body)!!

        assertEquals("Творог 5%", product.name)
        assertEquals("Простоквашино", product.brand)
        assertNull(product.nutriments)
    }

    @Test
    fun `без названия и без КБЖУ — промах`() {
        assertNull(parseOffProduct("1", """{"status":1,"product":{"brands":"X"}}"""))
    }

    @Test
    fun `ответ своего сервера уже в наших единицах`() {
        val body = """{"gtin":"4600699500001","name":"Молоко","brand":"ДвД",
            "kcal100":59,"prot100":290,"fat100":320,"carb100":470,"servingG":250}"""

        val product = parseServerProduct("4600699500001", body)!!

        assertEquals(Nutriments(59, 290, 320, 470), product.nutriments)
        assertEquals("ДвД", product.brand)
        assertEquals(250, product.servingG)
        assertEquals(ProductOrigin.SERVER, product.origin)
    }

    @Test
    fun `без порции и бренда — null — не ноль и пустая строка`() {
        val product = parseServerProduct("1", """{"name":"X","kcal100":59}""")!!

        assertNull(product.brand)
        assertNull(product.servingG)
    }

    @Test
    fun `подтверждённые вклады`() {
        assertEquals(setOf("1", "2"), parseAccepted("""{"accepted":["1","2"]}"""))
    }

    @Test
    fun `относительная ссылка манифеста достраивается от сервера`() {
        val manifest = parseManifest("http://s", """{"version":3,"sha256":"ab","size":10,"url":"/v1/seed/3.db"}""")!!

        assertEquals(SeedManifest(3, "ab", 10, "http://s/v1/seed/3.db"), manifest)
    }

    @Test
    fun `вклад уходит в единицах контракта без пустой порции`() {
        val json = contributionsJson(
            listOf(
                ContributionEntity(
                    gtin = "1", name = "Сыр \"Российский\"", kcal100 = 350, prot100 = 2400, fat100 = 2900,
                    carb100 = 0, servingG = null, createdAt = 1757721600000,
                ),
            ),
        )

        assertEquals(
            """[{"gtin":"1","name":"Сыр \"Российский\"","kcal100":350,"prot100":2400,"fat100":2900,""" +
                """"carb100":0,"createdAt":1757721600000}]""",
            json,
        )
    }

    /** Опубликованное в панели приходит с клетчаткой; без поля она неизвестна, а не ноль. */
    @Test
    fun `клетчатка опубликованного на сервере доезжает до телефона`() {
        val body = """{"name":"Псиллиум","kcal100":42,"prot100":290,"fat100":10,"carb100":730"""

        assertEquals(8500, parseServerProduct("4620094390281", "$body,\"fiber100\":8500}")!!.nutriments!!.fiber100)
        assertNull(parseServerProduct("4620094390281", "$body}")!!.nutriments!!.fiber100)
    }

    /** Клетчатка уходит в тот же блок, что и БЖУ; неизвестная — ключа нет вовсе. */
    @Test
    fun `клетчатка вклада уходит полем fiber100, а неизвестная не уходит`() {
        val known = contributionsJson(
            listOf(
                ContributionEntity(
                    gtin = "1", name = "Отруби", kcal100 = 200, prot100 = 1000, fat100 = 500,
                    carb100 = 3000, servingG = null, createdAt = 1, fiber100 = 4000,
                ),
            ),
        )

        assertEquals(
            """[{"gtin":"1","name":"Отруби","kcal100":200,"prot100":1000,"fat100":500,""" +
                """"carb100":3000,"fiber100":4000,"createdAt":1}]""",
            known,
        )
    }

    /** Короткое имя для ленты уходит рядом с названием и приходит с опубликованным; без него ключа нет. */
    @Test
    fun `короткое имя уходит с вкладом и приходит с сервера`() {
        val sent = contributionsJson(
            listOf(
                ContributionEntity(
                    gtin = "1", name = "Молоко Простоквашино 3,2% 0,95 л", kcal100 = 59, prot100 = 290, fat100 = 320,
                    carb100 = 470, servingG = null, createdAt = 1, shortName = "Молоко Простоквашино",
                ),
            ),
        )
        assertEquals(
            """[{"gtin":"1","name":"Молоко Простоквашино 3,2% 0,95 л","shortName":"Молоко Простоквашино","kcal100":59,""" +
                """"prot100":290,"fat100":320,"carb100":470,"createdAt":1}]""",
            sent,
        )

        val body = """{"name":"Молоко Простоквашино 3,2% 0,95 л","kcal100":59,"prot100":290,"fat100":320,"carb100":470"""
        assertEquals("Молоко Простоквашино", parseServerProduct("4600699500001", "$body,\"shortName\":\"Молоко Простоквашино\"}")!!.shortName)
        assertNull(parseServerProduct("4600699500001", "$body}")!!.shortName)
    }
}
