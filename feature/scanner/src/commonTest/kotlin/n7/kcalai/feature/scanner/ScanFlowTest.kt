package n7.kcalai.feature.scanner

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Поведение окна съёмки, которое раньше жило дважды — в окне Android и в окне iOS.
 * Теперь окно одно, общее, и что оно показывает и куда отдаёт код, проверяется здесь.
 */
class ScanFlowTest {

    @Test
    fun `подсказка внизу — поиск ожидание доступа и наведение`() {
        assertEquals("Ищу товар…", scanHint(searching = true, answered = true))
        assertEquals("Жду доступа к камере…", scanHint(searching = false, answered = false))
        assertEquals("Наведи на штрих-код", scanHint(searching = false, answered = true))
    }

    @Test
    fun `внизу карточка — когда она есть`() {
        val card = ScanState(GTIN)

        assertEquals(Bottom.Card(card), scanBottom(card, typingCode = true, answered = true, granted = false, searching = false))
    }

    /** Отказ в камере — не тупик: внизу сразу ввод цифр. Пока не ответили — рано. */
    @Test
    fun `без камеры — ввод цифр но только после ответа`() {
        assertEquals(Bottom.Code(false), scanBottom(null, typingCode = false, answered = true, granted = false, searching = false))
        assertEquals(Bottom.Hint(false), scanBottom(null, typingCode = false, answered = false, granted = false, searching = false))
    }

    /** Отказали по ошибке или передумали — вернуть камеру можно из самого окна, на обоих шагах. */
    @Test
    fun `после отказа в камере рядом с крестиком — дорога к разрешению`() {
        assertEquals(TopAction.ALLOW_CAMERA, topAction(label = false, granted = false, answered = true, typingCode = false))
        assertEquals(TopAction.ALLOW_CAMERA, topAction(label = true, granted = false, answered = true, typingCode = false))
        assertNull(topAction(label = false, granted = false, answered = false, typingCode = false), "ещё не ответили — просить рано")
    }

    @Test
    fun `с камерой рядом с крестиком — ввод кода а у этикетки приближение`() {
        assertEquals(TopAction.TYPE_CODE, topAction(label = false, granted = true, answered = true, typingCode = false))
        assertNull(topAction(label = false, granted = true, answered = true, typingCode = true))
        assertEquals(TopAction.ZOOM, topAction(label = true, granted = true, answered = true, typingCode = false))
    }

    @Test
    fun `с камерой — подсказка а по кнопке ввод цифр`() {
        assertEquals(Bottom.Hint(true), scanBottom(null, typingCode = false, answered = true, granted = true, searching = true))
        assertEquals(Bottom.Code(true), scanBottom(null, typingCode = true, answered = true, granted = true, searching = true))
    }

    /** Камера читает код десятки раз подряд, а набранный руками в ту же секунду — всё ещё один товар. */
    @Test
    fun `код уходит наружу один раз — и с камеры и с клавиатуры`() {
        val scanned = mutableListOf<String>()
        val router = BarcodeRouter { scanned += it }

        router.route(ScanStep.Barcode, card = null, code = GTIN)
        router.route(ScanStep.Barcode, card = null, code = GTIN)
        router.submit(OTHER)

        assertEquals(listOf(GTIN), scanned)
    }

    @Test
    fun `пока товар ищется — код с камеры никуда не идёт`() {
        val scanned = mutableListOf<String>()

        BarcodeRouter { scanned += it }.route(ScanStep.Searching(GTIN), card = null, code = OTHER)

        assertTrue(scanned.isEmpty())
    }

    @Test
    fun `в карточке код с камеры встаёт в её поле а не уходит наружу`() {
        val scanned = mutableListOf<String>()
        val card = ScanState(null)

        BarcodeRouter { scanned += it }.route(ScanStep.NewProduct(), card, GTIN)

        assertEquals(GTIN, card.gtin)
        assertTrue(scanned.isEmpty())
    }

    private companion object {
        const val GTIN = "4607001771302"
        const val OTHER = "4600605000117"
    }

    /** На раскрытом складном рамка под код не тянется во всю ширину: щель в два экрана не подсказывает, куда наводить. */
    @Test
    fun `рамка под штрих-код на широком экране ограничена а под таблицу — во всю ширину`() {
        val narrow = viewfinderWindow(width = 400.dp, height = 800.dp, shelfTop = 80.dp, codePanel = 0.dp, cardPanel = 300.dp, fit = 0f)
        val wideCode = viewfinderWindow(width = 800.dp, height = 800.dp, shelfTop = 80.dp, codePanel = 0.dp, cardPanel = 300.dp, fit = 0f)
        val wideTable = viewfinderWindow(width = 800.dp, height = 800.dp, shelfTop = 80.dp, codePanel = 0.dp, cardPanel = 300.dp, fit = 1f)

        assertEquals(400.dp - 48.dp, narrow.width)
        assertEquals(CODE_WINDOW_MAX, wideCode.width)
        assertEquals(800.dp - 48.dp, wideTable.width)
    }

    /** Клавиатура с карточкой заняли кадр: рамке под таблицу места нет, а обрезанная карточкой она читается как поломка. */
    @Test
    fun `рамке под таблицу нет места — её не показывают`() {
        fun window(height: Dp) = viewfinderWindow(width = 360.dp, height = height, shelfTop = 88.dp, codePanel = 0.dp, cardPanel = 534.dp, fit = 1f)

        assertTrue(window(height = 933.dp).fits)
        assertFalse(window(height = 800.dp).fits)
    }
}
