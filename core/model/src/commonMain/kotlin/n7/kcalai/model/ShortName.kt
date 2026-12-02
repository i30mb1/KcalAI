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

/**
 * Варианты названия для одной строки ленты — от полного к короткому. Экран берёт первый, что влез, — ширина
 * у всех своя: узкий телефон, крупный шрифт, раскрытый складной. Сначала уходит упаковочный шум, потом хвост
 * с предлога («со вкусом…»), потом последние слова — но не короче двух: дальше это уже другая еда, и лучше
 * многоточие. Своё имя и свой продукт человек назвал сам — их не режем.
 *
 * @param shortName своё короткое имя продукта; пустое — его нет
 * @param foodRef ссылка записи на продукт ([serialize])
 */
fun nameVariants(displayName: String, shortName: String?, foodRef: String?): List<String> {
    shortName?.trim()?.takeIf { it.isNotEmpty() }?.let { return listOf(it) }
    if (parseFoodRef(foodRef) is FoodRef.User) return listOf(displayName)
    val full = displayName.trim().replace(SPACES, " ")
    val variants = mutableListOf(full)
    var name = (shortNameOf(full) ?: full).also(variants::add).let(::sentenceCase).also(variants::add)
    TAIL.find(name)?.let { name = name.substring(0, it.range.first).tidy(); variants += name }
    while (name.count { it == ' ' } >= 2) {
        name = name.substringBeforeLast(' ').tidy()
        variants += name
    }
    return variants.filter(String::isNotBlank).distinct()
}

/** Название длиннее строки ленты — при заведении продукта спрашивается короткое имя; у короткого поля нет. */
fun needsShortName(name: String): Boolean = name.trim().length > SHORT_NAME_MAX

/**
 * Подсказка в поле короткого имени — смелее [shortNameOf]: её видит человек и поправит, если не так.
 *
 * Сначала уходит упаковочный шум. Не влезло в строку — остаётся само блюдо: всё с первого предлога
 * или союза («со вкусом липы и мелиссы», «с сахаром») отрезается; не влезло и так — последние слова.
 * «Каждое Слово С Большой», как пишут на упаковках, становится обычным предложением.
 *
 * @return `null` — название и так влезает
 */
fun suggestShortName(full: String): String? {
    if (!needsShortName(full)) return null
    var name = (shortNameOf(full) ?: full.trim().replace(SPACES, " ")).let(::sentenceCase)
    if (name.length > SHORT_NAME_MAX) TAIL.find(name)?.let { name = name.substring(0, it.range.first).tidy() }
    while (name.length > SHORT_NAME_MAX) name = name.substringBeforeLast(' ', "").tidy()
    return name.takeIf { it.isNotBlank() }
}

private fun String.tidy(): String = trim().trim(',', ';', '-', '–', '—', '/', ' ')

/** Где начинается хвост названия: предлог или союз перед уточнением, или запятая. */
private val TAIL = Regex("(?:\\s+(?:со|с|и|в|во|для|без|на|with|and|in|for)\\s|,\\s+)", RegexOption.IGNORE_CASE)

/** «Коктейль Со Вкусом Липы» -> «Коктейль со вкусом липы»; обычный регистр не трогается. */
private fun sentenceCase(name: String): String {
    val words = name.split(' ')
    val titled = words.size >= 3 && words.all { word -> word.firstOrNull()?.let { !it.isLetter() || it.isUpperCase() } ?: true }
    if (!titled) return name
    return words.mapIndexed { index, word ->
        // Аббревиатура («ГОСТ», «UHT») остаётся заглавной.
        if (index == 0 || word.count(Char::isUpperCase) > 1) word else word.lowercase()
    }.joinToString(" ")
}

/** Что в поле короткого имени: вписанное человеком, а пока не трогали ([typed] `null`) — предложенное. */
fun shortNameShown(name: String, typed: String?): String = typed ?: suggestShortName(name).orEmpty()

/** Короткое имя к сохранению; `null` — поля нет или оно пустое: в ленте будет полное название. */
fun shortNameToSave(name: String, typed: String?): String? =
    shortNameShown(name, typed).trim().takeIf { needsShortName(name) && it.isNotEmpty() }
