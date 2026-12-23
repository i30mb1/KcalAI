package n7.kcalai.feature.scanner

/*
 * Что окно съёмки показывает и куда отдаёт код — общим кодом, без Compose:
 * окно одно на обе платформы, и проверяется это тестами, а не глазами на двух телефонах.
 */

/**
 * Что стоит внизу окна.
 *
 * Карточка — когда она есть. Иначе ввод цифр: по кнопке или когда камеры нет.
 * Отказ в камере — не тупик, а вторая дверь, но пока человек не ответил на запрос,
 * показывать «доступа нет» рано.
 */
internal fun scanBottom(card: ScanState?, typingCode: Boolean, answered: Boolean, granted: Boolean, searching: Boolean): Bottom =
    when {
        card != null -> Bottom.Card(card)
        typingCode || (answered && !granted) -> Bottom.Code(searching)
        else -> Bottom.Hint(searching)
    }

/**
 * Подсказка над кнопкой «кода нет».
 *
 * @param paused камеру забрала система, см. [ScanCamera.paused]
 */
internal fun scanHint(searching: Boolean, answered: Boolean, paused: Boolean = false): String = when {
    searching -> "Ищу товар…"
    paused -> PAUSED_HINT
    !answered -> "Жду доступа к камере…"
    else -> "Наведи на штрих-код"
}

/** iPad не даёт камеру, пока рядом открыто другое приложение: звать «наведи» на погасшую картинку — обман. */
internal const val PAUSED_HINT = "Рядом с другим приложением камера не работает — открой меня на весь экран"

/** Что стоит в верхней строке рядом с крестиком. */
internal enum class TopAction { ZOOM, TYPE_CODE, ALLOW_CAMERA }

/**
 * Действие верхней строки.
 *
 * Отказ в камере — не приговор: отказывают и по ошибке, и «потом разберусь». Пока
 * камеры нет, дорога к ней стоит здесь на обоих шагах — без неё вернуть камеру можно
 * было только через настройки телефона, о чём окно молчало.
 *
 * @param label шаг этикетки; иначе — шаг кода
 */
internal fun topAction(label: Boolean, granted: Boolean, answered: Boolean, typingCode: Boolean): TopAction? = when {
    !granted -> TopAction.ALLOW_CAMERA.takeIf { answered }
    label -> TopAction.ZOOM
    // Ручной ввод рядом с крестиком, а не вместо камеры: смазанный код
    // на мятой пачке не читается никогда, и цифры под ним — рабочий путь.
    !typingCode -> TopAction.TYPE_CODE
    else -> null
}

/**
 * Куда идёт код.
 *
 * На шаге кода он уходит наружу один раз: камера читает его десятки раз подряд,
 * а набранный руками и пойманный камерой в ту же секунду — это всё ещё один товар.
 * Пока товар ищется, код с камеры никуда не идёт. В карточке он встаёт в её поле.
 *
 * Зовётся только с главного потока — так камера обеих платформ отдаёт коды.
 */
internal class BarcodeRouter(private val onScanned: (String) -> Unit) {

    private var delivered = false

    /** Код набран руками. */
    fun submit(code: String) {
        if (delivered) return
        delivered = true
        onScanned(code)
    }

    /** Код пойман камерой. */
    fun route(step: ScanStep, card: ScanState?, code: String) {
        when (step) {
            ScanStep.Barcode -> submit(code)
            is ScanStep.Searching -> Unit
            is ScanStep.NewProduct -> card?.onBarcode(code)
        }
    }
}
