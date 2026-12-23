package n7.kcalai.feature.diary

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlin.time.Duration
import n7.kcalai.model.DishPart
import n7.kcalai.model.Nutriments
import n7.kcalai.nearby.NearbyDiscovery
import n7.kcalai.nearby.OfferPacket
import n7.kcalai.nearby.OfferReceiver
import n7.kcalai.nearby.OfferSender
import n7.kcalai.nearby.Peer
import n7.kcalai.nearby.graceStarted
import n7.kcalai.nearby.pageUrl

/**
 * Соседи по общей сети — для экрана.
 *
 * Одна реализация на обе платформы: своё у них только обнаружение
 * ([NearbyDiscovery]), а приёмник, отправка и правила — общие.
 *
 * Жизнь приёмника привязана к подписке на [serve], но живёт он в области приложения
 * ([scope]): экран подписан — телефон слушает и объявляет себя; экран ушёл — сервер
 * держится ещё [grace] и гаснет, а вернулся раньше — продолжается без перезапуска.
 * Мельком заблокировал телефон — страница в браузере не заметит. Отдельно заводить
 * и гасить его никому не нужно, и забыть выключить нельзя. Дольше запаса платформы
 * сами не дают: на Android фоновая служба намеренно исключена, а iOS приостанавливает
 * приложение через десятки секунд после ухода.
 *
 * Соседей ищет только [look] — пока на него подписаны: поиск держит Wi-Fi на приёме мультикаста
 * и ест батарею, поэтому он идёт по просьбе человека, а не всё время, что открыт дневник.
 *
 * Пока человек не назвал имя, соседи молчат: соседу нужно видеть, кто ему пишет,
 * а «кто-то» в ленте — не предложение. Имя спрашивает Яйцо, и до ответа
 * ни объявления, ни поиска нет. Сервер при этом поднят: страница дневника
 * в браузере имени не требует — свой дневник открывают и без него.
 *
 * @param myName имя владельца; `null` — ещё не назвал
 * @param scope где живёт сервер — область приложения, а не экрана
 * @param grace сколько держать сервер после ухода экрана; `null` — пока система не остановит
 * @param neighbours включены ли соседи. Выключены — ни объявления, ни поиска: поиск держит Wi-Fi на приёме
 *   мультикаста и ест батарею, а страница дневника работает и без них
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NearbyPeersOverLan(
    private val discovery: NearbyDiscovery,
    private val receiver: OfferReceiver,
    private val myName: Flow<String?>,
    scope: CoroutineScope,
    grace: Flow<Duration?> = flowOf(Duration.ZERO),
    private val sender: OfferSender = OfferSender(),
    private val neighbours: Boolean = true,
) : NearbyPeers {

    /** Адреса соседей: экран знает только имя и ключ, адрес — дело этого класса. */
    private var known = emptyMap<String, Peer>()

    private val page = MutableStateFlow<String?>(null)

    private val around = MutableStateFlow<List<Peer>>(emptyList())

    /** Соседи с адресами — для страницы дневника: у каждого из них своя страница. */
    val lanPeers: StateFlow<List<Peer>> = around.asStateFlow()

    override fun address(): Flow<String?> = page

    /**
     * Разрешена ли домашняя сеть. Android 17 без неё подменяет поиск соседей системным окном выбора
     * устройства — на каждом запуске, — поэтому до разрешения ни объявления, ни поиска. Кто спросил и узнал,
     * что разрешили, — тот и будит поиск: проверка запоминается.
     */
    private val allowed = MutableStateFlow(discovery.localNetworkAllowed())

    override fun networkAllowed(): Boolean = discovery.localNetworkAllowed().also { allowed.value = it }

    /** Человек вернулся в дневник. Никто не слушает — и поднимать нечего: приёмник встанет сам. */
    private val returns = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Сервер и соседи — одни на всех, кто смотрит: экран и запас после него. */
    private val running: SharedFlow<Unit> = flow {
        // Сервер — на всё время экрана, а не на имя: смена имени (в том числе со страницы)
        // не должна обрывать страницу, с которой его и меняли.
        val first = listen()
        try {
            emitAll(
                myName
                    // Профиль повторяет себя на каждое изменение базы — объявляемся заново только на новое имя.
                    .map { it?.takeIf(String::isNotBlank) }
                    // Без домашней сети объявляться незачем: соседи не дозовутся, а поиск встал бы окном.
                    .combine(allowed) { name, network -> name.takeIf { network && neighbours } }
                    .combine(standing(first)) { name, standing -> name to standing }
                    .distinctUntilChanged()
                    .flatMapLatest { (name, standing) -> announced(name, standing.port) },
            )
        } finally {
            page.value = null
            discovery.stop()
            receiver.stop()
        }
    }.shareIn(scope, graceStarted(grace), replay = 1)

    override fun serve(): Flow<Unit> = running

    override fun returned() {
        returns.tryEmit(Unit)
    }

    /** На каком порту стоим; [times] растёт, когда объявиться надо заново, хоть имя и порт прежние. */
    private data class Standing(val port: Int, val times: Int = 0)

    /**
     * Запас [graceStarted] держит приёмник «без перезапуска», но система этого не обещала: iOS, приостановив
     * приложение, снимает объявление, а то и закрывает сокет. На возврате поднимаем то, что пропало.
     */
    private fun standing(first: Int): Flow<Standing> = flow {
        var now = Standing(first)
        emit(now)
        returns.collect {
            val alive = receiver.answers()
            // Ушёл из одной сети, вернулся в другой: сервер тот же, а адрес у телефона новый.
            if (alive) showPage(now.port)
            if (alive && !discovery.vanishesInBackground) return@collect
            now = Standing(port = if (alive) now.port else listen(), times = now.times + 1)
            emit(now)
        }
    }

    /** Страница дневника — на том же сервере, что приёмник: её адрес живёт, пока он поднят. */
    private suspend fun listen(): Int {
        val port = receiver.start()
        showPage(port)
        return port
    }

    private fun showPage(port: Int) {
        page.value = discovery.localAddress()?.let { pageUrl(it, port) }
    }

    /** Ищем, только когда есть чем назваться и сеть разрешена: иначе соседу не ответить, а поиск встал бы окном. */
    override fun look(): Flow<List<NearbyPerson>> =
        myName
            .map { it?.takeIf(String::isNotBlank) != null }
            .combine(allowed) { named, network -> named && network && neighbours }
            .distinctUntilChanged()
            .flatMapLatest { can -> if (can) discovery.peers() else flowOf(emptyList()) }
            .onEach { peers ->
                known = peers.associateBy { it.key }
                around.value = peers
            }
            .onCompletion { around.value = emptyList() }
            .map { peers -> peers.map { NearbyPerson(id = it.key, name = it.name) } }

    /** @param name как объявиться соседям; `null` — назваться нечем: не объявляемся */
    private fun announced(name: String?, port: Int): Flow<Unit> =
        if (name == null) {
            flowOf(Unit)
        } else {
            flow {
                discovery.advertise(name, port)
                emit(Unit)
            }
        }

    override suspend fun send(id: String, food: String, grams: Int, nutriments: Nutriments, parts: List<DishPart>?): Boolean {
        val peer = known[id] ?: return false
        val from = myName.first() ?: return false
        return sender.send(
            host = peer.host,
            port = peer.port,
            packet = OfferPacket(from = from, food = food, grams = grams, nutriments = nutriments, parts = parts),
        )
    }
}

/** Ключ соседа: имя у двоих в одной сети не повторяется — его назначает Bonjour. */
private val Peer.key: String get() = name
