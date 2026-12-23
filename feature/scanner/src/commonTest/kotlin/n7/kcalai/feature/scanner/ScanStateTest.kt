package n7.kcalai.feature.scanner

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.Test
import androidx.compose.ui.text.TextRange
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.FoodRef
import n7.kcalai.model.Mascot
import n7.kcalai.model.Nutriments
import n7.kcalai.model.ProductDraft
import n7.kcalai.repositories.LabelReading

/**
 * Карточка нового продукта: что считается заполненным, когда персонажи просят
 * вписать числа руками, куда встают вписанные цифры и кто из троих что говорит.
 */
class ScanStateTest {

    private fun filled(gtin: String? = GTIN) = ScanState(gtin).apply {
        name.type("Творог 5%")
        kcal.type("121")
        prot.type("16")
        fat.type("5")
        carb.type("3")
    }

    /** Кадр, по которому камера дочитала числа. Макросы — в сотых грамма, как у разбора. */
    private fun read(
        kcal: Int? = null,
        prot: Int? = null,
        fat: Int? = null,
        carb: Int? = null,
        sharp: Boolean = true,
    ) = LabelFrame(
        reading = LabelReading.EMPTY,
        elapsedMs = 0,
        fields = listOf("ккал" to settled(kcal), "Б" to settled(prot), "Ж" to settled(fat), "У" to settled(carb)),
        sharp = sharp,
    )

    private fun settled(value: Int?) =
        LabelConsensus.Field(value, votes = if (value != null) 3 else 0, needed = 3)

    private fun ScanState.line(mascot: Mascot): MascotLine = mascotLines().single { it.mascot == mascot }

    /** Кто сейчас говорит: по правилу — один. */
    private fun ScanState.speakers(): List<Mascot> = mascotLines().filter { it.text != null }.map { it.mascot }

    /** Длинное название с пачки — короткое имя для ленты предложено; вписанное человеком — его; у короткого — нет. */
    @Test
    fun `короткое имя — только у длинного названия и вписанное важнее предложенного`() {
        val card = filled()
        assertFalse(card.needsShortName)
        assertNull(card.savedShortName)

        card.name.type("Сгущённое молоко цельное с сахаром ГОСТ 31688-2012, 380 г")
        assertTrue(card.needsShortName)
        assertEquals("Сгущённое молоко цельное", card.shortNameShown)
        assertEquals("Сгущённое молоко цельное", card.savedShortName)

        card.shortName = "Сгущёнка"
        assertEquals("Сгущёнка", card.savedShortName)
    }

    /**
     * Штрихкод необязателен и полем карточки не считается: засчитай его — и после
     * промаха скана в карточке «что-то уже есть» ещё до того, как камера прочла
     * хоть строку, а закрыть пустую карточку без вопроса было бы нельзя.
     */
    @Test
    fun `заполненная карточка — пять из пяти сколько бы ни было в коде`() {
        assertEquals(5, filled(gtin = GTIN).filledFields)
        assertEquals(5, filled(gtin = null).filledFields)
    }

    @Test
    fun `код с промаха скана полем карточки не считается`() {
        assertEquals(0, ScanState(GTIN).filledFields)
    }

    /**
     * Закрыть карточку — одно касание «назад», а заполнить её — минута с пачкой
     * в руке. Пока терять нечего, карточка закрывается сразу; есть что терять —
     * сначала спрашивает.
     */
    @Test
    fun `терять нечего пока в карточке только код с промаха скана`() {
        assertFalse(ScanState(GTIN).hasDraft)
        assertFalse(ScanState(null).hasDraft)
    }

    @Test
    fun `есть что терять как только поле заполнила камера или человек`() {
        assertTrue(ScanState(GTIN).apply { name.type("Творог") }.hasDraft)
        assertTrue(ScanState(null).apply { kcal.offer("121") }.hasDraft)
        // Код, набранный руками на карточке без промаха скана, — тоже работа.
        assertTrue(ScanState(null).apply { barcode.type(GTIN) }.hasDraft)
    }

    /**
     * Сеть знает пачку по названию, но без КБЖУ: название уже стоит в карточке,
     * справочник ищет похожий по нему, а закрыть такую карточку можно сразу —
     * человек в неё ещё ничего не вложил.
     */
    @Test
    fun `название из сети стоит в карточке ищется в справочнике и потерей не считается`() {
        val card = ScanState(GTIN, initialName = "Простоквашино Творог 5%")

        assertEquals("Простоквашино Творог 5%", card.name.text)
        assertEquals("Простоквашино Творог 5%", card.nameQuery)
        assertFalse(card.hasDraft)
        assertTrue(card.apply { kcal.type("121") }.hasDraft)
    }

    @Test
    fun `название из сети поправленное человеком — уже работа`() {
        assertTrue(ScanState(GTIN, initialName = "Творог").apply { name.type("Творог 9%") }.hasDraft)
    }

    // --- Недостающие числа вписывает человек ------------------------------------------

    /**
     * Пустое поле — не ноль. Раньше продукт сохранялся с одними калориями,
     * а недочитанные белки, жиры и углеводы молча становились нулями — и потом
     * годами врали в дневнике. Чего камера не прочла, человек вписывает сам.
     */
    @Test
    fun `без белков жиров и углеводов продукт не сохраняется`() {
        val state = ScanState(null).apply {
            name.type("Творог 5%")
            kcal.type("121")
        }

        assertFalse(state.canSave)
        assertEquals(listOf("белки", "жиры", "углеводы"), state.missing)
    }

    /** Клетчатка с пачки уходит в продукт вместе с КБЖУ — и в общую базу под его кодом. */
    @Test
    fun `вписанная клетчатка уходит в продукт`() {
        val state = filled()

        state.input(state.fiber, "4,5")

        assertEquals(450, state.nutriments?.fiber100)
        assertTrue("Кл: 4,5 (руками)" in state.outcome(saved = true), state.outcome(saved = true))
    }

    /** На многих пачках клетчатки нет вовсе: пустое поле — «неизвестно», а не ноль, и сохранить не мешает. */
    @Test
    fun `пустая клетчатка — неизвестна и сохранить не мешает`() {
        val state = filled()

        assertNull(state.nutriments?.fiber100)
        assertTrue(state.canSave)
        assertEquals(5, state.filledFields)
    }

    @Test
    fun `вписанная клетчатка — уже работа`() {
        assertTrue(ScanState(GTIN).apply { input(fiber, "3") }.hasDraft)
    }

    /** Ноль, вписанный руками, — это ответ: у масла белков действительно нет. */
    @Test
    fun `вписанный руками ноль — заполненное поле`() {
        val state = ScanState(null).apply {
            name.type("Масло подсолнечное")
            kcal.type("899")
            prot.type("0")
            fat.type("99,9")
            carb.type("0")
        }

        assertTrue(state.missing.isEmpty())
        assertTrue(state.canSave)
    }

    /**
     * Сверка по Этуотеру — когда есть что сверять. Пока белки, жиры и углеводы
     * не вписаны, «выходит 0 ккал, а указано 121» — не замечание, а упрёк
     * человеку, который ещё не дописал.
     */
    @Test
    fun `сверка калорий с макросами молчит пока числа не вписаны все`() {
        val partial = ScanState(null).apply {
            name.type("Творог 5%")
            kcal.type("121")
        }
        assertEquals(null, partial.warning)

        val mismatched = filled().apply { kcal.type("400") }
        assertTrue(mismatched.warning?.contains("Проверьте цифры") == true)
    }

    // --- Камера не справилась — просят вписать руками ------------------------------------

    /** Человек в этот момент целится в таблицу: клавиатура закрыла бы ему кадр. */
    @Test
    fun `камера ничего не прочла за 20 секунд — просят вписать но клавиатуру не открывают`() {
        var now = 0L
        val state = ScanState(GTIN) { now }

        now = 19_999
        state.tick()
        assertFalse(state.manual)

        now = 20_000
        state.tick()
        assertTrue(state.manual)
        assertNull(state.typing)
    }

    /** В набираемое поле камера не пишет, и просьба вписать ни одно поле таким не делает. */
    @Test
    fun `после просьбы вписать камера продолжает заполнять поля`() {
        var now = 0L
        val state = ScanState(GTIN) { now }
        now = 20_000
        state.tick()

        state.onFrame(read(prot = 1240))

        assertEquals("12,4", state.prot.text)
    }

    /** Двадцать секунд — без нового числа, а не с открытия: медленную камеру не перебивают. */
    @Test
    fun `прочитанное число откладывает просьбу`() {
        var now = 0L
        val state = ScanState(GTIN) { now }

        now = 15_000
        state.onFrame(read(prot = 1240))
        state.tick()

        now = 34_999
        state.tick()
        assertFalse(state.manual)

        now = 35_000
        state.tick()
        assertTrue(state.manual)
    }

    /** Мыльный кадр распознавание пропускает; шесть секунд одного мыла — ждать нечего. */
    @Test
    fun `камера мылит шесть секунд подряд — просят вписать раньше`() {
        var now = 0L
        val state = ScanState(GTIN) { now }

        now = 1_000
        state.onFrame(read(sharp = false))

        now = 6_999
        state.tick()
        assertFalse(state.manual)

        now = 7_000
        state.tick()
        assertTrue(state.manual)
    }

    @Test
    fun `резкий кадр начинает отсчёт мыла заново`() {
        var now = 0L
        val state = ScanState(GTIN) { now }

        now = 1_000
        state.onFrame(read(sharp = false))
        now = 5_000
        state.onFrame(read(sharp = true))
        now = 6_000
        state.onFrame(read(sharp = false))

        now = 11_999
        state.tick()
        assertFalse(state.manual)

        now = 12_000
        state.tick()
        assertTrue(state.manual)
    }

    /** Числа прочитаны все — минута над названием не повод просить вписать то, что уже есть. */
    @Test
    fun `просят вписать только недочитанное число`() {
        var now = 0L
        val withoutCarbs = ScanState(GTIN) { now }.apply { onFrame(read(kcal = 121, prot = 1600)) }
        val allRead = ScanState(GTIN) { now }.apply { onFrame(read(kcal = 121, prot = 1600, fat = 500, carb = 300)) }

        now = 60_000
        withoutCarbs.tick()
        allRead.tick()

        assertTrue(withoutCarbs.manual)
        assertFalse(allRead.manual)
    }

    /** Убрал клавиатуру — значит, хочет ещё раз камерой. Она получает свои двадцать секунд. */
    @Test
    fun `убранная клавиатура возвращает камере двадцать секунд`() {
        var now = 0L
        val state = ScanState(GTIN) { now }
        now = 20_000
        state.tick()

        state.stopTyping()
        assertNull(state.typing)
        assertFalse(state.manual)

        now = 39_999
        state.tick()
        assertFalse(state.manual)

        now = 40_000
        state.tick()
        assertTrue(state.manual)
    }

    /** Человек набирает название — поле чисел не перехватывает клавиатуру посреди слова. */
    @Test
    fun `пока набирают название просьба вписать числа ждёт`() {
        var now = 0L
        val state = ScanState(GTIN) { now }

        state.startTyping(state.name)
        now = 25_000
        state.tick()

        assertSame(state.name, state.typing)
        assertFalse(state.manual)
    }

    @Test
    fun `без камеры клавиатура открывается сразу`() {
        val state = ScanState(GTIN)

        state.withoutCamera()

        assertTrue(state.manual)
        assertSame(state.prot, state.typing)
    }

    /** Нативной библиотеки распознавания под этот процессор может не быть — ждать нечего. */
    @Test
    fun `распознавание недоступно — клавиатура открывается с первым же кадром`() {
        val state = ScanState(GTIN)

        state.onFrame(LabelFrame(LabelReading.EMPTY, elapsedMs = 0, available = false))

        assertTrue(state.manual)
        assertSame(state.prot, state.typing)
    }

    // --- Цифры с клавиатуры ---------------------------------------------------------------

    @Test
    fun `цифры встают в выбранное поле и камера их больше не трогает`() {
        val state = ScanState(GTIN)

        state.startTyping(state.carb)
        state.input(state.carb, "3,3")
        state.onFrame(read(carb = 550))

        assertEquals("3,3", state.carb.text)
    }

    /**
     * Камера прочла «5,5», человек стёр — и тут же следующий кадр вписывал «5,5»
     * обратно. Поле, которое сейчас набирают, камера не трогает вовсе.
     */
    @Test
    fun `в поле которое сейчас набирают камера не пишет — даже в стёртое`() {
        val state = ScanState(GTIN)
        state.onFrame(read(fat = 550))

        state.startTyping(state.fat)
        state.input(state.fat, "")
        state.onFrame(read(fat = 550))

        assertEquals("", state.fat.text)
    }

    /** Камера видит ту же пачку и через секунду предложила бы стёртое снова. */
    @Test
    fun `стёртое значение камеры не возвращается и после ухода из поля`() {
        val state = ScanState(GTIN)
        state.onFrame(read(fat = 550))

        state.startTyping(state.fat)
        state.input(state.fat, "5,")
        state.input(state.fat, "")
        state.stopTyping()
        state.onFrame(read(fat = 550))

        assertEquals("", state.fat.text)
    }

    /** Самая ценная строка диагностики: рядом и то, что прочла камера, и верное. */
    @Test
    fun `исправленное значение камеры видно в итоге съёмки`() {
        val state = ScanState(GTIN)
        state.onFrame(read(prot = 1_000))

        state.startTyping(state.prot)
        state.input(state.prot, "2,5")

        assertTrue("Б: 2,5 (руками, камера читала «10»)" in state.outcome(saved = true), state.outcome(saved = true))
    }

    @Test
    fun `калории вписываются без запятой а код — с ведущим нулём`() {
        val state = ScanState(null)

        state.input(state.kcal, "1,2")
        state.input(state.barcode, "04")

        assertEquals("12", state.kcal.text)
        assertEquals("04", state.barcode.text)
    }

    /** Глаза идут по пачке сверху вниз, и «дальше» на клавиатуре — за ними. */
    @Test
    fun `дальше ведёт к следующему пустому числу`() {
        val state = ScanState(GTIN)
        state.input(state.fat, "5")

        state.startTyping(state.prot)
        state.typeNext()

        assertSame(state.carb, state.typing)
    }

    @Test
    fun `дальше с последнего числа возвращается к пропущенному`() {
        val state = ScanState(GTIN)
        state.input(state.fat, "5")
        state.input(state.carb, "3")

        state.startTyping(state.kcal)
        state.typeNext()

        assertSame(state.prot, state.typing)
    }

    /** Клетчатка необязательна, но на пачке она рядом с числами: пропустишь её — и уже не вспомнишь. */
    @Test
    fun `вписаны все числа — дальше ведёт к клетчатке`() {
        val state = filled()

        state.startTyping(state.kcal)
        state.typeNext()

        assertSame(state.fiber, state.typing)
    }

    /** Числа вписаны, а сохранить нельзя: без названия продукт потом не найти. */
    @Test
    fun `с пустой клетчатки дальше ведёт к названию`() {
        val state = filled()
        state.name.type("")

        state.startTyping(state.fiber)
        state.typeNext()

        assertSame(state.name, state.typing)
    }

    /** Калорий на пачке нет, только килоджоули: «дальше» не водит по кругу между двумя пустыми полями. */
    @Test
    fun `число оставили пустым — дальше с клетчатки к нему не возвращается`() {
        val state = ScanState(GTIN)
        state.input(state.prot, "16")
        state.input(state.fat, "5")
        state.input(state.carb, "3")

        state.startTyping(state.kcal)
        state.typeNext()
        assertSame(state.fiber, state.typing)
        state.typeNext()

        assertSame(state.name, state.typing)
    }

    @Test
    fun `клетчатки на пачке нет — дальше с пустой убирает клавиатуру`() {
        val state = filled()

        state.startTyping(state.fiber)
        state.typeNext()

        assertNull(state.typing)
    }

    @Test
    fun `заполнено всё — дальше убирает клавиатуру`() {
        val state = filled()
        state.input(state.fiber, "4,5")

        state.startTyping(state.kcal)
        state.typeNext()

        assertNull(state.typing)
    }

    /**
     * Клавиатуру убирают и мимо карточки — её же кнопкой, системным «назад». Фокус при этом
     * остаётся в поле, и карточка стояла свёрнутой до набора: кода и подсказок
     * не было, пока не тапнешь по кадру.
     */
    @Test
    fun `клавиатура ушла сама — набор окончен и карточка раскрыта`() {
        val state = filled()
        state.startTyping(state.kcal)
        state.onKeyboard(shown = true)

        state.onKeyboard(shown = false)

        assertNull(state.typing)
    }

    /** Тап в поле ставит его набираемым раньше, чем клавиатура успела выехать. */
    @Test
    fun `клавиатура ещё не выехала — поле остаётся набираемым`() {
        val state = ScanState(GTIN)
        state.onKeyboard(shown = false)

        state.startTyping(state.fiber)
        state.onKeyboard(shown = false)

        assertSame(state.fiber, state.typing)
    }

    // --- Сверка с БЖУ ---------------------------------------------------------------------

    /** 201 ккал при нулях: так не бывает, и хвалить такую карточку — врать человеку. */
    private fun unbalanced() = ScanState(GTIN).apply {
        name.type("Уксус")
        kcal.type("201")
        prot.type("0")
        fat.type("0")
        carb.type("0")
    }

    @Test
    fun `числа не сходятся — сохранить можно но кнопка говорит об этом прямо`() {
        val state = unbalanced()

        assertTrue(state.canSave)
        assertEquals("Числа не сходятся — всё равно сохранить", state.saveTitle)
        assertEquals("Всё верно — сохранить", filled().saveTitle)
    }

    @Test
    fun `числа не сходятся — персонажи не говорят что всё сошлось`() {
        val state = unbalanced()

        assertEquals(MascotMood.ASKING, state.line(Mascot.EGG).mood)
        assertEquals("Цифры не сходятся. Проверь, пожалуйста", state.line(Mascot.EGG).text)
        assertTrue(state.mascotLines().none { it.mood == MascotMood.DONE })
    }

    // --- Курсор при входе в поле ------------------------------------------------------------

    /**
     * Значение камеры чаще всего правят целиком. Без выделения курсор вставал в начало
     * поля: «стереть» ничего не стирало, а цифры уходили перед числом.
     */
    @Test
    fun `значение камеры при входе выделяется целиком`() {
        val state = ScanState(GTIN)
        state.onFrame(read(kcal = 250))

        assertEquals(TextRange(0, 3), state.kcal.focusSelection)
    }

    @Test
    fun `своё значение при входе дописывается с конца`() {
        val state = ScanState(GTIN)
        state.input(state.kcal, "25")

        assertEquals(TextRange(2), state.kcal.focusSelection)
    }

    // --- Кто что говорит -----------------------------------------------------------------

    /** Белки — Яйцо, жиры — Масло, углеводы — Зёрнышко: тот же, кто сидит в плитке дневника. */
    @Test
    fun `каждый ждёт своё а получив садится ждать остальных`() {
        val state = ScanState(GTIN)
        assertTrue(state.mascotLines().all { it.mood == MascotMood.ASKING })

        state.onFrame(read(prot = 1240))
        assertEquals(MascotMood.WAITING, state.line(Mascot.EGG).mood)
        assertEquals(MascotMood.ASKING, state.line(Mascot.BUTTER).mood)
        assertEquals(MascotMood.ASKING, state.line(Mascot.GRAIN).mood)
    }

    /** Персонажи говорят по одному: три облачка разом — три просьбы, и ни одну не дочитать над пачкой. */
    @Test
    fun `говорит один — первый кому чего-то не хватает а остальные молчат`() {
        val state = ScanState(GTIN)
        assertEquals(listOf(Mascot.EGG), state.speakers())

        state.onFrame(read(prot = 1240))
        assertEquals(listOf(Mascot.BUTTER), state.speakers())
        assertNull(state.line(Mascot.EGG).text, "своё получил — молчит: число стоит в поле карточки")

        state.onFrame(read(prot = 1240, fat = 500))
        assertEquals(listOf(Mascot.GRAIN), state.speakers())
    }

    @Test
    fun `камера не справилась — у кого пусто просят вписать у кого есть — ждут`() {
        var now = 0L
        val state = ScanState(GTIN) { now }
        state.onFrame(read(prot = 1240))
        now = 30_000
        state.tick()

        assertEquals(MascotMood.WAITING, state.line(Mascot.EGG).mood)
        assertEquals(MascotMood.TYPING, state.line(Mascot.BUTTER).mood)
        assertEquals(MascotMood.TYPING, state.line(Mascot.GRAIN).mood)
        assertEquals(listOf(Mascot.BUTTER), state.speakers())
    }

    /** Вписывают и тогда, когда камеры нет вовсе: «не вижу» и «не разгляжу» там — неправда, смотреть нечем. */
    @Test
    fun `вписать просят без слов о том что не видно`() {
        val state = ScanState(GTIN).apply { withoutCamera() }
        val said = mutableListOf<String>()
        said += state.mascotLines().mapNotNull { it.text }
        state.input(state.prot, "12")
        said += state.mascotLines().mapNotNull { it.text }
        state.input(state.fat, "5")
        said += state.mascotLines().mapNotNull { it.text }

        assertEquals(3, said.size, "по одной реплике на шаг")
        assertTrue(said.none { "виж" in it || "вид" in it || "разгл" in it }, said.toString())
    }

    /** Отказали в камере, а потом разрешили: читать снова есть чем, и просить «впиши» уже неправда. */
    @Test
    fun `камеру вернули — персонаж снова просит показать а не вписать`() {
        val state = ScanState(GTIN).apply { withoutCamera() }
        assertEquals(MascotMood.TYPING, state.line(Mascot.EGG).mood)

        state.cameraReturned()

        assertEquals(MascotMood.ASKING, state.line(Mascot.EGG).mood)
        assertNull(state.typing)
    }

    /** Клавиатура ушла — своей кнопкой или с поворотом планшета, — а показывать белки по-прежнему нечему. */
    @Test
    fun `без камеры и с убранной клавиатурой просят вписать а не показать`() {
        val state = ScanState(GTIN).apply { withoutCamera() }

        state.stopTyping()

        assertNull(state.typing)
        assertEquals(MascotMood.TYPING, state.line(Mascot.EGG).mood)
    }

    /** Кадры без распознавания идут один за другим: убранная клавиатура от следующего не выезжает. */
    @Test
    fun `распознавать нечем — убранную клавиатуру кадр не возвращает`() {
        val blind = LabelFrame(LabelReading.EMPTY, 0, available = false)
        val state = ScanState(GTIN).apply { onFrame(blind) }

        state.stopTyping()
        state.onFrame(blind)

        assertNull(state.typing)
    }

    /** Vision на iOS спотыкается и на одном кадре. Читает снова — и просить показать снова правда. */
    @Test
    fun `распознавание вернулось — убранная клавиатура возвращает камеру`() {
        val state = ScanState(GTIN).apply { onFrame(LabelFrame(LabelReading.EMPTY, 0, available = false)) }

        // Мыльный кадр не читали вовсе: он о распознавании ничего не говорит.
        state.onFrame(LabelFrame(LabelReading.EMPTY, 0, sharp = false))
        state.stopTyping()
        assertTrue(state.manual)

        state.onFrame(LabelFrame(LabelReading.EMPTY, 0))
        state.stopTyping()
        assertFalse(state.manual)
    }

    /** Взялся вписывать сам, а в камере отказали уже потом: показывать после этого тоже нечему. */
    @Test
    fun `камера пропала посреди набора — убранная клавиатура просьбу не меняет`() {
        val state = ScanState(GTIN).apply { startTyping(prot) }

        state.withoutCamera()
        state.stopTyping()

        assertTrue(state.manual)
    }

    /** Уже вписанное руками камера не отменяет: человек начал сам — ему и заканчивать. */
    @Test
    fun `камеру вернули после своих чисел — вписывать продолжают руками`() {
        val state = ScanState(GTIN).apply { withoutCamera() }
        state.input(state.prot, "12")

        state.cameraReturned()

        assertTrue(state.manual)
    }

    @Test
    fun `всё заполнено и сходится — проверить и сохранить просит одно Яйцо`() {
        val lines = filled().mascotLines()

        assertTrue(lines.all { it.mood == MascotMood.DONE })
        assertEquals(listOf(Mascot.EGG), filled().speakers())
    }

    /** 950 ккал не бывает — сохранять такое нельзя, и звать к этому персонажи не должны. */
    @Test
    fun `цифры не сходятся — Яйцо просит проверить сохранять никто не зовёт`() {
        val state = filled().apply { kcal.type("950") }

        assertEquals(MascotMood.ASKING, state.line(Mascot.EGG).mood)
        assertTrue(state.mascotLines().none { it.mood == MascotMood.DONE })
    }

    /** Калории — не макрос, своего персонажа у них нет; о них говорит Яйцо, староста. */
    @Test
    fun `остались одни калории — о них говорит Яйцо`() {
        val state = ScanState(GTIN).apply { name.type("Творог 5%") }
        state.onFrame(read(prot = 1600, fat = 500, carb = 300))

        assertTrue("калори" in state.line(Mascot.EGG).text.orEmpty())
    }

    @Test
    fun `осталось одно название — Яйцо спрашивает как называется продукт`() {
        val state = ScanState(GTIN)
        state.onFrame(read(kcal = 121, prot = 1600, fat = 500, carb = 300))

        assertEquals(MascotMood.ASKING, state.line(Mascot.EGG).mood)
        assertTrue("называ" in state.line(Mascot.EGG).text.orEmpty())
    }

    // --- Подсказка в панели ---------------------------------------------------------------

    @Test
    fun `подсказка учит наводить камеру пока камера читает и молчит когда всё готово`() {
        assertEquals(
            TABLE_HINT,
            panelHint(camera = true, answered = true, ocr = true, manual = false, numbersMissing = true),
        )
        assertNull(panelHint(camera = true, answered = true, ocr = true, manual = false, numbersMissing = false))
    }

    /** У сахара строк «Белки» и «Жиры» нет вовсе — и человек ищет, что вписать в поле, которого на пачке нет. */
    @Test
    fun `когда вписывают руками подсказка говорит про строку которой нет на пачке`() {
        assertEquals(
            "Если строки на пачке нет — впиши 0",
            panelHint(camera = true, answered = true, ocr = true, manual = true, numbersMissing = true),
        )
        // Камеры нет: вписать уже просит персонаж, подсказка его не повторяет.
        assertEquals(
            "Если строки на пачке нет — впиши 0",
            panelHint(camera = false, answered = true, ocr = true, manual = true, numbersMissing = true),
        )
    }

    /** Числа вписаны — про ноль больше не к месту, а название спрашивает Яйцо: подсказка его не повторяет. */
    @Test
    fun `числа есть — подсказка молчит название спрашивает Яйцо`() {
        assertNull(panelHint(camera = true, answered = true, ocr = true, manual = true, numbersMissing = false))
        assertNull(panelHint(camera = false, answered = true, ocr = true, manual = true, numbersMissing = false))
    }

    @Test
    fun `пока не ответили про камеру и когда распознавать нечем — подсказка говорит об этом`() {
        assertEquals(
            "Жду доступа к камере",
            panelHint(camera = false, answered = false, ocr = true, manual = false, numbersMissing = true),
        )
        assertEquals(
            "Распознать не выйдет — впиши числа с пачки",
            panelHint(camera = true, answered = true, ocr = false, manual = true, numbersMissing = true),
        )
    }

    // --- Нейросеть: второе мнение по этикетке ---------------------------------------------

    /** Творог 5%: 121 ккал, Б 16, Ж 5, У 3 — сходится по Этуотеру (64 + 45 + 12 = 121). */
    private val curd = ProductDraft(name = "Творог 5%", kcal100 = 121, prot100 = 1_600, fat100 = 500, carb100 = 300)

    @Test
    fun `камера восемь секунд без нового числа — зовут нейросеть и только раз`() {
        var now = 0L
        val state = ScanState(GTIN) { now }
        state.onFrame(read())

        now = 7_999
        state.tick()
        assertFalse(state.visionDue)

        now = 8_000
        state.tick()
        assertTrue(state.visionDue)

        state.onVision(null)
        assertFalse(state.visionDue)
        now = 30_000
        state.tick()
        assertFalse(state.visionDue)
    }

    @Test
    fun `камера дочитала всё — нейросеть не нужна`() {
        var now = 0L
        val state = ScanState(GTIN) { now }
        state.onFrame(read(kcal = 121, prot = 1_600, fat = 500, carb = 300))

        now = 9_000
        state.tick()

        assertFalse(state.visionDue)
    }

    @Test
    fun `без камеры нейросеть не зовут — смотреть ей не на что`() {
        var now = 0L
        val state = ScanState(GTIN) { now }
        state.withoutCamera()

        now = 9_000
        state.tick()

        assertFalse(state.visionDue)
    }

    @Test
    fun `нейросеть дописывает только пустые поля — прочитанное камерой и вписанное руками не трогает`() {
        val state = ScanState(GTIN)
        state.onFrame(read(prot = 1_240))
        state.fat.type("4")

        state.onVision(curd)

        assertEquals("12,4", state.prot.text)
        assertEquals("4", state.fat.text)
        assertEquals("121", state.kcal.text)
        assertEquals("3", state.carb.text)
        assertEquals("Творог 5%", state.name.text)
        // Камерой, а не руками: человек проверяет и при нужде переписывает.
        assertFalse(state.kcal.manual)
    }

    @Test
    fun `цифры нейросети не сходящиеся по Этуотеру в поля не встают`() {
        val state = ScanState(GTIN)

        state.onVision(curd.copy(kcal100 = 480))

        assertEquals(0, state.filledFields)
    }

    @Test
    fun `неполный ответ нейросети не встаёт — проверить его нечем`() {
        val state = ScanState(GTIN)

        state.onVision(curd.copy(carb100 = null))

        assertEquals("", state.kcal.text)
        assertEquals("", state.prot.text)
    }

    // --- Похожий продукт из справочника ---------------------------------------------

    private val curdReference = FoodCandidate(
        ref = FoodRef.Generic(7),
        displayName = "Творог 5%",
        nutriments = Nutriments(kcal100 = 121, prot100 = 1_600, fat100 = 500, carb100 = 300),
        servingG = null,
    )

    @Test
    fun `справочник ищется по названию в поле — без массы нетто`() {
        val state = ScanState(GTIN).apply { name.type("ТВОРОГ 5% Простоквашино 180 г") }

        assertEquals("ТВОРОГ 5% Простоквашино", state.nameQuery)
    }

    /** Поле заполняется, только когда кадры сошлись в названии, а искать можно уже по лучшему кандидату. */
    @Test
    fun `пока поле названия пустое ищется лучший кандидат с пачки`() {
        val state = ScanState(GTIN)

        state.onFrame(LabelFrame(LabelReading.EMPTY, 0, names = listOf("Масса нетто 180 г", "Творог 5% 180 г")))

        assertEquals("Творог 5%", state.nameQuery)
    }

    @Test
    fun `без названия справочник не ищется`() {
        assertNull(ScanState(GTIN).nameQuery)
    }

    /**
     * У пачки есть код — её дописывают до конца: так в базе появятся её код и числа. Похожий из
     * справочника увёл бы одним касанием, и код с цифрами пропали бы.
     */
    @Test
    fun `с кодом похожий не предлагается — пачку дописывают до конца`() {
        val state = ScanState(GTIN).apply { name.type("Творог 5%") }

        state.onMatch("Творог 5%", curdReference)

        assertNull(state.match)
    }

    /** Взять похожий — заменить им карточку: сначала спрашивают, иначе она пропадает непонятно куда. */
    @Test
    fun `похожий берётся только после подтверждения`() {
        val state = ScanState(null).apply { name.type("Творог 5%") }
        state.onMatch("Творог 5%", curdReference)

        state.askPick(curdReference)
        assertSame(curdReference, state.confirming)

        state.cancelPick()
        assertNull(state.confirming)
        assertSame(curdReference, state.match, "передумал — карточка и подсказка на месте")
    }

    @Test
    fun `похожий продукт предлагается пока таблица не дочитана`() {
        val state = ScanState(null).apply { name.type("Творог 5%") }

        state.onMatch("Творог 5%", curdReference)
        assertSame(curdReference, state.match)

        // Камера прочла таблицу — числа с пачки вернее справочных, и предлагать нечего.
        state.onFrame(read(kcal = 121, prot = 1_600, fat = 500, carb = 300))
        assertNull(state.match)
    }

    /** Название сменилось — ответ про прежнее уже не о той пачке. */
    @Test
    fun `ответ про прежнее название не предлагается`() {
        val state = ScanState(null).apply { name.type("Творог 5%") }
        state.onMatch("Творог 5%", curdReference)

        state.name.type("Кефир 1%")

        assertNull(state.match)
    }

    @Test
    fun `справочник ничего не нашёл — и предлагать нечего`() {
        val state = ScanState(null).apply { name.type("Творог 5%") }
        state.onMatch("Творог 5%", curdReference)

        state.onMatch("Творог 5%", null)

        assertNull(state.match)
    }

    /** Взятый похожий — не сохранение и не отказ: в разметке съёмки это свой исход. */
    @Test
    fun `взятый из справочника продукт виден в итоге съёмки`() {
        val state = ScanState(GTIN).apply { name.type("Творог 5% Простоквашино") }

        state.onPicked(curdReference)

        assertTrue(state.outcome(saved = false).startsWith("взят похожий из справочника «Творог 5%»"))
    }

    // --- Недостающий макрос по калориям ----------------------------------------------------

    /**
     * Калории — 4 на грамм белка и углеводов, 9 на грамм жира. Есть калории и два макроса —
     * третий не надо выпрашивать у человека: коктейль 83 ккал, белки 10, жиры 2,5 — углеводов 5,1.
     */
    @Test
    fun `углеводы которых не видно считаются по калориям`() {
        val state = ScanState(GTIN).apply { name.type("Коктейль") }
        state.onFrame(read(kcal = 83, prot = 1000, fat = 250))

        assertEquals("5,1", state.carb.text)
        assertFalse(state.carb.manual)
        assertTrue(state.missing.isEmpty())
        assertNull(state.warning)
        assertTrue(state.canSave)
    }

    @Test
    fun `так же считаются белки и жиры`() {
        val protless = ScanState(GTIN).apply { onFrame(read(kcal = 83, fat = 250, carb = 510)) }
        assertEquals("10", protless.prot.text)

        val fatless = ScanState(GTIN).apply { onFrame(read(kcal = 83, prot = 1000, carb = 510)) }
        assertEquals("2,5", fatless.fat.text)
    }

    /** Персонаж не выдаёт посчитанное за прочитанное: человек сверит его с пачкой. */
    @Test
    fun `посчитанное по калориям персонаж так и называет`() {
        val state = ScanState(GTIN).apply { onFrame(read(kcal = 83, prot = 1000, fat = 250)) }
        assertEquals(listOf(Mascot.EGG), state.speakers(), "сначала то, чего не хватает, — название")

        // Всё на месте, но о посчитанном промолчать нельзя: слово у Зёрнышка, а не «всё верно» у Яйца.
        state.name.type("Кефир")
        assertEquals(listOf(Mascot.GRAIN), state.speakers())
        val grain = state.line(Mascot.GRAIN).text.orEmpty()
        assertTrue("5,1" in grain)
        assertTrue("калори" in grain)
    }

    /** Пока недостаёт двух макросов, считать нечего: одно уравнение, два неизвестных. */
    @Test
    fun `без двух макросов ничего не считается`() {
        val state = ScanState(GTIN).apply { onFrame(read(kcal = 83, prot = 1000)) }

        assertTrue(state.isMissing(state.fat))
        assertTrue(state.isMissing(state.carb))
    }

    /** Отрицательных углеводов не бывает: такие числа — ошибка чтения, и подставлять нечего. */
    @Test
    fun `невозможный результат не подставляется`() {
        val state = ScanState(GTIN).apply { onFrame(read(kcal = 40, prot = 1000, fat = 500)) }

        assertTrue(state.isMissing(state.carb))
    }

    /** Калории поправили — посчитанное идёт за ними; стало невозможным — уходит. */
    @Test
    fun `посчитанное идёт за калориями`() {
        val state = ScanState(null)
        state.input(state.prot, "10")
        state.input(state.fat, "2,5")
        state.input(state.kcal, "83")
        assertEquals("5,1", state.carb.text)

        state.input(state.kcal, "123")
        assertEquals("15,1", state.carb.text)

        state.input(state.kcal, "12")
        assertTrue(state.isMissing(state.carb))
        assertNull(state.carb.rejected)
    }

    /** Вписанное человеком и прочитанное камерой важнее посчитанного. */
    @Test
    fun `вписанное руками и прочитанное камерой посчитанное не перебивает`() {
        val typed = ScanState(GTIN).apply { onFrame(read(kcal = 83, prot = 1000, fat = 250)) }
        typed.input(typed.carb, "6")
        typed.input(typed.kcal, "90")
        assertEquals("6", typed.carb.text)

        val read = ScanState(GTIN).apply { onFrame(read(kcal = 83, prot = 1000, fat = 250)) }
        read.onFrame(read(kcal = 83, prot = 1000, fat = 250, carb = 480))
        assertEquals("4,8", read.carb.text)
        assertTrue("калори" !in read.line(Mascot.GRAIN).text.orEmpty())
    }

    @Test
    fun `посчитанное по калориям видно в итоге съёмки`() {
        val state = ScanState(GTIN).apply { onFrame(read(kcal = 83, prot = 1000, fat = 250)) }

        assertTrue("У: 5,1 (по калориям)" in state.outcome(saved = true))
    }

    private companion object {
        const val GTIN = "4607001771234"
        const val TABLE_HINT = "Держи таблицу КБЖУ в рамке — или нажми на поле и впиши"
    }
}
