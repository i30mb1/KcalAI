package n7.kcalai.nearby

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Адрес еды, отправленной ссылкой. Приложение открывает его само (App Link, Universal Link), а у кого
 * приложения нет — страничка на сайте показывает еду и ведёт в магазин.
 */
const val OFFER_LINK = "https://i30mb1.github.io/kcalai/e#"

private const val OFFER_PAGE = "https://i30mb1.github.io/kcalai/e"

@OptIn(ExperimentalEncodingApi::class)
private val urlBase64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

/**
 * Еда — ссылкой. Пакет тот же, что по сети, в base64url после `#`: фрагмент браузер на сайт не отправляет,
 * так что сервер не нужен и о еде ничего не узнаёт, а знаки base64url мессенджеры не режут.
 */
@OptIn(ExperimentalEncodingApi::class)
fun offerLink(packet: OfferPacket): String = OFFER_LINK + urlBase64.encode(encodeOffer(packet).encodeToByteArray())

/** Ссылка -> еда; `null` — ссылка не наша или внутри не пакет. Проверки те же, что у пакета из сети. */
@OptIn(ExperimentalEncodingApi::class)
fun parseOfferLink(url: String): OfferPacket? {
    val page = url.substringBefore('#').removeSuffix("/")
    if (page != OFFER_PAGE || '#' !in url) return null
    val body = try {
        urlBase64.decode(url.substringAfter('#')).decodeToString()
    } catch (broken: IllegalArgumentException) {
        return null
    }
    return parseOffer(body)
}
