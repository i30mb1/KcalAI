package n7.kcalai.nearby

import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.readLine
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import n7.kcalai.model.Log

/**
 * Отправка предложения соседу — напрямую, своим сокетом.
 *
 * Не HTTP-клиентом: системный Android в релизе не выпускает без шифрования, а сертификата у телефона
 * соседа быть не может; и любой клиент — и системный, и свой у Ktor — уводит запрос в прокси, если тот
 * прописан в настройках Wi-Fi. Сосед в той же комнате, и посредник к нему не нужен никогда.
 *
 * Ждём недолго: сосед в том же Wi-Fi отвечает за миллисекунды, и ждать его десять секунд значит
 * показать человеку зависший экран там, где сосед просто вышел из сети.
 *
 * На сетевых сбоях не бросаем: сосед уходит из сети постоянно, и «не ушло» здесь — штатный исход,
 * а не поломка.
 */
class OfferSender {

    /** @return приняли ли предложение. `false` — не ушло: сосед молчит или отказал. */
    suspend fun send(host: String, port: Int, packet: OfferPacket): Boolean =
        sendRaw(host, port, encodeOffer(packet))

    /** Ответ на присланную еду — её отправителю. @return узнал ли он его */
    suspend fun answer(host: String, port: Int, answer: OfferAnswer): Boolean =
        sendRaw(host, port, encodeAnswer(answer))

    /** Отдельно от [send] — чтобы тест мог послать то, чего отправитель не составил бы. */
    internal suspend fun sendRaw(host: String, port: Int, body: String): Boolean = try {
        val status = withContext(Dispatchers.IO) { withTimeoutOrNull(TIMEOUT_MS) { post(host, port, body) } }
        if (status !in ACCEPTED) Log.i(TAG, "предложение не принято: ${status ?: "нет ответа"}")
        status in ACCEPTED
    } catch (cancellation: CancellationException) {
        // Экран закрыли — это не сбой сети.
        throw cancellation
    } catch (error: Exception) {
        Log.i(TAG, "предложение не ушло: $error")
        false
    }

    /** @return код ответа; `null` — ответили не по-нашему */
    private suspend fun post(host: String, port: Int, body: String): Int? = SelectorManager(Dispatchers.IO).use { selector ->
        aSocket(selector).tcp().connect(host, port).use { socket ->
            val bytes = body.encodeToByteArray()
            val name = if (':' in host) "[${host.substringBefore('%')}]" else host
            val request = socket.openWriteChannel()
            request.writeStringUtf8(
                "POST $OFFER_PATH HTTP/1.1\r\nHost: $name:$port\r\nContent-Type: application/json\r\n" +
                    "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n",
            )
            request.writeFully(bytes)
            request.flush()
            // «HTTP/1.1 200 OK»: больше от ответа ничего не нужно.
            socket.openReadChannel().readLine()?.split(' ')?.getOrNull(1)?.toIntOrNull()
        }
    }

    private companion object {
        const val TAG = "OfferSender"

        /** На всё вместе — соединиться, отдать, услышать ответ. */
        const val TIMEOUT_MS = 5_000L

        val ACCEPTED = 200..299
    }
}
