package n7.kcalai.nearby

import kotlinx.coroutines.test.runTest
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.model.DishPart
import n7.kcalai.model.Nutriments
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Еда по Bluetooth — когда общего Wi-Fi нет. В одну запись Bluetooth влезает пара сотен байт,
 * поэтому пакет едет кусками; собирается он у получателя и проходит те же проверки, что из сети.
 */
class BleOffersTest {

    private val buckwheat = Nutriments(kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130, fiber100 = 280)
    private val dish = OfferPacket(
        "Аня", "Гречка с курицей", 250, buckwheat,
        parts = listOf(DishPart("Гречка", 150, buckwheat), DishPart("Курица", 100, buckwheat)),
    )

    private suspend fun BleOffers.deliver(from: String, packet: OfferPacket, size: Int = 20): Boolean =
        bleFrames(encodeOffer(packet).encodeToByteArray(), size).map { onChunk(from, it) }.last()

    @Test
    fun `блюдо доходит кусками`() = runTest {
        val inbox = Inbox()
        val offers = BleOffers(inbox)

        assertTrue(offers.deliver("a", dish))

        val stored = inbox.offers.single()
        assertEquals("Гречка с курицей" to 250, stored.displayName to stored.grams)
        assertEquals(dish.parts, offerParts(stored))
    }

    @Test
    fun `куски не длиннее записи`() {
        val frames = bleFrames(ByteArray(1000) { 1 }, 180)

        assertTrue(frames.all { it.size <= 180 })
        assertEquals(1000, frames.sumOf { it.size - 1 })
    }

    /** Двое шлют разом — куски не перемешиваются: собирается у каждого своё. */
    @Test
    fun `двое шлют разом`() = runTest {
        val inbox = Inbox()
        val offers = BleOffers(inbox)
        val a = bleFrames(encodeOffer(dish).encodeToByteArray(), 20)
        val b = bleFrames(encodeOffer(dish.copy(from = "Олег")).encodeToByteArray(), 20)

        for (i in 0 until maxOf(a.size, b.size)) {
            a.getOrNull(i)?.let { offers.onChunk("a", it) }
            b.getOrNull(i)?.let { offers.onChunk("b", it) }
        }

        assertEquals(setOf("Аня", "Олег"), inbox.offers.map { it.fromName }.toSet())
    }

    @Test
    fun `мусор не принимается`() = runTest {
        val inbox = Inbox()
        val offers = BleOffers(inbox)

        assertFalse(bleFrames("{\"v\":99}".encodeToByteArray(), 20).map { offers.onChunk("a", it) }.last())
        assertFalse(offers.onChunk("a", ByteArray(0)))
        assertTrue(inbox.offers.isEmpty())
    }

    /** Бесконечный пакет не копится в памяти: сверх предела — отказ, и всё собранное забыто. */
    @Test
    fun `слишком длинное не копится`() = runTest {
        val offers = BleOffers(Inbox())
        val chunk = byteArrayOf(0) + ByteArray(179) { 'a'.code.toByte() }

        val answers = List(100) { offers.onChunk("a", chunk) }

        assertFalse(answers.last())
    }

    @Test
    fun `ленту не забивают`() = runTest {
        val inbox = Inbox(waiting = OFFERS_WAITING_MAX)
        val offers = BleOffers(inbox)

        assertFalse(offers.deliver("a", dish))
        assertTrue(inbox.offers.isEmpty())
    }

    @Test
    fun `имя едет как есть`() {
        assertEquals("Женя", bleName("Женя".encodeToByteArray()))
        assertNull(bleName(ByteArray(0)))
        assertEquals(OFFER_NAME_MAX, bleName(ByteArray(300) { 'a'.code.toByte() })?.length)
    }

    private class Inbox(private val waiting: Int = 0) : OfferInbox {
        val offers = mutableListOf<PeerOfferEntity>()
        override suspend fun waiting(day: Long) = waiting + offers.size
        override suspend fun receive(offer: PeerOfferEntity) {
            offers += offer
        }
    }
}
