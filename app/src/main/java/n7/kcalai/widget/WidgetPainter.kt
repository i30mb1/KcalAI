package n7.kcalai.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.LayoutRes
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlin.math.ceil
import n7.kcalai.MainActivity
import n7.kcalai.R
import n7.kcalai.feature.diary.Entrance
import n7.kcalai.feature.diary.WidgetFood
import n7.kcalai.feature.diary.WidgetMascot
import n7.kcalai.feature.diary.WidgetState
import n7.kcalai.feature.diary.encoded
import n7.kcalai.model.Mascot
import n7.kcalai.model.formatGrams
import n7.kcalai.model.title
import n7.kcalai.ui.mascot.MascotFace
import n7.kcalai.ui.mascot.mascotPortrait

/**
 * Рисует [WidgetState] под каждый размер. Цвета живут в ресурсах: тему лаунчер переключает сам, без перерисовки.
 */
internal class WidgetPainter(private val context: Context) {

    /** С Android 12 лаунчер выбирает раскладку сам, и при растягивании она меняется сразу. */
    fun paint(state: WidgetState, options: Bundle): RemoteViews {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val looks = Look.entries.associate { SizeF(it.width, it.height) to views(it, state) }
            return RemoteViews(looks + listOfNotNull(trio(state)?.let { TRIO_SIZE to it }))
        }
        fun fitting(width: String, height: String): RemoteViews {
            val (w, h) = options.getInt(width) to options.getInt(height)
            return views(Look.entries.lastOrNull { it.width <= w && it.height <= h } ?: Look.SMALL, state)
        }
        // Лёжа виджет шире и ниже, стоя — уже и выше.
        return RemoteViews(
            fitting(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT),
            fitting(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT),
        )
    }

    private fun views(look: Look, state: WidgetState): RemoteViews {
        // Привычного нет или всё записано — без пустой полосы. Строка и сканер прижаты вниз и не съезжают.
        val shown = if (look == Look.FULL && state.foods.isEmpty()) Look.MEDIUM else look
        return RemoteViews(context.packageName, shown.layout).apply {
            head(shown, state)
            if (shown != Look.SMALL) entry(state)
            if (shown == Look.FULL) {
                food(state.foods.getOrNull(0), R.id.widget_food1, R.id.widget_food1_name, R.id.widget_food1_grams)
                food(state.foods.getOrNull(1), R.id.widget_food2, R.id.widget_food2_name, R.id.widget_food2_grams)
            }
        }
    }

    /** Все трое живьём. `null` — рабочий стол оживлять не умеет или документ не собрался: остаётся обычный вид. */
    private fun trio(state: WidgetState): RemoteViews? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA || !TrioScene.supported) return null
        val scene = try {
            RemoteViews(RemoteViews.DrawInstructions.Builder(listOf(TrioScene.document(state.trio, state.speaker))).build())
        } catch (e: Exception) {
            Log.w("Widget", "живой рисунок не собрался", e)
            return null
        }
        state.trio.forEach { scene.setOnClickPendingIntent(TrioScene.touchAction(it.mascot), DiaryWidget.speak(context, it.mascot)) }
        return RemoteViews(context.packageName, R.layout.widget_trio).apply {
            show(R.id.widget_head, state.headline != null)
            state.headline?.let {
                setImageViewBitmap(R.id.widget_number, number(it.number.toString(), 26f))
                setTextViewText(R.id.widget_label, it.label)
                setContentDescription(R.id.widget_head, "${it.number} ${it.label}")
            }
            setOnClickPendingIntent(R.id.widget_head, open(Entrance.Diary))
            entry(state)
            words(state.trio.first { it.mascot == state.speaker })
            removeAllViews(R.id.widget_trio)
            addView(R.id.widget_trio, scene)
        }
    }

    /** Слово взял другой: меняются реплика и еда под ней, а рисунок играет дальше. */
    fun speaking(mascot: WidgetMascot): RemoteViews = RemoteViews(context.packageName, R.layout.widget_trio).apply { words(mascot) }

    private fun RemoteViews.words(mascot: WidgetMascot) {
        setTextViewText(R.id.widget_say, mascot.line)
        setContentDescription(R.id.widget_say, "${mascot.mascot.title}: ${mascot.line}")
        food(mascot.food, R.id.widget_food1, R.id.widget_food1_name, R.id.widget_food1_grams, absent = View.INVISIBLE)
    }

    private fun RemoteViews.entry(state: WidgetState) {
        setTextViewText(R.id.widget_input, state.prompt)
        setOnClickPendingIntent(R.id.widget_input, open(Entrance.Input))
        setOnClickPendingIntent(R.id.widget_scan, open(Entrance.Scan))
    }

    private fun RemoteViews.head(look: Look, state: WidgetState) {
        // Видимость задаётся всякий раз: лаунчер накладывает новое на прежний вид, и спрятанное осталось бы спрятанным.
        val head = state.headline
        show(R.id.widget_number, head != null)
        show(R.id.widget_label, head != null)
        if (head != null) {
            setImageViewBitmap(R.id.widget_number, number(head.number.toString(), look.numberSp))
            setTextViewText(R.id.widget_label, head.label)
        }
        setContentDescription(R.id.widget_head, head?.let { "${it.number} ${it.label}" } ?: context.getString(R.string.app_name))

        // Где число и лицо не помещаются вместе, лицо — только пока числа нет.
        val face = look.roomy || head == null
        show(R.id.widget_face, face)
        if (face) setImageViewBitmap(R.id.widget_face, mascotPortrait(Mascot.EGG, px(FACE_DP), state.face).asAndroidBitmap())
        setOnClickPendingIntent(R.id.widget_head, open(if (look == Look.SMALL) Entrance.Input else Entrance.Diary))
    }

    /** Еда одна — её кнопка во всю ширину: длинное название видно целиком. */
    private fun RemoteViews.food(food: WidgetFood?, chip: Int, name: Int, grams: Int, absent: Int = View.GONE) {
        setViewVisibility(chip, if (food != null) View.VISIBLE else absent)
        if (food == null) return
        setTextViewText(name, food.name)
        setTextViewText(grams, formatGrams(food.grams))
        setContentDescription(chip, "${food.name}, ${formatGrams(food.grams)}")
        setOnClickPendingIntent(chip, open(Entrance.Food(food.refKey)))
    }

    private fun RemoteViews.show(id: Int, visible: Boolean) = setViewVisibility(id, if (visible) View.VISIBLE else View.GONE)

    /** Вопрос ждёт ответа — удивлённое лицо, перебор — спокойное: укора в нём нет. */
    private val WidgetState.face: MascotFace
        get() = when {
            asking -> MascotFace.SURPRISED
            headline?.over == true -> MascotFace.CALM
            else -> MascotFace.HAPPY
        }

    private fun open(entrance: Entrance): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            // Extras при сравнении PendingIntent не в счёт: без своего действия все кнопки вели бы в одно место.
            .setAction("n7.kcalai.widget.${entrance.encoded}")
            .putExtra(DiaryWidget.EXTRA_ENTRANCE, entrance.encoded)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Число — картинкой: своего шрифта виджету не дают, а цифры у приложения свои. Цвет красит раскладка. */
    private fun number(text: String, sp: Float): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = digits
            color = Color.WHITE
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, context.resources.displayMetrics)
        }
        val height = -paint.ascent() + paint.descent()
        val bitmap = Bitmap.createBitmap(ceil(paint.measureText(text)).toInt(), ceil(height).toInt(), Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText(text, 0f, -paint.ascent(), paint)
        return bitmap
    }

    private val digits: Typeface by lazy {
        Typeface.Builder(context.assets, "composeResources/n7.kcalai.ui.resources/font/jetbrains_mono.ttf")
            .setFontVariationSettings("'wght' 700")
            .setWeight(700)
            .build() ?: Typeface.MONOSPACE
    }

    private fun px(dp: Int): Int = (dp * context.resources.displayMetrics.density).toInt()

    /**
     * Раскладки от маленькой к большой. Размеры — самые тесные, в которых раскладка ещё помещается:
     * лаунчер берёт наибольшую из подходящих.
     */
    private enum class Look(@param:LayoutRes val layout: Int, val width: Float, val height: Float, val numberSp: Float, val roomy: Boolean) {
        SMALL(R.layout.widget_small, 110f, 40f, numberSp = 24f, roomy = false),
        LINE(R.layout.widget_line, 230f, 48f, numberSp = 20f, roomy = false),
        NARROW(R.layout.widget_medium, 180f, 112f, numberSp = 28f, roomy = false),
        MEDIUM(R.layout.widget_medium, 230f, 112f, numberSp = 32f, roomy = true),
        FULL(R.layout.widget_full, 230f, 168f, numberSp = 36f, roomy = true),
    }

    private companion object {
        const val FACE_DP = 40

        /** Самое тесное, во что помещаются трое рядом с репликой и кнопкой. */
        val TRIO_SIZE = SizeF(280f, 150f)
    }
}
