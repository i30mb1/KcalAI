package n7.kcalai.model

/** Форма слова по числу: 1 продукт, 2 продукта, 5 продуктов; 11–14 — всегда «много». */
fun plural(count: Int, one: String, few: String, many: String): String {
    val tens = count % 100
    if (tens in 11..14) return many
    return when (count % 10) {
        1 -> one
        2, 3, 4 -> few
        else -> many
    }
}
