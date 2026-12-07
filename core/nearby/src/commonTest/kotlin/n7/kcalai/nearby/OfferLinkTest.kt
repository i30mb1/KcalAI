package n7.kcalai.nearby

import n7.kcalai.model.DishPart
import n7.kcalai.model.Nutriments
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Еда ссылкой — для тех, кто не рядом: в мессенджере, вечером, в другом городе.
 *
 * Всё о еде — во фрагменте после `#`: браузер его на сайт не отправляет, сервер не нужен и ничего не узнаёт.
 * Внутри тот же пакет, что по сети, — и те же проверки при приёме.
 */
class OfferLinkTest {

    private val buckwheat = Nutriments(kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130, fiber100 = 280)
    private val chicken = Nutriments(kcal100 = 190, prot100 = 2_300, fat100 = 1_000, carb100 = 0)

    @Test
    fun `еда переживает ссылку`() {
        val sent = OfferPacket("Женя", "Гречка с курицей", 250, buckwheat, parts = listOf(DishPart("Гречка", 150, buckwheat), DishPart("Курица", 100, chicken)))

        assertEquals(sent, parseOfferLink(offerLink(sent)))
    }

    /** Мессенджеры режут ссылку на «плохих» знаках — в ней только то, что ходит без кодирования. */
    @Test
    fun `в ссылке нет знаков которые режут мессенджеры`() {
        val link = offerLink(OfferPacket("Женя", "Сырники со сметаной", 180, buckwheat))

        assertTrue(link.startsWith(OFFER_LINK))
        assertTrue(link.removePrefix(OFFER_LINK).all { it.isLetterOrDigit() && it.code < 128 || it == '-' || it == '_' }, link)
    }

    @Test
    fun `чужая ссылка не еда`() {
        val food = offerLink(OfferPacket("Женя", "Гречка", 200, buckwheat)).substringAfter('#')

        assertNull(parseOfferLink("https://example.com/kcalai/e#$food"))
        assertNull(parseOfferLink("https://i30mb1.github.io/kcalai/policy/#$food"))
        assertNull(parseOfferLink("https://i30mb1.github.io/kcalai/e"))
        assertNull(parseOfferLink("https://i30mb1.github.io/kcalai/e#не-base64!"))
        assertNull(parseOfferLink(""))
    }

    /** Страничка без приложения открывается и со слешем на конце — приложение тоже понимает обе. */
    @Test
    fun `ссылка со слешем тоже еда`() {
        val sent = OfferPacket("Женя", "Гречка", 200, buckwheat)
        val food = offerLink(sent).substringAfter('#')

        assertEquals(sent, parseOfferLink("https://i30mb1.github.io/kcalai/e/#$food"))
    }
}
