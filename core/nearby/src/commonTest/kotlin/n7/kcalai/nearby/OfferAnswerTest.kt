package n7.kcalai.nearby

import kotlinx.coroutines.test.runTest
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.model.Nutriments
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ответ получателя едет обратно тем же путём, что еда: по сети и по Bluetooth. Без него отправитель
 * не знал, записали его еду или нет.
 */
class OfferAnswerTest {

    private val buckwheat = Nutriments(kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130, fiber100 = 280)
    private val packet = OfferPacket("Аня", "Гречка", 200, buckwheat, id = "k1")

    @Test
    fun `у предложения есть номер и он доезжает до базы`() {
        assertEquals(packet, parseOffer(encodeOffer(packet)))
        assertEquals("k1", packet.toOffer(now = 1, day = 2).replyKey)
    }

    /** Старое приложение номера не шлёт: еда приходит как раньше, а отвечать некому. */
    @Test
    fun `предложение без номера принимается`() {
        val old = packet.copy(id = null)

        assertEquals(old, parseOffer(encodeOffer(old)))
        assertNull(old.toOffer(now = 1, day = 2).replyKey)
    }

    @Test
    fun `ответ разбирается обратно а еда — не ответ`() {
        assertEquals(OfferAnswer("k1", yes = true), parseAnswer(encodeAnswer(OfferAnswer("k1", yes = true))))
        assertEquals(OfferAnswer("k1", yes = false), parseAnswer(encodeAnswer(OfferAnswer("k1", yes = false))))
        assertNull(parseAnswer(encodeOffer(packet)))
        assertNull(parseOffer(encodeAnswer(OfferAnswer("k1", yes = true))), "старое приложение ответа не поймёт — и не примет за еду")
        assertNull(parseAnswer("{\"v\":1,\"answer\":\"k1\"}"), "без «да» или «нет» это не ответ")
    }

    @Test
    fun `ответ приходит по сети`() = runTest {
        val inbox = Inbox(known = setOf("k1"))
        val receiver = OfferReceiver(inbox)
        val port = receiver.start()

        val known = OfferSender().answer("127.0.0.1", port, OfferAnswer("k1", yes = true))
        val unknown = OfferSender().answer("127.0.0.1", port, OfferAnswer("чужой", yes = true))
        receiver.stop()

        assertTrue(known)
        assertFalse(unknown, "такого мы не отправляли")
        assertEquals(listOf(OfferAnswer("k1", yes = true)), inbox.answers)
        assertTrue(inbox.offers.isEmpty(), "ответ — не предложение")
    }

    @Test
    fun `ответ приходит по Bluetooth`() = runTest {
        val inbox = Inbox(known = setOf("k1"))
        val offers = BleOffers(inbox)
        val body = encodeAnswer(OfferAnswer("k1", yes = false)).encodeToByteArray()

        assertTrue(bleFrames(body, 20).map { offers.onChunk("a", it) }.last())
        assertEquals(listOf(OfferAnswer("k1", yes = false)), inbox.answers)
    }

    /** Лента забита чужим — это не повод терять ответ на своё. */
    @Test
    fun `ответ проходит и когда предложений ждёт слишком много`() = runTest {
        val inbox = Inbox(known = setOf("k1"), waiting = OFFERS_WAITING_MAX)

        assertEquals(OfferVerdict.TAKEN, inbox.take(encodeAnswer(OfferAnswer("k1", yes = true))))
        assertEquals(OfferVerdict.FULL, inbox.take(encodeOffer(packet)))
    }

    /** «Принято» потерялось в дороге, и человек нажал «Ещё раз» — второй карточки у получателя нет. */
    @Test
    fun `то же предложение второй раз не встаёт`() = runTest {
        val inbox = Inbox()

        assertEquals(OfferVerdict.TAKEN, inbox.take(encodeOffer(packet)))
        assertEquals(OfferVerdict.TAKEN, inbox.take(encodeOffer(packet)))

        assertEquals(1, inbox.offers.size)
    }

    private class Inbox(private val known: Set<String> = emptySet(), private val waiting: Int = 0) : OfferInbox {
        val offers = mutableListOf<PeerOfferEntity>()
        val answers = mutableListOf<OfferAnswer>()
        override suspend fun waiting(day: Long) = waiting + offers.size
        override suspend fun has(key: String) = offers.any { it.replyKey == key }
        override suspend fun receive(offer: PeerOfferEntity) {
            offers += offer
        }
        override suspend fun answered(answer: OfferAnswer): Boolean = (answer.key in known).also { if (it) answers += answer }
    }
}
