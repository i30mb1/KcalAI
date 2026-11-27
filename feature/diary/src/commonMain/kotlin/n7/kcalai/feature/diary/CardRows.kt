package n7.kcalai.feature.diary

/**
 * Раскладка карточек раскрытого блюда — в один ряд под плашкой.
 *
 * Влезают — каждая своей ширины. Не влезают — ужимаются длинные (их название обрезается многоточием), а
 * короткие остаются целыми. Даже узкими, не уже [min], в ряд не помещаются — карточки идут в несколько
 * рядов поровну: нечитаемая полоска хуже второго ряда.
 *
 * @param natural ширина каждой карточки целиком
 * @param room ширина ряда
 * @return ряды ширин карточек по порядку
 */
internal fun cardRows(natural: List<Int>, room: Int, gap: Int, min: Int): List<List<Int>> {
    if (natural.isEmpty()) return emptyList()
    // Короткая карточка уже порога и так — на неё уходит её ширина, а не порог.
    fun fits(row: List<Int>) = row.sumOf { minOf(it, min) } + gap * (row.size - 1) <= room
    var rows = 1
    while (rows < natural.size) {
        val inRow = (natural.size + rows - 1) / rows
        if (natural.chunked(inRow).all(::fits)) break
        rows++
    }
    val inRow = (natural.size + rows - 1) / rows
    return natural.chunked(inRow).map { fit(it, room, gap) }
}

/** Ряд в ширину [room]: короткие целиком, остальным — поровну то, что осталось. */
private fun fit(row: List<Int>, room: Int, gap: Int): List<Int> {
    var budget = room - gap * (row.size - 1)
    if (row.sum() <= budget) return row
    val widths = IntArray(row.size)
    var left = row.indices.sortedBy { row[it] }
    while (left.isNotEmpty()) {
        val share = budget / left.size
        val small = left.takeWhile { row[it] <= share }
        if (small.isEmpty()) {
            left.forEach { widths[it] = share }
            break
        }
        small.forEach {
            widths[it] = row[it]
            budget -= row[it]
        }
        left = left.drop(small.size)
    }
    return widths.toList()
}
