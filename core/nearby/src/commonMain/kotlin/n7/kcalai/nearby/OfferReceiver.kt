package n7.kcalai.nearby

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.serverConfig
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.network.selector.SelectorManager
import io.ktor.network.sockets.aSocket
import io.ktor.network.sockets.openReadChannel
import io.ktor.network.sockets.openWriteChannel
import io.ktor.utils.io.readLine
import io.ktor.utils.io.readBuffer
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlinx.io.readByteArray
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.model.Log
import kotlin.time.Clock

/** Куда приёмник кладёт пришедшее. Базу он не знает — её подставляет приложение. */
interface OfferInbox {

    /** Сколько предложений за [day] уже ждёт ответа: по ним считается предел. */
    suspend fun waiting(day: Long): Int

    suspend fun receive(offer: PeerOfferEntity)
}

/**
 * Ещё что-то, что телефон отдаёт в домашней сети, — на том же порту, что приёмник.
 *
 * Сервер у телефона один: так его адрес, объявленный соседям, — это и адрес
 * страницы дневника, и браузеру по ссылке соседа не нужно знать второй порт.
 */
fun interface LanRoutes {
    fun Application.install()
}

/**
 * Порт приёмника, пока он свободен. Постоянный, а не случайный: адрес страницы
 * дневника человек кладёт в закладки браузера. Из незанятого диапазона: стандартные
 * для разработки 8080 и 3000 вечно кем-то заняты.
 */
const val LAN_PORT = 47800

/** Путь, по которому сосед присылает предложение. Он же объявляется в сети. */
const val OFFER_PATH = "/offer"

/**
 * Больше стольких ждущих предложений не принимаем.
 *
 * Не защита дневника — в него без тапа всё равно ничего не попадёт, — а защита
 * ленты: иначе любой в той же сети набьёт её доверху, и человек не найдёт среди
 * чужого своё.
 */
const val OFFERS_WAITING_MAX = 10

/**
 * Приёмник предложений: слушает, пока дневник на экране.
 *
 * Сервер на самом телефоне, а не посредник в облаке: еда едет напрямую соседу
 * по домашней сети, минуя наши серверы, — так обещано в политике. На Android
 * фоновая служба намеренно исключена, а iOS сокет в фоне не держит, поэтому
 * приёмник живёт ровно столько, сколько открыт экран. Это не ограничение
 * реализации, а сценарий: оба человека рядом и оба смотрят в телефон.
 *
 * Порт — [port], а занят он — любой, какой даст система: соседи находят телефон
 * по имени, а не по номеру, и только закладка в браузере попросит обновиться.
 *
 * @param port какой порт занять, если он свободен; `0` — любой
 * @param routes что ещё отдать на этом же порту — страницу дневника
 */
class OfferReceiver(
    private val inbox: OfferInbox,
    private val clock: Clock = Clock.System,
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
    private val port: Int = 0,
    private val routes: LanRoutes? = null,
) {

    private var server: EmbeddedServer<*, *>? = null

    /** Порт, который занял поднятый сервер. */
    private var listening: Int? = null

    /** @return порт, на котором слушаем — его объявляют соседям */
    suspend fun start(): Int = withContext(Dispatchers.IO) {
        stop()
        onOwnPort() ?: listen(0) ?: error("приёмник не поднялся ни на одном порту")
    }

    /**
     * Порт прошлого сервера система отпускает не сразу: даём ему время, прежде чем менять адрес страницы.
     * `null` — порт заняло другое приложение: не повод оставаться без приёмника, возьмём любой.
     */
    private suspend fun onOwnPort(): Int? {
        if (port == 0) return null
        repeat(BUSY_TRIES) {
            listen(port)?.let { return it }
            delay(BUSY_PAUSE_MS)
        }
        Log.i(TAG, "порт $port занят, беру любой")
        return null
    }

    /**
     * О занятом порте CIO говорит не ошибкой старта, а исключением в своих корутинах: без обработчика
     * оно роняло на iOS всё приложение.
     *
     * @return порт; `null` — занят
     */
    private suspend fun listen(port: Int): Int? {
        val failures = CoroutineExceptionHandler { _, failure -> Log.i(TAG, "сервер на порту $port: $failure") }
        val config = serverConfig {
            parentCoroutineContext = failures
            module {
                routes?.run { install() }
                offers()
            }
        }
        val started = embeddedServer(CIO, config) {
            connector { this.port = port }
            // Иначе iOS не отдаёт порт, пока не остынут соединения прошлого сервера, — до минуты. На JVM так по умолчанию.
            reuseAddress = true
        }
        val taken = try {
            started.start(wait = false)
            withTimeoutOrNull(START_TIMEOUT_MS) { started.engine.resolvedConnectors().first().port }
        } catch (failure: Exception) {
            // Отменой CIO сообщает и о занятом порте; отменили нас самих — пробрасываем.
            currentCoroutineContext().ensureActive()
            Log.i(TAG, "сервер на порту $port не встал: $failure")
            null
        }
        if (taken == null) {
            started.stop(gracePeriodMillis = 0, timeoutMillis = STOP_TIMEOUT_MS)
            return null
        }
        server = started
        listening = taken
        return taken
    }

    private fun Application.offers() {
        routing {
            post(OFFER_PATH) {
                val body = call.receiveChannel().readBuffer(OFFER_PACKET_MAX + 1L).readByteArray()
                if (body.size > OFFER_PACKET_MAX) {
                    call.respondText("big", status = HttpStatusCode.PayloadTooLarge)
                    return@post
                }
                val packet = parseOffer(body.decodeToString())
                if (packet == null) {
                    // Чужой в сети или чужая версия — не повод объясняться подробно.
                    call.respondText("no", status = HttpStatusCode.BadRequest)
                    return@post
                }
                val day = clock.todayIn(zone).toEpochDays()
                if (inbox.waiting(day) >= OFFERS_WAITING_MAX) {
                    call.respondText("full", status = HttpStatusCode.TooManyRequests)
                    return@post
                }
                inbox.receive(packet.toOffer(now = clock.now().toEpochMilliseconds(), day = day))
                call.respondText("ok")
            }
        }
    }

    /**
     * Отвечает ли приёмник на своём порту — спрашиваем как сосед, запросом: iOS закрывает сокет
     * приостановленного приложения молча, и сервер об этом не знает.
     */
    suspend fun answers(): Boolean = withContext(Dispatchers.IO) {
        val port = listening ?: return@withContext false
        withTimeoutOrNull(ANSWER_TIMEOUT_MS) { answersOn(port) } ?: false
    }

    private suspend fun answersOn(port: Int): Boolean = SelectorManager(Dispatchers.IO).use { selector ->
        try {
            aSocket(selector).tcp().connect("127.0.0.1", port).use { socket ->
                socket.openWriteChannel(autoFlush = true)
                    .writeStringUtf8("GET $OFFER_PATH HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n")
                socket.openReadChannel().readLine() != null
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (closed: Exception) {
            Log.i(TAG, "приёмник не отвечает: $closed")
            false
        }
    }

    fun stop() {
        server?.stop(gracePeriodMillis = 0, timeoutMillis = STOP_TIMEOUT_MS)
        server = null
        listening = null
    }

    private companion object {
        const val TAG = "OfferReceiver"
        const val STOP_TIMEOUT_MS = 500L
        const val START_TIMEOUT_MS = 2_000L

        /** Вместе — секунда: дольше порт держит уже не прошлый сервер, а другое приложение. */
        const val BUSY_TRIES = 10
        const val BUSY_PAUSE_MS = 100L

        /** Сам себе живой сервер отвечает за миллисекунды. */
        const val ANSWER_TIMEOUT_MS = 2_000L
    }
}
