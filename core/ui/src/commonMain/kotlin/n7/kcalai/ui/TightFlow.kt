package n7.kcalai.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/** Как чипсы ложатся по строкам: заполнили строку — перенос. Возвращает номера чипсов каждой строки. */
fun flowRows(widths: List<Int>, gap: Int, max: Int): List<IntRange> {
    val rows = mutableListOf<IntRange>()
    var start = 0
    var used = 0
    widths.forEachIndexed { index, width ->
        val needed = if (index == start) width else used + gap + width
        if (needed > max && index > start) {
            rows += start until index
            start = index
            used = width
        } else {
            used = needed
        }
    }
    if (widths.isNotEmpty()) rows += start..widths.lastIndex
    return rows
}

/**
 * Самая узкая ширина, при которой строк не больше, чем при [max]: чипсы расходятся по строкам поровну,
 * а пузырёк не тянется на всю ширину ради пустоты справа.
 */
fun balancedWidth(widths: List<Int>, gap: Int, max: Int): Int {
    if (widths.isEmpty()) return 0
    val fitted = widths.map { minOf(it, max) }
    val rows = flowRows(fitted, gap, max).size
    var low = fitted.max()
    var high = max
    while (low < high) {
        val middle = (low + high) / 2
        if (flowRows(fitted, gap, middle).size <= rows) high = middle else low = middle + 1
    }
    return flowRows(fitted, gap, low).maxOf { row -> row.sumOf { fitted[it] } + gap * (row.last - row.first) }
}

/**
 * Где что стоит в переносе.
 *
 * @param x левый край каждого, по порядку
 * @param y верх каждого, по порядку
 */
class FlowLayout(val width: Int, val height: Int, val x: List<Int>, val y: List<Int>)

/** Перенос по строкам, и где что стоит. */
fun flowLayout(widths: List<Int>, heights: List<Int>, gap: Int, max: Int): FlowLayout {
    val rows = flowRows(widths, gap, max)
    val rowHeights = rows.map { row -> row.maxOf { heights[it] } }
    val width = rows.maxOfOrNull { row -> row.sumOf { widths[it] } + gap * (row.last - row.first) } ?: 0
    val x = IntArray(widths.size)
    val y = IntArray(widths.size)
    var top = 0
    rows.forEachIndexed { line, row ->
        var left = 0
        for (index in row) {
            x[index] = left
            y[index] = top
            left += widths[index] + gap
        }
        top += rowHeights[line] + gap
    }
    val height = rowHeights.sum() + gap * (rows.size - 1).coerceAtLeast(0)
    return FlowLayout(width, height, x.toList(), y.toList())
}

/**
 * Перенос чипсов с «тесной» шириной: родитель, берущий `width(IntrinsicSize.Max)`, получает [balancedWidth],
 * а не всю ширину.
 *
 * @param maxWidth шире этого пузырьку нельзя — по нему считается ширина
 */
@Composable
fun TightFlow(
    maxWidth: Dp,
    spacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val policy = remember(maxWidth, spacing) { TightFlowPolicy(maxWidth, spacing) }
    Layout(content, modifier, policy)
}

private class TightFlowPolicy(private val maxWidth: Dp, private val spacing: Dp) : MeasurePolicy {

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val gap = spacing.roundToPx()
        val placeables = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
        val flow = flowLayout(placeables.map { it.width }, placeables.map { it.height }, gap, constraints.maxWidth)
        val width = constraints.constrainWidth(flow.width)
        val height = constraints.constrainHeight(flow.height)
        return layout(width, height) {
            placeables.forEachIndexed { index, placeable -> placeable.placeRelative(flow.x[index], flow.y[index]) }
        }
    }

    private fun IntrinsicMeasureScope.widths(measurables: List<IntrinsicMeasurable>): List<Int> =
        measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        balancedWidth(widths(measurables), spacing.roundToPx(), maxWidth.roundToPx())

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int): Int =
        minOf(widths(measurables).maxOrNull() ?: 0, maxWidth.roundToPx())

    private fun IntrinsicMeasureScope.heightAt(measurables: List<IntrinsicMeasurable>, width: Int): Int {
        val gap = spacing.roundToPx()
        val widths = widths(measurables).map { minOf(it, width) }
        val rows = flowRows(widths, gap, width)
        return rows.sumOf { row -> row.maxOf { measurables[it].maxIntrinsicHeight(widths[it]) } } + gap * (rows.size - 1).coerceAtLeast(0)
    }

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        heightAt(measurables, width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int): Int =
        heightAt(measurables, width)
}

private fun Constraints.constrainWidth(width: Int): Int = width.coerceIn(minWidth, maxWidth)

private fun Constraints.constrainHeight(height: Int): Int = height.coerceIn(minHeight, maxHeight)
