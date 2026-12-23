package n7.kcalai.nearby

import kotlinx.coroutines.test.runTest
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.model.Nutriments
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Еда соседу идёт напрямую, мимо системного HTTP. 23.12.2026 с телефона на iPad она не ушла дважды:
 * релиз Android не выпускает обычный HTTP («Cleartext HTTP traffic not permitted»), а в настройках Wi-Fi
 * был прописан прокси, и запрос к соседу уходил в него.
 */
class OfferWithoutPlatformHttpTest {

    private val system = ProxySelector.getDefault()

    @AfterTest
    fun allowPlatformHttp() = ProxySelector.setDefault(system)

    /**
     * Запрета Android на JVM нет, поэтому его роль играет выбор прокси: через него проходит каждый
     * запрос `HttpURLConnection`, и отказывают только ему — своим сокетам Android не мешает.
     */
    @Test
    fun `системный HTTP запрещён — еда до соседа всё равно доходит`() = delivers {
        val platform = Throwable().stackTrace.any { it.className == "sun.net.www.protocol.http.HttpURLConnection" }
        if (platform) throw IllegalArgumentException("Cleartext HTTP traffic not permitted")
        Proxy.NO_PROXY
    }

    @Test
    fun `в настройках Wi-Fi прописан прокси — еда идёт соседу мимо него`() = delivers {
        // Порт 1 никто не слушает: пошли бы через прокси — получили бы отказ.
        Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 1))
    }

    private fun delivers(proxy: () -> Proxy) = runTest {
        val offers = mutableListOf<PeerOfferEntity>()
        val receiver = OfferReceiver(object : OfferInbox {
            override suspend fun waiting(day: Long): Int = offers.size
            override suspend fun receive(offer: PeerOfferEntity) {
                offers += offer
            }
        })
        val port = receiver.start()
        ProxySelector.setDefault(object : ProxySelector() {
            override fun select(uri: URI?): List<Proxy> = listOf(proxy())
            override fun connectFailed(uri: URI?, address: SocketAddress?, error: IOException?) = Unit
        })

        val sent = OfferSender().send(
            host = "127.0.0.1",
            port = port,
            packet = OfferPacket("Аня", "Гречка", 200, Nutriments(kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130)),
        )
        receiver.stop()

        assertTrue(sent)
        assertEquals("Гречка", offers.single().displayName)
    }
}
