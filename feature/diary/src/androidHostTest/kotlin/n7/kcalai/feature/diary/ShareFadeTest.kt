package n7.kcalai.feature.diary

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlin.math.abs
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

/** Ряд гаснет у кружка «поделиться», а не там, где кончилась еда. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ShareFadeTest {

    /** Вес стоит в конце чипса: он гас вместе с рядом, хотя до кружка оставалось пол-экрана. */
    @Test
    fun `короткий чипс не гаснет — до кружка «поделиться» ему далеко`() {
        val plain = chosen(canShare = false)
        val shared = chosen(canShare = true)
        val half = plain.width / 2
        val area = (0 until half).flatMap { x -> (0 until plain.height).map { y -> x to y } }

        assertEquals(0, area.count { (x, y) -> !close(plain.getPixel(x, y), shared.getPixel(x, y)) })
    }

    private fun chosen(canShare: Boolean): Bitmap {
        val screen = TestScreen()
        var row by mutableStateOf<ComposerRow>(ComposerRow.Examples)
        screen.show {
            KcalTheme {
                Column(Modifier.wrapContentHeight()) {
                    HintRow(
                        row = row,
                        input = "Кола ",
                        typing = true,
                        onPick = {},
                        onPickScanned = {},
                        onPickCandidate = {},
                        onLogWeight = {},
                        onCommand = {},
                        onExample = {},
                        canShare = canShare,
                        share = null,
                        onShare = {},
                        onCancelShare = {},
                        onShareTo = {},
                        onShareByLink = {},
                    )
                }
            }
        }
        screen.frames(60)
        row = ComposerRow.Chosen(cola)
        screen.frames(60)
        return screen.picture()
    }

    private fun close(a: Int, b: Int): Boolean =
        listOf(Color::red, Color::green, Color::blue, Color::alpha).all { part -> abs(part(a) - part(b)) <= 8 }

    private val cola = ResolvedItem(
        sourceText = "Кола",
        candidate = FoodCandidate(FoodRef.Generic(518), "Кола", Nutriments(kcal100 = 42, prot100 = 0, fat100 = 0, carb100 = 1060), servingG = 330),
        grams = 330,
        confidence = 1f,
        source = EntrySource.TEXT,
        gramsGuessed = true,
    )
}
