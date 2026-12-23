package n7.kcalai.widget

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.remote.player.view.RemoteComposePlayer
import java.io.File
import n7.kcalai.feature.diary.WidgetMascot
import n7.kcalai.model.Mascot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Живые персонажи: документ проигрывается так же, как на рабочем столе, — рисуется и отзывается на палец. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = Application::class)
class TrioSceneTest {

    private val heard = mutableListOf<Int>()

    private fun player(vararg levels: Float?): RemoteComposePlayer {
        val trio = Mascot.entries.zip(levels.toList()) { mascot, level -> WidgetMascot(mascot, level) }
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        return RemoteComposePlayer(activity).apply {
            activity.setContentView(this)
            setDocument(TrioScene.document(trio, Mascot.EGG))
            // Только после документа: слушатель живёт в нём.
            addIdActionListener { id, _ -> heard += id }
            measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY))
            layout(0, 0, WIDTH, HEIGHT)
            repeat(3) { shot() }
        }
    }

    private fun RemoteComposePlayer.shot(name: String? = null): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap).apply { drawColor(SURFACE) })
        if (name != null) File("build/widget-shots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private fun RemoteComposePlayer.touch(third: Int) {
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            dispatchTouchEvent(MotionEvent.obtain(now, now, action, WIDTH * (third + 0.5f) / 3, HEIGHT * 0.6f, 0))
        }
    }

    /** Самая верхняя точка персонажа в своей трети. */
    private fun Bitmap.top(third: Int): Int =
        (0 until height).first { y -> (width * third / 3 + 20 until width * (third + 1) / 3 - 20).any { getPixel(it, y) != SURFACE } }

    /** Сколько в трети точек цвета налитого Зёрнышка. */
    private fun Bitmap.green(): Int = (width * 2 / 3 until width).sumOf { x -> (0 until height).count { getPixel(x, it) == Color.rgb(0x7F, 0xBF, 0x8C) } }

    @Test
    fun `чем больше съедено тем выше налито`() {
        val (none, some, most, full) = listOf(0f, 0.3f, 0.7f, 1f).map { player(it, it, it).shot("level-$it").green() }

        assertEquals(0, none)
        assertTrue("$some $most $full", some in 1 until most && most < full)
    }

    @Test
    fun `без цели персонажи такие как в приложении`() {
        assertEquals(player(1f, 1f, 1f).shot().green().toFloat(), player(null, null, null).shot("no-goal").green().toFloat(), 600f)
    }

    @Test
    fun `тап слышен тому кого тронули`() {
        val player = player(0.2f, 0.5f, 0.8f)

        Mascot.entries.forEach { player.touch(it.ordinal) }

        assertEquals(Mascot.entries.map(TrioScene::touchAction), heard)
    }

    @Test
    fun `от пальца подпрыгивает только он`() {
        val player = player(0.2f, 0.5f, 0.8f)
        val before = player.shot("before")

        player.touch(1)
        player.shot()
        Thread.sleep(220)
        val after = player.shot("jump")

        assertTrue("${before.top(1)} ${after.top(1)}", after.top(1) < before.top(1) - 15)
        assertEquals(before.top(0).toFloat(), after.top(0).toFloat(), 6f)
        Thread.sleep(900)
        assertEquals(before.top(1).toFloat(), player.shot("landed").top(1).toFloat(), 10f)
    }

    private companion object {
        const val WIDTH = 580
        const val HEIGHT = 300
        val SURFACE = Color.rgb(0x26, 0x22, 0x1B)
    }
}
