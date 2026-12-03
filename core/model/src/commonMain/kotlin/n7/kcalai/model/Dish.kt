package n7.kcalai.model

/**
 * Составляющая своего блюда: снимок продукта, как он был записан, и его вес в блюде.
 *
 * @param removed убран из этой записи блюда: в итог не идёт, вес хранится — чтобы вернуть
 */
data class DishPart(val name: String, val grams: Int, val nutriments: Nutriments, val removed: Boolean = false)

/**
 * Своё блюдо — набор, сохранённый под одним названием («Гречка с курицей»).
 *
 * Для дневника это обычный свой продукт: КБЖУ на 100 г из состава, порция — общий вес.
 * Состав хранится, чтобы его было видно и можно было поправить.
 */
data class Dish(val id: Long, val name: String, val parts: List<DishPart>, val foil: Foil = Foil.BAND) {

    /** Вес всего блюда — его порция. */
    val grams: Int get() = parts.filterNot { it.removed }.sumOf { it.grams }

    /** КБЖУ на 100 г — среднее составляющих по весу. */
    val nutriments: Nutriments get() = mix(parts)
}

/**
 * КБЖУ на 100 г смеси, без убранного. Клетчатка считается по тем составляющим, у которых она известна;
 * не известна ни у одной — неизвестна и у смеси, а не ноль.
 */
fun mix(all: List<DishPart>): Nutriments {
    val parts = all.filterNot { it.removed }
    val total = parts.sumOf { it.grams }.toLong()
    if (total <= 0) return Nutriments(0, 0, 0, 0)
    fun avg(value: (Nutriments) -> Int?): Int =
        ((parts.sumOf { (value(it.nutriments) ?: 0).toLong() * it.grams } + total / 2) / total).toInt()
    return Nutriments(
        kcal100 = avg { it.kcal100 },
        prot100 = avg { it.prot100 },
        fat100 = avg { it.fat100 },
        carb100 = avg { it.carb100 },
        fiber100 = if (parts.any { it.nutriments.fiber100 != null }) avg { it.fiber100 } else null,
    )
}
