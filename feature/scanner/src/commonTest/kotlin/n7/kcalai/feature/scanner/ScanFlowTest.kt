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

    /** Клавиатура iPad лёжа съедает полокна: рамка под код уходила под ввод цифр и читалась как поломка. */
    @Test
    fun `рамке под код нет места над клавиатурой — её не показывают`() {
        fun window(height: Dp) = viewfinderWindow(width = 1133.dp, height = height, shelfTop = 80.dp, codePanel = 616.dp, cardPanel = 300.dp, fit = 0f)

        assertTrue(window(height = 1133.dp).fits)
        assertFalse(window(height = 744.dp).fits)
    }

    /**
     * На iOS картинка закрывает всё окно, а не стоит по ширине от верха. В узком высоком окне iPad
     * рамка под таблицу поэтому идёт до карточки, а не обрывается на трети экрана.
     */
    @Test
    fun `камера во всё окно — рамка под таблицу идёт до карточки`() {
        fun window(fills: Boolean) = viewfinderWindow(
            width = 320.dp, height = 1080.dp, shelfTop = 76.dp, codePanel = 0.dp, cardPanel = 314.dp, fit = 1f, fillsWindow = fills,
        )

        assertEquals(1080.dp - 314.dp - NAME_CHOICES_HEIGHT - 12.dp, window(fills = true).let { it.top + it.height })
        assertEquals(320.dp * 4f / 3f - 12.dp, window(fills = false).let { it.top + it.height })
    }

    /**
     * Камера прочла название — над штрихкодом встаёт строка вариантов, и карточка вырастает. На iPad рамка доходит
     * до самой карточки: без запаса та закрывала ей низ. На телефоне рамка кончается вместе с кадром — там всё прежнее.
     */
    @Test
    fun `под рамкой до карточки остаётся место под варианты названия`() {
        fun bottom(width: Dp, height: Dp) =
            viewfinderWindow(width = width, height = height, shelfTop = 80.dp, codePanel = 0.dp, cardPanel = 314.dp, fit = 1f)
                .let { it.top + it.height }

        assertEquals(810.dp - 314.dp - NAME_CHOICES_HEIGHT - 12.dp, bottom(width = 1080.dp, height = 810.dp))
        assertEquals(393.dp * 4f / 3f - 12.dp, bottom(width = 393.dp, height = 852.dp))
    }

    /**
     * Планшет лёжа: карточка снизу оставляла таблице щель в четверть экрана. Место есть сбоку — там она и стоит.
     * Стоя, в половине экрана и на телефоне сбоку тесно — карточка снизу.
     */
    @Test
    fun `карточка встаёт сбоку только в широком лежачем окне`() {
        assertTrue(cardBeside(width = 1080.dp, height = 810.dp), "iPad лёжа")
        assertTrue(cardBeside(width = 1133.dp, height = 744.dp), "iPad mini лёжа")
        assertFalse(cardBeside(width = 810.dp, height = 1080.dp), "iPad стоя")
        assertFalse(cardBeside(width = 540.dp, height = 810.dp), "половина экрана")
        assertFalse(cardBeside(width = 393.dp, height = 852.dp), "телефон")
        assertFalse(cardBeside(width = 900.dp, height = 400.dp), "телефон лёжа")
    }

    /** На широком экране та же картинка и так крупнее: вдвое поверх неё — лупа, в которую не попасть таблицей. */
    @Test
    fun `на широком экране этикетка начинается без приближения`() {
        assertEquals(1f, startZoom(width = 1080.dp, readsSmall = true))
        assertEquals(1f, startZoom(width = 810.dp, readsSmall = true))
        assertEquals(LABEL_ZOOM, startZoom(width = 393.dp, readsSmall = true))
        assertEquals(LABEL_ZOOM, startZoom(width = 1080.dp, readsSmall = false), "мелкую строку читатель не найдёт")
    }

    /** Низкое окно: запас под варианты не отнимает у рамки последнее. */
    @Test
    fun `запас под варианты не прячет рамку в низком окне`() {
        val low = viewfinderWindow(width = 375.dp, height = 667.dp, shelfTop = 76.dp, codePanel = 0.dp, cardPanel = 314.dp, fit = 1f)

        assertTrue(low.fits)
    }

    /**
     * Клавиатура iPad mini лёжа оставляет карточке полоску: окошки чисел уходили под неё, и вписать
     * было некуда. Персонажи уступают место, пока набирают. На телефоне и на высоком экране места хватает.
     */
    @Test
    fun `над клавиатурой тесно — персонажи уступают место карточке`() {
        assertTrue(shelfGivesWay(height = 744.dp, shelfTop = 88.dp, keyboard = 424.dp), "iPad mini лёжа")
        assertFalse(shelfGivesWay(height = 744.dp, shelfTop = 88.dp, keyboard = 0.dp), "клавиатуры нет")
        assertFalse(shelfGivesWay(height = 1133.dp, shelfTop = 88.dp, keyboard = 337.dp), "iPad mini стоя")
        assertFalse(shelfGivesWay(height = 667.dp, shelfTop = 76.dp, keyboard = 260.dp), "невысокий телефон")
    }

    /**
     * На айфоне карточка закрывает всё ниже кадра 4:3 — с запасом под варианты названия. Рамка до самого
     * низа отняла бы этот запас: чипсы приходили бы, карточка подпрыгивала и наезжала на рамку.
     */
    @Test
    fun `рамка тянется до карточки только в узком высоком окне`() {
        assertTrue(tallWindow(width = 320.dp, height = 1080.dp), "треть iPad")
        assertFalse(tallWindow(width = 440.dp, height = 956.dp), "большой айфон")
        assertFalse(tallWindow(width = 744.dp, height = 1133.dp), "iPad mini стоя")
    }

    /** Рядом с другим приложением iPad камеру не даёт. Звать «наведи» на погасшую картинку — обман. */
    @Test
    fun `камера занята соседним окном — подсказка говорит что делать`() {
        assertEquals(PAUSED_HINT, scanHint(searching = false, answered = true, paused = true))
        assertEquals("Ищу товар…", scanHint(searching = true, answered = true, paused = true))
        assertEquals(
            PAUSED_HINT,
            panelHint(camera = true, answered = true, ocr = true, manual = false, numbersMissing = true, paused = true),
        )
        assertNull(panelHint(camera = true, answered = true, ocr = true, manual = false, numbersMissing = false, paused = true))
    }
}
