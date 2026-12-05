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
 * у всех своя: узкий телефон, крупный шрифт, раскрытый складной. Сокращает по шагам [shorterNames], но не
 * короче двух слов: дальше это уже другая еда, и лучше многоточие. Своё имя и свой продукт человек назвал
 * сам — их не режем.
 *
 * @param shortName своё короткое имя продукта; пустое — его нет
 * @param foodRef ссылка записи на продукт ([serialize])
 */
fun nameVariants(displayName: String, shortName: String?, foodRef: String?): List<String> {
    shortName?.trim()?.takeIf { it.isNotEmpty() }?.let { return listOf(it) }
    if (parseFoodRef(foodRef) is FoodRef.User) return listOf(displayName)
    val full = displayName.trim().replace(SPACES, " ")
    return (listOf(full) + shorterNames(full).filter { it.count { c -> c == ' ' } >= 1 }).distinct()
}

/** Название длиннее строки ленты — при заведении продукта спрашивается короткое имя; у короткого поля нет. */
fun needsShortName(name: String): Boolean = name.trim().length > SHORT_NAME_MAX

/**
 * Подсказка в поле короткого имени — смелее [shortNameOf]: её видит человек и поправит, если не так.
 * Первый из шагов [shorterNames], что влез в строку ленты.
 *
 * @return `null` — название и так влезает
 */
fun suggestShortName(full: String): String? {
    if (!needsShortName(full)) return null
    return shorterNames(full).firstOrNull { it.length <= SHORT_NAME_MAX }
}

/**
 * Шаги сокращения названия, каждый короче прежнего. По ним еду должно быть всё ещё видно, поэтому режется
 * сначала то, что о ней не говорит:
 * 1. упаковочный шум (вес, ГОСТ, кавычки), регистр как в предложении — «Каждое Слово С Большой» и ЗАГЛАВНЫЕ;
 * 2. связка перед вкусом: «с начинкой «Дубайский шоколад»» — остаётся сам вкус;
 * 3. технические слова: пастеризованное, быстрозамороженная, нарезанный, в упаковке;
 * 4. хвосты с предлога, запятой или скобки — по одному с конца: «Пенне с копчёной курицей и грибами» теряет
 *    сначала «и грибами», а не всё после «с»; название в кавычках уходит целиком, а не половиной;
 * 5. последние слова самого начала — без висящего прилагательного («Соус терияки пониженной»).
 * Жирность («3,2%») не режется: по ней молоко и отличают.
 */
private fun shorterNames(full: String): List<String> {
    val steps = mutableListOf<String>()
    var units = parts(full)
    fun step() {
        units = units.filter { it.words.isNotEmpty() }
        // В ленте имя с большой, как бы ни было набрано на упаковке.
        steps += units.joined().replaceFirstChar(Char::uppercaseChar)
    }
    step()
    units = withoutFlavourLinks(units); step()
    units = units.map { it.copy(words = it.words.withoutNoise()) }; step()
    while (true) {
        val last = units.indexOfLast { it.kind != Kind.HEAD && it.kind != Kind.PERCENT }
        if (last < 0) break
        units = units.filterIndexed { index, _ -> index != last }
        step()
    }
    while (true) {
        val head = units.firstOrNull() ?: break
        if (head.words.size < 2) break
        var words = head.words.dropLast(1)
        while (words.size >= 2 && words.last().lowercase().let { OBLIQUE.matches(it) || it in LINKS || it == "не" }) words = words.dropLast(1)
        units = listOf(head.copy(words = words)) + units.drop(1)
        step()
    }
    return steps.filter(String::isNotBlank).distinct()
}

/** Куски через пробел; хвост, начатый запятой, — через запятую, как было. */
private fun List<Part>.joined(): String = buildString {
    this@joined.forEachIndexed { index, part ->
        if (index > 0) append(if (part.afterComma) ", " else " ")
        append(part.text)
    }
}

private enum class Kind { HEAD, PHRASE, QUOTE, PAREN, PERCENT }

/** Кусок названия: начало, хвост с предлога или запятой, название в кавычках или скобках, жирность. */
private data class Part(val kind: Kind, val words: List<String>, val afterComma: Boolean = false) {
    val text: String get() = words.joinToString(" ").let { if (kind == Kind.PAREN) "($it)" else it }
}

/** Название по кускам — после упаковочного шума и с регистром как в предложении. */
private fun parts(full: String): List<Part> {
    val clean = full.trim().replace(SPACES, " ")
        .replace(PACK) { it.groupValues[1] + " " }
        .replace(STAMP) { it.groupValues[1] + " " }
        .replace(PERCENT_SPACE, "$1%")
        .replace(SPACES, " ")
    val parts = mutableListOf<Part>()
    var current = mutableListOf<String>()
    var kind = Kind.HEAD
    var comma = false
    fun close(next: Kind, nextAfterComma: Boolean = false) {
        if (current.isNotEmpty()) {
            parts += Part(if (parts.isEmpty() && kind != Kind.PERCENT) Kind.HEAD else kind, current, comma && parts.isNotEmpty())
            comma = false
        }
        current = mutableListOf()
        kind = next
        comma = comma || nextAfterComma
    }
    var i = 0
    while (i < clean.length) {
        val c = clean[i]
        when {
            c == ' ' -> i++
            (c == ',' || c == ';') && !(clean.getOrNull(i - 1)?.isDigit() == true && clean.getOrNull(i + 1)?.isDigit() == true) -> {
                close(Kind.PHRASE, nextAfterComma = true); i++
            }
            c in OPENERS -> {
                val close = clean.indexOfAny(CLOSERS[c]!!, i + 1).let { if (it < 0) clean.length else it }
                val inner = clean.substring(i + 1, close).trim(' ', ',')
                close(if (c == '(') Kind.PAREN else Kind.QUOTE)
                if (inner.isNotEmpty()) { current.addAll(inner.split(' ').filter(String::isNotBlank)); close(Kind.PHRASE) }
                i = close + 1
            }
            else -> {
                var end = i
                while (end < clean.length && clean[end] != ' ' && clean[end] !in OPENERS &&
                    !((clean[end] == ',' || clean[end] == ';') && !(clean.getOrNull(end - 1)?.isDigit() == true && clean.getOrNull(end + 1)?.isDigit() == true))
                ) end++
                val word = clean.substring(i, end).trim('-', '–', '—', '/')
                i = end
                if (word.isEmpty()) continue
                when {
                    PERCENT.matches(word) -> { close(Kind.PERCENT); current += word; close(Kind.PHRASE) }
                    word.lowercase() in LINKS && current.isNotEmpty() -> { close(Kind.PHRASE); current += word }
                    kind != Kind.HEAD && kind != Kind.PHRASE -> { close(Kind.PHRASE); current += word }
                    else -> current += word
                }
            }
        }
    }
    close(Kind.PHRASE)
    return sentenceCase(parts)
}

/**
 * «Каждое Слово С Большой» и ЗАГЛАВНЫЕ — как в предложении; название в кавычках — с большой. Одно слово
 * заглавными посреди обычных («Хлеб чёрный ПОКРОВСКИЙ») — тоже с большой; короткое («UHT») — аббревиатура.
 */
private fun sentenceCase(parts: List<Part>): List<Part> {
    val words = parts.flatMap { it.words }
    // Кричит, когда заглавными большая часть слов: «ХЛЕБ «НАРОЧАНСКИЙ» КЛАССИЧЕСКИЙ нарезанный».
    val capsWords = words.filter { word -> word.count(Char::isLetter) > 3 && word.none(Char::isLowerCase) }.toSet()
    val shouting = words.size >= 2 && words.count { it in capsWords } * 2 > words.size
    // Предлог бывает и маленьким: «Шоколад Молочный с Начинкой».
    val titled = words.size >= 3 &&
        words.all { word -> word in LINKS || word.firstOrNull()?.let { !it.isLetter() || it.isUpperCase() } ?: true }
    var first = true
    return parts.map { part ->
        part.copy(words = part.words.mapIndexed { index, word ->
            val capital = first || (part.kind == Kind.QUOTE && index == 0)
            first = false
            when {
                isLoud(word) || (shouting && word in capsWords) -> if (capital || !shouting) word.capitalized() else word.lowercase()
                !shouting && !titled -> word
                // Аббревиатура («UHT», «L-Карнитин») остаётся как есть.
                word.count(Char::isUpperCase) > 1 -> word
                capital -> word.lowercase().replaceFirstChar(Char::uppercaseChar)
                else -> word.lowercase()
            }
        })
    }
}

private fun isLoud(word: String): Boolean = word.count(Char::isLetter) > 4 && word.none(Char::isLowerCase)

private fun String.capitalized(): String = lowercase().replaceFirstChar(Char::uppercaseChar)

/** «С начинкой», «со вкусом» прямо перед названием в кавычках и «вкус» перед вкусом — связка, без неё вкус и так ясен. */
private fun withoutFlavourLinks(parts: List<Part>): List<Part> =
    parts.filterIndexed { index, part ->
        !(part.kind == Kind.PHRASE && parts.getOrNull(index + 1)?.kind == Kind.QUOTE && FLAVOUR_LINK.matches(part.text.lowercase()))
    }.map { part ->
        // «Вкус карамель» — сам вкус и так ясен.
        if (part.kind == Kind.PHRASE && part.words.size > 1 && part.words.first().lowercase() == "вкус") part.copy(words = part.words.drop(1)) else part
    }

private fun List<String>.withoutNoise(): List<String> {
    val text = joinToString(" ").replace(NOISE, " ").replace(SPACES, " ").trim()
    return if (text.isEmpty()) emptyList() else text.split(' ')
}

private const val CYR = "А-Яа-яЁё"

/** Слова, с которых начинается уточнение: хвост, который можно отрезать. */
private val LINKS = setOf("со", "с", "и", "в", "во", "для", "без", "на", "из", "вкус", "with", "and", "in", "for", "of")

private val OPENERS = setOf('«', '"', '“', '„', '(')
private val CLOSERS = mapOf('«' to charArrayOf('»'), '"' to charArrayOf('"'), '“' to charArrayOf('”', '“'), '„' to charArrayOf('“', '”'), '(' to charArrayOf(')'))

private val PERCENT = Regex("\\d+(?:[.,]\\d+)?%")
private val PERCENT_SPACE = Regex("(\\d)\\s+%")

/** Прилагательное не в именительном — без своего слова висит: «пониженной», «копчёных». */
private val OBLIQUE = Regex("[$CYR]+(?:ой|ей|ого|его|ых|их|ым|им|ыми|ими)")

private val FLAVOUR_LINK = Regex("(?:со?\\s+)?(?:[$CYR-]+\\s+)?(?:вкусом|ароматом|начинкой|наполнителем|вкус)")

/** Технические слова: о том, как товар сделан и упакован, а не что это за еда. */
private val NOISE = Regex(
    "(?<![$CYR])(?:" + listOf(
        "ультрапастеризованн", "пастеризованн", "стерилизованн", "быстрозамороженн", "замороженн", "охлажд[её]нн",
        "нарезанн", "нарезн", "консервированн", "неглазированн", "ароматизированн", "классическ", "традиционн", "отборн",
    ).joinToString("|") { "$it[$CYR]*" } +
        "|нарезка|в нарезке|в упаковке|высш[$CYR]* сорт[$CYR]*|перв[$CYR]* сорт[$CYR]*|категории [А-ЯA-Z]|с массовой долей жира" +
        ")(?![$CYR])",
    RegexOption.IGNORE_CASE,
)

/** Что в поле короткого имени: вписанное человеком, а пока не трогали ([typed] `null`) — предложенное. */
fun shortNameShown(name: String, typed: String?): String = typed ?: suggestShortName(name).orEmpty()

/** Короткое имя к сохранению; `null` — поля нет или оно пустое: в ленте будет полное название. */
fun shortNameToSave(name: String, typed: String?): String? =
    shortNameShown(name, typed).trim().takeIf { needsShortName(name) && it.isNotEmpty() }
