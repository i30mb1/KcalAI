package n7.kcalai.nearby

import kotlinx.coroutines.test.runTest
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.model.Nutriments
import java.io.IOException
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Android в релизе не выпускает обычный HTTP через `HttpURLConnection`: 23.12.2026 еда с телефона на iPad
 * не ушла с «Cleartext HTTP traffic not permitted», а в debug, где HTTP разрешён, всё доходило.
 *
 * Запрета Android на JVM нет, поэтому здесь его роль играет выбор прокси: через него проходит каждый
 * запрос `HttpURLConnection`, и отказывают только ему — своим сокетам Android не мешает.
 */
class OfferWithoutPlatformHttpTest {

    private val system = ProxySelector.getDefault()

    @BeforeTest
    fun forbidPlatformHttp() = ProxySelector.setDefault(object : ProxySelector() {
        override fun select(uri: URI?): List<Proxy> {
            val platform = Throwable().stackTrace.any { it.className == "sun.net.www.protocol.http.HttpURLConnection" }
            if (platform) throw IllegalArgumentException("Cleartext HTTP traffic not permitted")
            return listOf(Proxy.NO_PROXY)
        }

        override fun connectFailed(uri: URI?, address: SocketAddress?, error: IOException?) = Unit
    })

    @AfterTest
    fun allowPlatformHttp() = ProxySelector.setDefault(system)

    @Test
    fun `системный HTTP запрещён — еда до соседа всё равно доходит`() = runTest {
        val offers = mutableListOf<PeerOfferEntity>()
        val receiver = OfferReceiver(object : OfferInbox {
            override suspend fun waiting(): Int = offers.size
            override suspend fun receive(offer: PeerOfferEntity) {
                offers += offer
            }
        })
        val port = receiver.start()

        val sent = OfferSender().send(
            host = "127.0.0.1",
            port = port,
            packet = OfferPacket("Аня", "Гречка", 200, Nutriments(kcal100 = 110, prot100 = 420, fat100 = 110, carb100 = 2_130)),
        )
        receiver.stop()

        assertTrue(sent)
        assertTrue(offers.single().displayName == "Гречка")
    }
}
