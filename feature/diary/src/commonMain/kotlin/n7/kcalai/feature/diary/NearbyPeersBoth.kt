package n7.kcalai.feature.diary

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import n7.kcalai.model.DishPart
import n7.kcalai.model.Nutriments

/**
 * Соседи двумя путями сразу: по Wi-Fi — если сеть общая, по Bluetooth — если нет (в кафе, на улице, в гостях).
 *
 * Путь человеку не виден: в ряду «кому» один чипс на человека — по имени, — а еда уходит сначала по сети
 * (быстрее и дальше), не дошла — тот же пакет по Bluetooth.
 */
class NearbyPeersBoth(private val lan: NearbyPeers, private val ble: NearbyPeers) : NearbyPeers {

    /** Чипс -> как до человека достучаться каждым путём. Остаётся и после поиска. */
    private var routes = emptyMap<String, Route>()

    private class Route(val lan: String?, val ble: String?)

    override fun serve(): Flow<Unit> = merge(lan.serve(), ble.serve())

    override fun returned() {
        lan.returned()
        ble.returned()
    }

    override fun look(): Flow<List<NearbyPerson>> =
        // Каждый путь отзывается в своё время: кто нашёлся по одному, виден сразу.
        combine(lan.look().onStart { emit(emptyList()) }, ble.look().onStart { emit(emptyList()) }) { byLan, byBle ->
            val names = (byLan.map { it.name } + byBle.map { it.name }).distinct()
            val found = names.associateWith { name ->
                Route(lan = byLan.find { it.name == name }?.id, ble = byBle.find { it.name == name }?.id)
            }
            routes = routes + found
            names.map { NearbyPerson(id = it, name = it) }
        }

    override fun address(): Flow<String?> = lan.address()

    /** Оба пути перечитываются: разрешение могли дать на оба разом. */
    override fun networkAllowed(): Boolean {
        val byLan = lan.networkAllowed()
        val byBle = ble.networkAllowed()
        return byLan && byBle
    }

    override suspend fun send(id: String, food: String, grams: Int, nutriments: Nutriments, parts: List<DishPart>?): Boolean {
        val route = routes[id] ?: return false
        if (route.lan != null && lan.send(route.lan, food, grams, nutriments, parts)) return true
        return route.ble != null && ble.send(route.ble, food, grams, nutriments, parts)
    }
}
