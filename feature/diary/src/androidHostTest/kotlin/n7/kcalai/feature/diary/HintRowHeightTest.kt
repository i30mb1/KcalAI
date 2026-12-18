package n7.kcalai.feature.diary

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import kotlin.test.Test
import kotlin.test.assertEquals
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.FoodRef
import n7.kcalai.model.Nutriments
import n7.kcalai.resolver.ResolvedItem
import n7.kcalai.ui.KcalTheme
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Ряд подсказок не меняет рост, когда в нём сменилось содержимое: за ним прыгают и панель ввода, и лента.
 * Высота меряется на каждом кадре перехода, а не только в его конце.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class HintRowHeightTest {

    private val screen = TestScreen()

    private val results = ComposerRow.Results(listOf(food("Asia Mix"), food("Высокобелковое молоко 1,5%"), food("Organic Asian Pear")))

    @Test
    fun `тап по «поделиться» и обратно не двигает панель`() {
        var share by mutableStateOf<ShareRow?>(null)
        val heights = rowHeights({ results }, { share })

        assertEquals(setOf(heights.last()), framesAfter(heights) { share = ShareRow(emptyList(), looking = true) })
        assertEquals(setOf(heights.last()), framesAfter(heights) { share = null })
    }

    @Test
    fun `ряд с персонажем и ряд без него одного роста`() {
        var row by mutableStateOf<ComposerRow>(ComposerRow.Examples)
        val heights = rowHeights({ row }, { null })

        assertEquals(setOf(heights.last()), framesAfter(heights) { row = results })
        assertEquals(setOf(heights.last()), framesAfter(heights) { row = ComposerRow.Weight(82_400) })
    }

    /** Ставит ряд подсказок и возвращает список его высот: новая дописывается, когда высота сменилась. */
    private fun rowHeights(row: () -> ComposerRow, share: () -> ShareRow?): List<Int> {
        val heights = mutableListOf<Int>()
        screen.show {
            KcalTheme {
                Column(Modifier.wrapContentHeight().onSizeChanged { heights += it.height }) {
                    HintRow(
                        row = row(),
                        input = "asi",
                        typing = true,
                        onPick = {},
                        onPickScanned = {},
                        onPickCandidate = {},
                        onLogWeight = {},
                        onCommand = {},
                        onExample = {},
                        canShare = true,
                        share = share(),
                        onShare = {},
                        onCancelShare = {},
                        onShareTo = {},
                        onShareByLink = {},
                    )
                }
            }
        }
        screen.frames(TRANSITION_FRAMES)
        return heights
    }

    /** Высоты за весь переход — покадрово, вместе с той, с которой он начался. */
    private fun framesAfter(heights: List<Int>, change: () -> Unit): Set<Int> {
        val before = heights.size - 1
        change()
        screen.frames(TRANSITION_FRAMES)
        return heights.drop(before).toSet()
    }

    private fun food(name: String) = ResolvedItem(
        sourceText = name,
        candidate = FoodCandidate(FoodRef.Barcode(name), name, Nutriments(kcal100 = 89, prot100 = 500, fat100 = 250, carb100 = 1160), servingG = 200),
        grams = 200,
        confidence = 1f,
        source = EntrySource.TEXT,
    )

    private companion object {
        /** Секунда по 16 мс: дольше любого перехода ряда. */
        const val TRANSITION_FRAMES = 60
    }
}
