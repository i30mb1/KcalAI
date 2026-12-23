package n7.kcalai.feature.diary

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlin.test.AfterTest
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.yield
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.nearby.NearbyDiscovery
import n7.kcalai.nearby.OfferInbox
import n7.kcalai.nearby.OfferReceiver
import n7.kcalai.nearby.Peer
import n7.kcalai.nearby.pageUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Адрес страницы дневника — тот же сервер, что принимает соседей: есть, пока он поднят
 * и телефон в Wi-Fi, и пропадает вместе с ним.
 */
class PageAddressTest {

    private class Discovery(var local: String?) : NearbyDiscovery {
        val advertised = mutableListOf<String>()
        var allowed = true
        override var vanishesInBackground = false
        override fun localNetworkAllowed(): Boolean = allowed

        override suspend fun advertise(name: String, port: Int) {
            advertised += name
        }

        var searches = 0
        var active = 0
        override fun peers(): Flow<List<Peer>> = flow {
            searches++
            active++
            try {
                awaitCancellation()
            } finally {
                active--
            }
        }
        override fun localAddress(): String? = local
        override fun stop() = Unit
    }

    /** Сервер живёт в области приложения, а не экрана; в тесте — в своей, и гаснет вместе с тестом. */
    private val lanScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @AfterTest
    fun stopLan() = lanScope.cancel()

    private object NoOffers : OfferInbox {
        override suspend fun waiting(day: Long): Int = 0
        override suspend fun receive(offer: PeerOfferEntity) = Unit
    }

    @Test
    fun `пока сервер поднят адрес есть — ушёл экран и адреса нет`() = runTest {
        val lan = NearbyPeersOverLan(Discovery("192.168.1.5"), OfferReceiver(NoOffers), myName = MutableStateFlow("Женя"), scope = lanScope)

        // Сокет настоящий: ждём его на настоящих потоках, а не на виртуальном времени теста.
        val address = withContext(Dispatchers.Default) {
            val running = launch { lan.serve().collect {} }
            lan.address().filterNotNull().first().also { running.cancelAndJoin() }
        }

        assertTrue(address.startsWith("http://192.168.1.5:"), address)
        // Без запаса страница гаснет вместе с экраном — сразу, как только сервер остановится.
        withContext(Dispatchers.Default) { withTimeout(5_000) { lan.address().first { it == null } } }
    }

    /**
     * Ушёл экран — страница держится запас: мельком заблокировал телефон — она не заметит.
     * Запас вышел — страница гаснет: убрал телефон надолго — связь честно закрывается.
     */
    @Test
    fun `ушёл экран — страница живёт запас и гаснет`() = runTest {
        val lan = NearbyPeersOverLan(
            Discovery("192.168.1.5"),
            OfferReceiver(NoOffers),
            myName = MutableStateFlow("Женя"),
            scope = lanScope,
            grace = MutableStateFlow(GRACE),
        )

        withContext(Dispatchers.Default) {
            val screen = launch { lan.serve().collect {} }
            lan.address().filterNotNull().first()
            screen.cancelAndJoin()

            delay(GRACE / 3)
            assertTrue(lan.address().first() != null, "запас ещё не вышел — страница жива")

            withTimeout(5_000) { lan.address().first { it == null } }
        }
    }

    /**
     * Имя нужно соседям — им видно, кто пишет. Странице оно не нужно: свой дневник
     * открывают и без него, а после «Не скажу» Яйцо имя больше не спрашивает.
     */
    @Test
    fun `без имени страница поднимается но себя соседям не объявляет`() = runTest {
        val discovery = Discovery("192.168.1.5")
        val lan = NearbyPeersOverLan(discovery, OfferReceiver(NoOffers), myName = MutableStateFlow(null), scope = lanScope)

        val address = withContext(Dispatchers.Default) {
            val running = launch { lan.serve().collect {} }
            lan.address().filterNotNull().first().also { running.cancelAndJoin() }
        }

        assertTrue(address.startsWith("http://192.168.1.5:"), address)
        assertTrue(discovery.advertised.isEmpty(), "без имени соседям объявлять нечего")
    }

    /**
     * Android 17 без разрешения на домашнюю сеть подменяет поиск соседей системным окном выбора устройства —
     * оно вставало бы на каждом запуске. Поэтому до разрешения ни объявления, ни поиска; сервер страницы — есть.
     */
    @Test
    fun `без разрешения на домашнюю сеть соседей не ищут а после разрешения ищут`() = runTest {
        val discovery = Discovery("192.168.1.5").apply { allowed = false }
        val lan = NearbyPeersOverLan(discovery, OfferReceiver(NoOffers), myName = MutableStateFlow("Женя"), scope = lanScope)

        withContext(Dispatchers.Default) {
            val running = launch { lan.serve().collect {} }
            lan.address().filterNotNull().first()
            delay(200)
            assertTrue(discovery.advertised.isEmpty(), "без разрешения — ни объявления, ни поиска")

            discovery.allowed = true
            assertTrue(lan.networkAllowed())
            withTimeout(5_000) { while (discovery.advertised.isEmpty()) delay(20) }
            running.cancelAndJoin()
        }

        assertEquals(listOf("Женя"), discovery.advertised)
    }

    /**
     * Сменили имя (в том числе со страницы) — соседям объявляемся заново, а сервер стоит:
     * перезапуск оборвал бы страницу, с которой имя и меняли.
     */
    @Test
    fun `смена имени сервер не перезапускает`() = runTest {
        val discovery = Discovery("192.168.1.5")
        val name = MutableStateFlow<String?>("Женя")
        val lan = NearbyPeersOverLan(discovery, OfferReceiver(NoOffers), myName = name, scope = lanScope)

        val (before, after) = withContext(Dispatchers.Default) {
            val running = launch { lan.serve().collect {} }
            val first = lan.address().filterNotNull().first()
            // Адрес поднимается раньше объявления: ждём первое имя, иначе сменим его до того, как оно прозвучало.
            while (discovery.advertised.isEmpty()) kotlinx.coroutines.delay(10)
            name.value = "Аня"
            while (discovery.advertised.size < 2) kotlinx.coroutines.delay(10)
            val second = lan.address().first()
            running.cancelAndJoin()
            first to second
        }

        assertEquals(before, after, "порт тот же — сервер не перезапускался")
        assertEquals(listOf("Женя", "Аня"), discovery.advertised)
    }

    /**
     * iOS снимает объявление через секунды после ухода в фон и сама не возвращает: iPad с открытым дневником
     * соседи не видели, пока приложение не перезапустят. Сервер при этом жив — страница не обрывается.
     */
    @Test
    fun `вернулся в дневник — где система снимает объявление там объявляемся заново`() = runTest {
        val discovery = Discovery("192.168.1.5").apply { vanishesInBackground = true }
        val lan = NearbyPeersOverLan(discovery, OfferReceiver(NoOffers), myName = MutableStateFlow("Женя"), scope = lanScope)

        val (before, after) = withContext(Dispatchers.Default) {
            val running = launch { lan.serve().collect {} }
            val first = lan.address().filterNotNull().first()
            withTimeout(5_000) { while (discovery.advertised.isEmpty()) delay(20) }
            lan.returned()
            withTimeout(5_000) { while (discovery.advertised.size < 2) delay(20) }
            val second = lan.address().first()
            running.cancelAndJoin()
            first to second
        }

        assertEquals(before, after, "сервер жив — его не трогаем")
        assertEquals(listOf("Женя", "Женя"), discovery.advertised)
    }

    /** Android объявление держит: повтор под тем же именем дал бы соседям второго — «Женя (2)». */
    @Test
    fun `вернулся в дневник — где объявление живо второго нет`() = runTest {
        val discovery = Discovery("192.168.1.5")
        val lan = NearbyPeersOverLan(discovery, OfferReceiver(NoOffers), myName = MutableStateFlow("Женя"), scope = lanScope)

        withContext(Dispatchers.Default) {
            val running = launch { lan.serve().collect {} }
            withTimeout(5_000) { while (discovery.advertised.isEmpty()) delay(20) }
            lan.returned()
            delay(500)
            running.cancelAndJoin()
        }

        assertEquals(listOf("Женя"), discovery.advertised)
    }

    /** Дома один адрес, в гостях другой: прежний в браузере уже не открывается. */
    @Test
    fun `вернулся в другой сети — адрес страницы новый`() = runTest {
        val discovery = Discovery("192.168.1.5")
        val lan = NearbyPeersOverLan(discovery, OfferReceiver(NoOffers), myName = MutableStateFlow("Женя"), scope = lanScope)

        val address = withContext(Dispatchers.Default) {
            val running = launch { lan.serve().collect {} }
            withTimeout(5_000) { while (discovery.advertised.isEmpty()) delay(20) }
            discovery.local = "10.0.0.7"
            lan.returned()
            withTimeout(5_000) { lan.address().first { it?.startsWith("http://10.0.0.7:") == true } }
                .also { running.cancelAndJoin() }
        }

        assertTrue(address!!.startsWith("http://10.0.0.7:"), address)
    }

    /** Долгий фон — iOS закрывает и сам сокет: телефон объявлен, а еда до него не доходит. */
    @Test
    fun `вернулся а приёмник закрыт — поднимается заново`() = runTest {
        val discovery = Discovery("127.0.0.1")
        val receiver = OfferReceiver(NoOffers)
        val lan = NearbyPeersOverLan(discovery, receiver, myName = MutableStateFlow("Женя"), scope = lanScope)

        withContext(Dispatchers.Default) {
            val running = launch { lan.serve().collect {} }
            withTimeout(5_000) { while (discovery.advertised.isEmpty()) delay(20) }
            receiver.stop()
            lan.returned()
            withTimeout(5_000) { while (discovery.advertised.size < 2) delay(20) }
            assertTrue(receiver.answers(), "приёмник обязан снова отвечать")
            running.cancelAndJoin()
        }
    }

    /**
     * Соседи выключены — телефон не объявляет себя и не ищет: поиск держит Wi-Fi на приёме мультикаста
     * и ест батарею. Страница дневника при этом работает.
     */
    @Test
    fun `соседи выключены — страница есть а ни объявления ни поиска нет`() = runTest {
        val discovery = Discovery("192.168.1.5")
        val lan = NearbyPeersOverLan(
            discovery,
            OfferReceiver(NoOffers),
            myName = MutableStateFlow("Женя"),
            scope = lanScope,
            neighbours = false,
        )

        val address = withContext(Dispatchers.Default) {
            val running = launch { lan.serve().collect {} }
            lan.address().filterNotNull().first().also {
                delay(200)
                running.cancelAndJoin()
            }
        }

        assertTrue(address.startsWith("http://192.168.1.5:"), address)
        assertTrue(discovery.advertised.isEmpty(), "соседи выключены — себя не объявляем")
        assertEquals(0, discovery.searches, "соседи выключены — не ищем")
    }

    /**
     * Приёмник и объявление себя — пока открыт дневник: без них до тебя не достучатся. А поиск соседей держит
     * Wi-Fi на приёме мультикаста и ест батарею — его приёмник не запускает.
     */
    @Test
    fun `приёмник объявляет себя но соседей не ищет`() = runTest {
        val discovery = Discovery("192.168.1.5")
        val lan = NearbyPeersOverLan(discovery, OfferReceiver(NoOffers), myName = MutableStateFlow("Женя"), scope = lanScope)

        withContext(Dispatchers.Default) {
            val running = launch { lan.serve().collect {} }
            withTimeout(5_000) { while (discovery.advertised.isEmpty()) delay(20) }
            delay(200)
            running.cancelAndJoin()
        }

        assertEquals(listOf("Женя"), discovery.advertised)
        assertEquals(0, discovery.searches, "искать — только по просьбе человека")
    }

    @Test
    fun `соседей ищут пока на поиск подписаны`() = runTest {
        val discovery = Discovery("192.168.1.5")
        val lan = NearbyPeersOverLan(discovery, OfferReceiver(NoOffers), myName = MutableStateFlow("Женя"), scope = lanScope)

        withContext(Dispatchers.Default) {
            val look = launch { lan.look().collect {} }
            withTimeout(5_000) { while (discovery.searches == 0) delay(20) }
            look.cancelAndJoin()
        }

        assertEquals(1, discovery.searches)
        assertEquals(0, discovery.active, "отписались — поиск погас")
    }

    /** Не в Wi-Fi — адреса, по которому браузер достучался бы, нет: молчим, а не врём. */
    @Test
    fun `не в Wi-Fi адреса нет`() = runTest {
        val lan = NearbyPeersOverLan(Discovery(null), OfferReceiver(NoOffers), myName = MutableStateFlow("Женя"), scope = lanScope)

        val running = launch { lan.serve().collect {} }
        yield()
        val address = lan.address().first()
        running.cancel()

        assertNull(address)
    }

    private companion object {
        val GRACE = 600.milliseconds
    }

    @Test
    fun `адрес страницы по IP и порту`() {
        assertEquals("http://192.168.1.5:47800/", pageUrl("192.168.1.5", 47800))
        assertEquals("http://[fe80::1]:47800/", pageUrl("fe80::1", 47800), "IPv6 в адресе — в квадратных скобках")
    }
}
