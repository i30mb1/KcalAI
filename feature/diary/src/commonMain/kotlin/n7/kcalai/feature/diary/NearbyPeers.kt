package n7.kcalai.feature.diary

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Duration.Companion.minutes
import n7.kcalai.nearby.NearbyDiscovery
import n7.kcalai.nearby.OfferAnswer
import n7.kcalai.nearby.OfferPacket

/**
 * Человек рядом глазами экрана.
 *
 * Имя объявлено его телефоном и ничем не подтверждено — подпись, а не удостоверение.
 *
 * @param id чем его звать при отправке; экран про адрес и порт не знает
 */
data class NearbyPerson(val id: String, val name: String)

/**
 * Телефоны рядом — для экрана.
 *
 * Интерфейс здесь, а реализация в платформенном модуле: mDNS и сокеты — такая же
 * деталь сборки приложения, как WorkManager, и в модуле экрана им делать нечего.
 * `null` вместо реализации — фича выключена, соседей не бывает. Образец — [DiaryOutbox].
 */
interface NearbyPeers {

    /**
     * Приёмник и объявление себя — пока подписаны: без них до человека не достучаться. Дёшево: соседей
     * не ищет, Wi-Fi на приёме мультикаста не держит. Отзывается, когда поднялся.
     */
    fun serve(): Flow<Unit> = flowOf(Unit)

    /**
     * Человек вернулся в дневник: пока его не было, система могла закрыть приёмник и снять объявление.
     * Что пропало — поднимаем заново, что живо — не трогаем.
     */
    fun returned() = Unit

    /**
     * Кто рядом. Поиск идёт, пока подписаны, — только пока открыт ряд «кому»: он держит Wi-Fi на приёме
     * мультикаста и ест батарею.
     */
    fun look(): Flow<List<NearbyPerson>>

    /**
     * Адрес страницы дневника для браузера в той же сети — на том же сервере, что
     * принимает соседей. `null` — сервер не поднят или телефон не в Wi-Fi.
     */
    fun address(): Flow<String?> = flowOf(null)

    /** Можно ли слать в домашнюю сеть — без этого ни страница, ни сосед не получат ответа. См. [NearbyDiscovery.localNetworkAllowed]. */
    fun networkAllowed(): Boolean = true

    /** @return приняли ли. `false` — не ушло: сосед молчит или отказал. */
    suspend fun send(id: String, packet: OfferPacket): Boolean

    /** Что решили о присланной еде — её отправителю. @return узнал ли он */
    suspend fun answer(id: String, answer: OfferAnswer): Boolean = false
}

/**
 * Ряд «кому» над строкой ввода — после тапа «поделиться».
 *
 * @param looking поиск ещё идёт; погас — кто нашёлся, тот и есть
 */
data class ShareRow(val people: List<NearbyPerson>, val looking: Boolean)

/**
 * Сколько искать соседей, пока открыт ряд «кому». Не пару секунд, а минуту: позвал друга «открой приложение» —
 * он успеет. Дольше не держим: поиск держит радио, а ряд закрыли — гаснет и раньше.
 */
val SHARE_LOOK = 1.minutes

/** Кому уходит набранное вместо записи себе. */
sealed interface ShareTarget {
    /** Соседу рядом — напрямую по домашней сети. */
    data class Person(val person: NearbyPerson) : ShareTarget

    /** Ссылкой через системное «Поделиться» — тем, кто не рядом. */
    data object Link : ShareTarget
}
