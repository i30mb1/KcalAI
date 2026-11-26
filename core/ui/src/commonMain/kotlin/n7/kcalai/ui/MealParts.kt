package n7.kcalai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp

/** Насколько ярлычок калорий выступает над пузырьком. */
val STICKER_RISE = 12.dp

/** Калории пузырька — светлой наклейкой на его углу: главное число видно, не занимая строки внутри. */
@Composable
fun KcalSticker(kcal: Int, modifier: Modifier = Modifier) {
    val colors = KcalTheme.colors
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .shadow(4.dp, shape)
            .clip(shape)
            .background(colors.surface)
            .border(1.dp, colors.line, shape)
            .padding(horizontal = 11.dp, vertical = 3.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text("$kcal", style = KcalTheme.type.number, color = colors.text, maxLines = 1, softWrap = false)
        Text("ккал", style = KcalTheme.type.label, color = colors.text2, maxLines = 1, softWrap = false)
    }
}

/** Доли белков, жиров и углеводов полоской по граммам. Нечего делить — полоски нет. */
@Composable
fun MacroBar(protCg: Int, fatCg: Int, carbCg: Int, modifier: Modifier = Modifier) {
    val parts = listOf(Macro.PROTEIN to protCg, Macro.FAT to fatCg, Macro.CARB to carbCg).filter { it.second > 0 }
    if (parts.isEmpty()) return
    Row(modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        parts.forEach { (macro, grams) ->
            Box(Modifier.weight(grams.toFloat()).fillMaxHeight().background(macro.colors().onBubble))
        }
    }
}
