package n7.kcalai.remote

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import n7.kcalai.repositories.RemoteProduct
import n7.kcalai.repositories.RemoteProductSource

/**
 * Источники по порядку: первый по списку, кто ответил с КБЖУ, выигрывает.
 *
 * Спрашиваются все разом, а ответы разбираются по порядку списка. По очереди
 * ожидание складывалось: лежащий сервер держал скан, пока не истечёт его таймаут,
 * и только потом шёл запрос в OFF. Теперь промах стоит столько, сколько самый
 * медленный источник, а не все вместе. Быстрый ответ дальнего источника первого
 * не обгоняет: он ждёт, пока выскажутся стоящие выше. Как только порядок решил,
 * оставшиеся запросы отменяются.
 *
 * Ответ с одним названием цепочку не останавливает: следующий источник может знать
 * и числа. Он возвращается, только если чисел не нашлось нигде.
 *
 * Порядок задаётся снаружи и на деле означает «свой сервер, затем Open Food Facts,
 * затем каталог ВкусВилла». Свой первым не из вежливости: там лежат российские товары,
 * заведённые людьми вручную, а в OFF их нет и не появится. Заодно ответ оттуда мы вправе
 * распространять дальше, а ответы OFF и ВкусВилла — нет.
 *
 * Пустой список — рабочее состояние, а не вырожденное: так выглядит приложение
 * без настроенного сервера и с выключенной сетью.
 */
class ChainedProductSource(
    private val sources: List<RemoteProductSource>,
) : RemoteProductSource {

    override suspend fun fetch(gtin: String): RemoteProduct? = coroutineScope {
        val answers = sources.map { source -> async { source.fetch(gtin) } }
        var named: RemoteProduct? = null
        for (answer in answers) {
            val product = answer.await() ?: continue
            if (product.nutriments != null) {
                answers.forEach { it.cancel() }
                return@coroutineScope product
            }
            if (named == null) named = product
        }
        named
    }
}
