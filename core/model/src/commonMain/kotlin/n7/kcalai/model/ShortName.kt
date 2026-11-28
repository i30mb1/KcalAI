package n7.kcalai.model

/** Сколько знаков название занимает в чипсе ленты одной строкой. Длиннее — ищем, что сократить. */
const val SHORT_NAME_MAX = 28

private const val LETTERS = "A-Za-zА-Яа-яЁё"

/** Вес или объём упаковки: «870 г», «0,95 л», «200мл», «4х100 г», у товаров Open Food Facts — «350g». Число без единицы — часть названия. */
private val PACK = Regex(
    "(^|[^${LETTERS}0-9])((?:\\d+\\s*[xх×*]\\s*)?\\d+(?:[.,]\\d+)?\\s*(?:кг|гр|г|мл|л|шт|kg|gr|g|ml|l|pcs)\\.?)(?=$|[^$LETTERS])",
    RegexOption.IGNORE_CASE,
)

/** Стандарт с номером: «ГОСТ 31688-2012», «ТУ 10.51.40-001». */
private val STAMP = Regex("(^|[^$LETTERS])(?:ГОСТ|ТУ)(?:\\s*[0-9][0-9.\\-–/ ]*)?(?=$|[^$LETTERS])")

private val QUOTES = Regex("[«»\"“”„]")
private val SPACES = Regex("\\s+")
private val SPACE_BEFORE_MARK = Regex("\\s+([,;])")
private val DANGLING_MARK = Regex("[,;](?=\\s*[,;]|\\s*$)")

/**
 * Короткое имя для ленты из длинного названия товара; `null` — сокращать нечего или не нужно.
 *
 * Убирается только упаковочный шум: вес и объём упаковки, кавычки, ГОСТ и ТУ. Слова о самой еде
 * («жареный», вкус), жирность и бренд остаются: человек записал «кешью жареный» — в ленте должно
 * быть оно, а не «кешью». Лучше не сократить, чем сократить неправильно.
 */
fun shortNameOf(full: String): String? {
    val clean = full.trim().replace(SPACES, " ")
    if (clean.length <= SHORT_NAME_MAX) return null
    val short = clean
        .replace(PACK) { it.groupValues[1] + " " }
        .replace(STAMP) { it.groupValues[1] + " " }
        .replace(QUOTES, "")
        .replace(SPACES, " ")
        .replace(SPACE_BEFORE_MARK, "$1")
        .replace(DANGLING_MARK, "")
        .trim()
        .trim(',', ';', '-', '–', '—', '/', ' ')
    return short.takeIf { it.isNotBlank() && it != clean }
}

/**
 * Как запись звать в ленте: имя, данное человеком, — как есть; иначе название, сокращённое по [shortNameOf];
 * свой продукт человек назвал сам — его название не режем.
 *
 * @param shortName своё короткое имя продукта; пустое — его нет
 * @param foodRef ссылка записи на продукт ([serialize])
 */
fun feedName(displayName: String, shortName: String?, foodRef: String?): String {
    shortName?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
    if (parseFoodRef(foodRef) is FoodRef.User) return displayName
    return shortNameOf(displayName) ?: displayName
}

/** Название длиннее строки ленты — при заведении продукта спрашивается короткое имя; у короткого поля нет. */
fun needsShortName(name: String): Boolean = name.trim().length > SHORT_NAME_MAX

/** Что в поле короткого имени: вписанное человеком, а пока не трогали ([typed] `null`) — предложенное. */
fun shortNameShown(name: String, typed: String?): String = typed ?: shortNameOf(name).orEmpty()

/** Короткое имя к сохранению; `null` — поля нет или оно пустое: в ленте будет полное название. */
fun shortNameToSave(name: String, typed: String?): String? =
    shortNameShown(name, typed).trim().takeIf { needsShortName(name) && it.isNotEmpty() }
