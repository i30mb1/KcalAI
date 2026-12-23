package n7.kcalai.feature.diary

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.model.DishPart
import n7.kcalai.model.Nutriments
import n7.kcalai.nearby.BleLink
import n7.kcalai.nearby.BleOffers
import n7.kcalai.nearby.BlePeer
import n7.kcalai.nearby.OfferAnswer
import n7.kcalai.nearby.OfferInbox
import n7.kcalai.nearby.OfferPacket
import n7.kcalai.nearby.parseAnswer
import n7.kcalai.nearby.parseOffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Соседей ищут двумя путями сразу: по Wi-Fi — если сеть общая, по Bluetooth — если нет.
 * Человеку путь не виден: в ряду «кому» один чипс на человека, а еда уходит тем путём, что дойдёт.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NearbyBothTest {

    private val kefir = Nutriments(kcal100 = 40, prot100 = 300, fat100 = 100, carb100 = 400)
    private val name = MutableStateFlow<String?>("Женя")
    private val link = FakeLink()
    private val ble = NearbyPeersOverBle(link, BleOffers(NoInbox), name)

    @Test
    fun `по Bluetooth объявляемся под своим именем`() = runTest {
        backgroundScope.launch { ble.serve().collect {} }
        runCurrent()

        assertEquals(listOf("Женя"), link.advertised)
    }

    /** Соседу надо видеть, кто пишет: без имени не объявляемся и не ищем. */
    @Test
    fun `без имени Bluetooth молчит`() = runTest {
        name.value = null
        backgroundScope.launch { ble.serve().collect {} }
        backgroundScope.launch { ble.look().collect {} }
        runCurrent()

        assertTrue(link.advertised.isEmpty())
        assertEquals(0, link.scans)
    }

    @Test
    fun `без разрешения Bluetooth молчит`() = runTest {
        link.permitted = false
        backgroundScope.launch { ble.serve().collect {} }
        backgroundScope.launch { ble.look().collect {} }
        runCurrent()

        assertTrue(link.advertised.isEmpty())
        assertEquals(0, link.scans)
    }

    @Test
    fun `по Bluetooth еда уходит с составом`() = runTest {
        link.around.value = listOf(BlePeer("aa:bb", "Аня"))
        val found = ble.look().first { it.isNotEmpty() }

        val parts = listOf(DishPart("Кефир", 100, kefir), DishPart("Хлопья", 50, kefir))
        assertTrue(ble.send(found.single().id, OfferPacket("Женя", "Кефир с хлопьями", 150, kefir, parts = parts)))

        val (to, bytes) = link.sent.single()
        assertEquals("aa:bb", to)
        val packet = parseOffer(bytes.decodeToString())!!
        assertEquals(Triple("Женя", "Кефир с хлопьями", parts), Triple(packet.from, packet.food, packet.parts))
    }

    /** Аня в той же сети и рядом по Bluetooth — в ряду она одна. */
    @Test
    fun `один человек по двум путям — один чипс`() = runTest {
        val lan = FakeLan(listOf(NearbyPerson("lan-anya", "Аня"), NearbyPerson("lan-oleg", "Олег")))
        link.around.value = listOf(BlePeer("aa:bb", "Аня"), BlePeer("cc:dd", "Маша"))
        val both = NearbyPeersBoth(lan, ble)

        val people = seenOf(both)

        assertEquals(listOf("Аня", "Олег", "Маша"), people.map { it.name })
    }

    /** Сеть общая — по ней: быстрее и дальше. Wi-Fi не донёс — тот же пакет по Bluetooth. */
    @Test
    fun `Wi-Fi не донёс — уходит по Bluetooth`() = runTest {
        val lan = FakeLan(listOf(NearbyPerson("lan-anya", "Аня")), reachable = false)
        link.around.value = listOf(BlePeer("aa:bb", "Аня"))
        val both = NearbyPeersBoth(lan, ble)
        val anya = seenOf(both).single()

        assertTrue(both.send(anya.id, OfferPacket("Женя", "Кефир", 200, kefir)))

        assertEquals(listOf("lan-anya"), lan.tried)
        assertEquals(listOf("aa:bb"), link.sent.map { it.first })
    }

    @Test
    fun `по Wi-Fi дошло — Bluetooth не трогаем`() = runTest {
        val lan = FakeLan(listOf(NearbyPerson("lan-anya", "Аня")))
        link.around.value = listOf(BlePeer("aa:bb", "Аня"))
        val both = NearbyPeersBoth(lan, ble)
        val anya = seenOf(both).single()

        assertTrue(both.send(anya.id, OfferPacket("Женя", "Кефир", 200, kefir)))

        assertTrue(link.sent.isEmpty())
    }

    /** Ответ на присланную еду едет теми же путями, что еда. */
    @Test
    fun `ответ не дошёл по Wi-Fi — уходит по Bluetooth`() = runTest {
        val lan = FakeLan(listOf(NearbyPerson("lan-anya", "Аня")), reachable = false)
        link.around.value = listOf(BlePeer("aa:bb", "Аня"))
        val both = NearbyPeersBoth(lan, ble)
        val anya = seenOf(both).single()

        assertTrue(both.answer(anya.id, OfferAnswer("k1", yes = true)))

        assertEquals(listOf("lan-anya"), lan.tried)
        assertEquals(OfferAnswer("k1", yes = true), parseAnswer(link.sent.single().second.decodeToString()))
    }

    /** Bluetooth ещё не спрашивали — спросить вместе с домашней сетью; отказали — живём по Wi-Fi. */
    @Test
    fun `Bluetooth спрашивают один раз`() = runTest {
        val both = NearbyPeersBoth(FakeLan(emptyList()), ble)
        link.permitted = false
        link.askable = true
        assertFalse(both.networkAllowed())

        link.askable = false
        assertTrue(both.networkAllowed())
    }

    @Test
    fun `разрешили Bluetooth — объявляемся`() = runTest {
        link.permitted = false
        link.askable = true
        backgroundScope.launch { ble.serve().collect {} }
        runCurrent()
        assertTrue(link.advertised.isEmpty())

        link.permitted = true
        ble.networkAllowed()
        runCurrent()

        assertEquals(listOf("Женя"), link.advertised)
    }

    /** Кто в ряду, когда оба поиска отозвались. */
    private fun TestScope.seenOf(both: NearbyPeersBoth): List<NearbyPerson> {
        var last = emptyList<NearbyPerson>()
        backgroundScope.launch { both.look().collect { last = it } }
        runCurrent()
        return last
    }

    private class FakeLink : BleLink {
        var permitted = true
        var askable = false
        val advertised = mutableListOf<String>()
        val around = MutableStateFlow<List<BlePeer>>(emptyList())
        var scans = 0
        val sent = mutableListOf<Pair<String, ByteArray>>()

        override fun allowed() = permitted
        override fun canAsk() = askable && !permitted

        override fun advertise(name: String, onChunk: suspend (String, ByteArray) -> Boolean): Flow<Unit> = flow {
            advertised += name
            emit(Unit)
            awaitCancellation()
        }

        override fun scan(): Flow<List<BlePeer>> = around.onStart { scans++ }.onCompletion { }

        override suspend fun send(id: String, data: ByteArray): Boolean {
            sent += id to data
            return true
        }
    }

    private class FakeLan(people: List<NearbyPerson>, private val reachable: Boolean = true) : NearbyPeers {
        private val around = MutableStateFlow(people)
        val tried = mutableListOf<String>()
        override fun look(): Flow<List<NearbyPerson>> = around
        override suspend fun send(id: String, packet: OfferPacket): Boolean {
            tried += id
            return reachable
        }

        override suspend fun answer(id: String, answer: OfferAnswer): Boolean {
            tried += id
            return reachable
        }
    }

    private object NoInbox : OfferInbox {
        override suspend fun waiting(day: Long) = 0
        override suspend fun receive(offer: PeerOfferEntity) = Unit
    }
}
