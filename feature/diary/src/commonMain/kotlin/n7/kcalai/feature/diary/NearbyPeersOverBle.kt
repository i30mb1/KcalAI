package n7.kcalai.feature.diary

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import n7.kcalai.model.DishPart
import n7.kcalai.model.Nutriments
import n7.kcalai.nearby.BleLink
import n7.kcalai.nearby.BleOffers
import n7.kcalai.nearby.OfferPacket
import n7.kcalai.nearby.encodeOffer

/**
 * Соседи по Bluetooth LE — когда общего Wi-Fi нет. Как и по сети: объявляемся, пока открыт дневник,
 * ищем — только пока открыт ряд «кому». Пришедшее проверяет и кладёт [BleOffers].
 *
 * Без имени и без разрешения Bluetooth молчит: соседу надо видеть, кто пишет, а спрашивают разрешение
 * один раз — на «поделиться» или «Включить» Зёрнышку (см. [BleLink.canAsk]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NearbyPeersOverBle(
    private val link: BleLink,
    private val offers: BleOffers,
    private val myName: Flow<String?>,
) : NearbyPeers {

    /** Разрешён ли Bluetooth: перечитывается в [networkAllowed] — после окна разрешения объявляемся сразу. */
    private val allowed = MutableStateFlow(link.allowed())

    /** Кто нашёлся: по ключу чипса — id платформы. Остаётся и после поиска: выбирают из уже найденных. */
    private var known = emptyMap<String, String>()

    private val named: Flow<String?> = myName.map { it?.takeIf(String::isNotBlank) }

    /** Имя, когда можно: назвались и Bluetooth разрешён. */
    private val ready: Flow<String?> = named.combine(
        // Перечитывается на каждую подписку: Bluetooth могли выключить или разрешить, пока экрана не было.
        flow {
            allowed.value = link.allowed()
            emitAll(allowed)
        },
    ) { name, ok -> name.takeIf { ok } }.distinctUntilChanged()

    override fun serve(): Flow<Unit> = ready.flatMapLatest { name ->
        if (name == null) flowOf(Unit) else link.advertise(name, offers::onChunk)
    }

    override fun look(): Flow<List<NearbyPerson>> = ready.map { it != null }.distinctUntilChanged().flatMapLatest { can ->
        if (can) link.scan() else flowOf(emptyList())
    }
        .onEach { peers -> known = known + peers.associate { BLE_KEY + it.id to it.id } }
        .map { peers -> peers.map { NearbyPerson(id = BLE_KEY + it.id, name = it.name) } }

    /** Спрашивать нечего: разрешён или уже отказали. Разрешили — объявляемся. */
    override fun networkAllowed(): Boolean {
        allowed.value = link.allowed()
        return allowed.value || !link.canAsk()
    }

    override suspend fun send(id: String, food: String, grams: Int, nutriments: Nutriments, parts: List<DishPart>?): Boolean {
        val to = known[id] ?: return false
        val from = named.first() ?: return false
        val packet = OfferPacket(from = from, food = food, grams = grams, nutriments = nutriments, parts = parts)
        return link.send(to, encodeOffer(packet).encodeToByteArray())
    }

    private companion object {
        /** Ключи чипсов Bluetooth — со своим началом: с ключами сети они не пересекаются. */
        const val BLE_KEY = "ble:"
    }
}
