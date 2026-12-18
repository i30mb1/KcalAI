package n7.kcalai.resolver

import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodCandidate
import n7.kcalai.personal.PersonalContext
import n7.kcalai.personal.Personalization
import n7.kcalai.repositories.FoodRepository

/** Разобранный перечень: что нашлось и что нет — словами человека. */
class FoodList(val items: List<ResolvedItem>, val unknown: List<String>)

/**
 * Свободный текст -> позиции с граммами.
 *
 * Цифры КБЖУ берутся из локальной базы и никогда не выдумываются — резолвер
 * отвечает только на «что это» и «сколько грамм».
 *
 * Два вопроса, и они разные:
 *
 * - [suggest] — одно блюдо, несколько вариантов «что это». Так человек вводит
 *   руками: пишет «гречка 200» и выбирает из предложенного.
 * - [suggestList] — несколько блюд одной строкой («гречка 200, курица 150»),
 *   по одному варианту на каждое.
 */
class TextFoodResolver(
    private val foods: FoodRepository,
    /**
     * Персонализация. `null` — обезличенный режим: та же выдача и те же табличные
     * порции для всех. Это рабочее состояние, а не заглушка: пока человек ничего
     * не подтвердил, персонализировать нечем.
     */
    private val personalization: Personalization? = null,
) {

    /**
     * Одно блюдо -> до [limit] вариантов того, чем оно может быть.
     *
     * Количество разбирается один раз, а вот граммы считаются для каждого варианта
     * свои: «2 шт» для яйца это 120 г, а для банана 240 г. Одну цифру на всех
     * подставить нельзя.
     *
     * Вся строка считается одним блюдом — перечень разбирает [suggestList].
     */
    suspend fun suggest(
        text: String,
        context: PersonalContext? = null,
        limit: Int = SUGGESTION_LIMIT,
    ): List<ResolvedItem> {
        if (text.isBlank()) return emptyList()
        val segment = parseSegment(text) ?: return emptyList()

        val found = foods.search(segment.name, limit)
        // Ранжирование меняет порядок, но не состав: выбросив кандидата, модель
        // лишила бы человека возможности себя поправить.
        val ranked = if (context == null || personalization == null) {
            found
        } else {
            personalization.rerank(found, context)
        }

        return ranked.map { candidate -> segment.toResolved(candidate) }
    }

    /**
     * Несколько блюд одной строкой: по лучшему варианту на каждое. `null` — это одно блюдо (или из
     * перечня не нашлось ничего), и строкой занимается [suggest].
     */
    suspend fun suggestList(text: String, context: PersonalContext? = null): FoodList? {
        val parts = listParts(text) ?: return null
        val found = mutableListOf<ResolvedItem>()
        val unknown = mutableListOf<String>()
        for (part in parts) {
            val best = suggest(part.raw, context).firstOrNull()
            if (best == null) unknown += part.raw else found += best
        }
        return if (found.isEmpty()) null else FoodList(found, unknown)
    }

    /**
     * Продукт уже опознан — по коду или с этикетки, — осталось «сколько грамм»: тот же вес, что у поиска.
     *
     * Порция продукта и личная — не догадка: они из справочника или названы человеком. Вес прошлой записи
     * и сотня грамм на их месте — догадка, и это помечается честно: в дневнике могла осесть та же сотня.
     */
    suspend fun resolve(candidate: FoodCandidate, source: EntrySource): ResolvedItem {
        val portion = candidate.portionG(personalUnits(candidate))
        return ResolvedItem(
            sourceText = candidate.displayName,
            candidate = candidate,
            grams = Quantity.None.toGrams(emptyMap(), portion, lastGrams(candidate, portion)).value,
            confidence = 1f,
            source = source,
            gramsGuessed = portion == null,
        )
    }

    /**
     * Личные граммовки ложатся поверх табличных.
     *
     * Общая таблица знает, сколько весит горсть орехов, — в среднем. Но «тарелка супа»
     * у разных людей отличается вдвое, и подтверждённая человеком цифра всегда
     * достовернее средней по миру.
     */
    private suspend fun ParsedSegment.toResolved(candidate: FoodCandidate): ResolvedItem {
        val personal = personalUnits(candidate)
        val portion = candidate.portionG(personal)
        val grams = quantity.toGrams(
            units = foods.portionUnits(candidate.ref) + personal,
            defaultPortionG = portion,
            lastG = lastGrams(candidate, portion),
        )
        return ResolvedItem(
            sourceText = raw,
            candidate = candidate,
            grams = grams.value,
            confidence = confidenceOf(candidate, quantity),
            source = EntrySource.TEXT,
            gramsGuessed = grams.guessed,
            portionUnit = grams.unit,
            portionCount = grams.count,
        )
    }

    private suspend fun personalUnits(candidate: FoodCandidate): Map<String, Int> =
        personalization?.portionUnits(candidate).orEmpty()

    /** Порция, когда вес не назван: личная, а нет её — справочная. `null` — не знаем никакой. */
    private fun FoodCandidate.portionG(personal: Map<String, Int>): Int? =
        personal[Units.PORTION] ?: servingG?.takeIf { it > 0 }

    /** Вес прошлой записи нужен, только когда порции не знаем. */
    private suspend fun lastGrams(candidate: FoodCandidate, portion: Int?): Int? =
        if (portion == null) personalization?.lastGrams(candidate.ref) else null

    private companion object {
        const val SUGGESTION_LIMIT = 6
    }
}

/**
 * Насколько можно доверять разбору.
 *
 * Два независимых источника сомнения: опознан ли продукт (совпал алиас целиком
 * или только отдельные слова) и назван ли вес.
 */
private fun confidenceOf(candidate: FoodCandidate, quantity: Quantity): Float {
    val nameScore = if (candidate.exactMatch) 1f else 0.7f
    val quantityScore = when (quantity) {
        is Quantity.Weight, is Quantity.Units -> 1f
        is Quantity.Bare -> 0.85f
        is Quantity.Vague -> 0.75f
        Quantity.None -> 0.7f
    }
    return nameScore * quantityScore
}
