package n7.kcalai.feature.scanner

import n7.kcalai.model.KCAL_PER_CARB
import n7.kcalai.model.KCAL_PER_FAT
import n7.kcalai.model.KCAL_PER_PROT
import n7.kcalai.model.formatCentigrams
import n7.kcalai.model.parseCentigrams
import androidx.compose.runtime.Stable
import n7.kcalai.model.needsShortName
import n7.kcalai.model.shortNameShown
import n7.kcalai.model.shortNameToSave
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextRange
import kotlin.math.roundToInt
import kotlin.time.TimeSource
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.Nutriments
import n7.kcalai.model.ProductDraft
import n7.kcalai.repositories.BarcodeValidator
import n7.kcalai.repositories.LabelReading
import n7.kcalai.repositories.NutrimentValidator

/**
 * Одно поле карточки продукта.
 *
 * Три состояния вместо двух, и третье — главное. Поле может быть пустым, может
 * быть заполнено распознаванием, а может быть заполнено человеком; в последнем
 * случае камера в него больше не пишет. Без этого разделения набранное руками
 * затирал бы следующий же кадр — ровно в тот момент, когда человек решил, что
 * камера ошибается, и взялся печатать сам.
 *
 * [rejected] — прочитанное камерой, которое человек поправил или стёр. Помнить это
 * обязательно: камера продолжает видеть ту же пачку и через секунду предложит то же
 * значение снова, и стирать его было бы бесполезно.
 */
@Stable
internal class ScanField(initial: String = "", manual: Boolean = false) {

    var text by mutableStateOf(initial)
        private set

    /** Значение набрано человеком — распознавание его не трогает. */
    var manual by mutableStateOf(manual)
        private set

    /** Значение камеры, которое человек отверг. Видно снаружи: это прямая разметка ошибки разбора. */
    var rejected by mutableStateOf<String?>(null)
        private set

    /** Распознавание предлагает значение. Молча уступает человеку — и отвергнутому. */
    fun offer(value: String?) {
        if (manual || value.isNullOrEmpty() || value == rejected) return
        text = value
    }

    fun type(input: String) {
        if (!manual && text.isNotEmpty() && input != text) rejected = text
        text = input
        // Пустое поле снова отдаётся камере: стереть всё и уйти — это не «я ввёл
        // пустоту», а «я передумал вводить». Тупика из-за этого быть не должно.
        manual = input.isNotEmpty()
    }

    val filled: Boolean get() = text.isNotEmpty()

    /** Предложенное убрать — пока его не поправил человек. Отвергнутым оно от этого не становится. */
    fun withdraw() {
        if (!manual) text = ""
    }

    /**
     * Что выделить при входе в поле. Значение камеры чаще всего правят целиком — оно
     * выделяется, и первая же цифра его заменяет. Своё дописывают — курсор в конец.
     * Без этого курсор вставал в начало: «стереть» не стирало, а цифры уходили вперёд числа.
     */
    val focusSelection: TextRange
        get() = if (manual) TextRange(text.length) else TextRange(0, text.length)
}

/**
 * Состояние экрана съёмки.
 *
 * Экран стал карточкой продукта, которую заполняет камера, а не окном, после
 * которого открывается форма. Поэтому состояние живёт здесь целиком: и то, что
 * пришло из кадров, и то, что поправил человек.
 */
@Stable
internal class ScanState(
    initialGtin: String?,
    /** Название, под которым пачку знает сеть, хоть и без КБЖУ. Камера его не перебивает. */
    val initialName: String? = null,
    /** Миллисекунды с открытия карточки. Свои, а не системные: тест двигает их сам. */
    private val clock: () -> Long = monotonicClock(),
) {

    val name = ScanField().apply { offer(initialName) }

    /** Короткое имя для ленты, как его вписал человек; `null` — не трогал, поле предлагает его само. */
    var shortName by mutableStateOf<String?>(null)

    /** Название длиннее строки ленты — под ним спрашивается короткое имя. */
    val needsShortName: Boolean get() = needsShortName(name.text)

    val shortNameShown: String get() = shortNameShown(name.text, shortName)

    /** Короткое имя к сохранению; `null` — поля нет или оно пустое. */
    val savedShortName: String? get() = shortNameToSave(name.text, shortName)
    val kcal = ScanField()
    val prot = ScanField()
    val fat = ScanField()
    val carb = ScanField()

    /**
     * Клетчатка — необязательная: на многих пачках её строки нет. Пустое поле — «неизвестно»,
     * а не ноль; камера её не читает, вписывает человек. Поэтому её нет ни в [numberFields],
     * ни в [missing]: просьбы вписать и сохранение её не ждут.
     */
    val fiber = ScanField()

    /**
     * Код, с промаха которого пришли, считается введённым человеком: он его
     * отсканировал сам, и подменять его случайно пойманным в кадре чужим кодом
     * с соседней пачки нельзя.
     */
    val barcode = ScanField(initialGtin.orEmpty(), manual = initialGtin != null)

    /** Карточка открылась с промаха скана: товара нет ни в одной базе. */
    val fromMiss: Boolean = initialGtin != null

    /**
     * Числа в порядке строк этикетки: белки, жиры, углеводы — и калории.
     * В этом порядке их и вписывают: глаза идут по пачке сверху вниз.
     */
    val numberFields: List<ScanField> get() = listOf(prot, fat, carb, kcal)

    /**
     * Камера не справилась — персонажи просят вписать руками. Или человек сам
     * взялся вписывать числа: тогда просьба та же, а камера по-прежнему читает.
     */
    var manual by mutableStateOf(false)
        private set

    /**
     * Поле, которое сейчас набирают: в нём фокус и над ним клавиатура телефона.
     * `null` — клавиатуры нет, читает камера. Камера в это поле не пишет.
     */
    var typing by mutableStateOf<ScanField?>(null)
        private set

    /** Когда в последний раз заполненных полей прибавилось — с камеры или руками. */
    private var calmSince = clock()
    private var lastFilled = 0

    /** С какого кадра камера мылит без перерыва. `null` — последний кадр резкий. */
    private var blurSince: Long? = null

    /**
     * Пора ли просить вписать руками. Зовётся раз в секунду, пока карточка открыта.
     *
     * Двадцать секунд — без нового числа, а не с открытия карточки: камеру, которая
     * читает медленно, но читает, не перебивают. Мыло — раньше: распознавание мыльный
     * кадр пропускает, и шесть секунд одного мыла значат, что ждать нечего.
     */
    fun tick() {
        noteProgress()
        // Человек сам что-то набирает — название, например: ему не до просьб.
        if (manual || typing != null) return
        firstMissingNumber() ?: return
        val now = clock()
        // Смотреть нейросети есть на что, только когда камера отдала хоть кадр.
        if (!visionAsked && seen > 0 && now - calmSince >= VISION_MS) {
            visionAsked = true
            visionDue = true
        }
        val stalled = now - calmSince >= STALL_MS
        val blurred = blurSince?.let { now - it >= BLUR_MS } ?: false
        // Только просьба, и поле не занимается. Человек в этот момент целится в таблицу:
        // клавиатура закрыла бы ему кадр, а в набираемое поле камера не пишет — то есть
        // именно то число, которое она дочитывала, уже не встало бы никогда.
        if (stalled || blurred) manual = true
    }

    /**
     * Пора спросить нейросеть: камера смотрит, а числа не прибавляются.
     *
     * Раньше, чем просьба вписать руками, — у той двадцать секунд, у этой восемь:
     * модель за пару секунд читает этикетку целиком, и если прочтёт, человеку
     * останется только проверить. Один раз на карточку: второй ответ той же
     * модели по той же пачке ничего нового не скажет.
     */
    var visionDue by mutableStateOf(false)
        private set

    private var visionAsked = false

    /**
     * Что нейросеть прочла на этикетке. `null` — не прочла или её нет.
     *
     * Её цифры — такое же предложение, как у камеры, и встают только в пустые
     * поля: прочитанное голосованием кадров и вписанное руками надёжнее. И только
     * все четыре разом и сходящиеся по Этуотеру — иначе проверить их нечем,
     * а неправдоподобное число в поле хуже пустого.
     */
    fun onVision(draft: ProductDraft?) {
        visionDue = false
        visionAsked = true
        draft ?: return

        val kcal = draft.kcal100 ?: return
        val numbers = Nutriments(kcal, draft.prot100 ?: return, draft.fat100 ?: return, draft.carb100 ?: return)
        val check = NutrimentValidator.check(numbers)
        if (!check.valid || check.warning != null) return

        offerEmpty(this.kcal, kcal.toString())
        offerEmpty(prot, formatCentigrams(numbers.prot100))
        offerEmpty(fat, formatCentigrams(numbers.fat100))
        offerEmpty(carb, formatCentigrams(numbers.carb100))
        draft.name?.trim()?.takeIf(String::isNotEmpty)?.let { offerEmpty(name, it) }
        noteProgress()
    }

    private fun offerEmpty(field: ScanField, value: String?) {
        if (!field.filled) offer(field, value)
    }

    /** Читать с пачки нечем: просьба «покажи» была бы неправдой, сколько клавиатуру ни убирай. */
    private var blind = false

    /** Камеры нет или распознавать нечем — просить вписать сразу. */
    fun withoutCamera() {
        blind = true
        if (manual) return
        manual = true
        typing = firstMissingNumber()
    }

    /**
     * Камеру разрешили после отказа: читать снова есть чем. Пока человек ничего не вписал,
     * карточка возвращается к съёмке; начал сам — ему и заканчивать.
     */
    fun cameraReturned() {
        blind = false
        if (!manual || numberFields.any { it.filled }) return
        manual = false
        typing = null
    }

    /** Поле в фокусе. Число — значит, человек взялся вписывать сам. */
    fun startTyping(field: ScanField) {
        typing = field
        if (field in numberFields) manual = true
    }

    /**
     * Клавиатура убрана: человек хочет ещё раз камерой. Она получает свои двадцать
     * секунд заново — иначе просьба вернулась бы через мгновение. Нет камеры — просьба
     * вписать остаётся: показывать нечему.
     */
    fun stopTyping() {
        typing = null
        manual = blind
        calmSince = clock()
        blurSince = null
    }

    /** Клавиатура на экране: по ней «ещё выезжает» отличается от «убрали». */
    private var keyboardShown = false

    /**
     * Клавиатура показалась или ушла. Уходит она и мимо карточки — своей кнопкой, системным
     * «назад»: фокус при этом остаётся в поле, и карточка стояла свёрнутой до набора —
     * без кода и подсказок. Ушла — набор окончен, как и по тапу в кадр.
     */
    fun onKeyboard(shown: Boolean) {
        if (keyboardShown && !shown && typing != null) stopTyping()
        keyboardShown = shown
    }

    /** Ввод с клавиатуры. Числа держат свою форму, см. [clean]. */
    fun input(field: ScanField, text: String) {
        field.type(numberKind(field)?.clean(text) ?: text)
        noteProgress()
    }

    /**
     * «Дальше» на клавиатуре: глаза идут по пачке сверху вниз, и фокус — за ними,
     * к следующему пустому числу. Числа кончились — к пустой клетчатке: она на пачке рядом с ними,
     * а нет её — ещё раз «дальше». С неё к числам уже не возвращает: оставленное пустым водило бы
     * по кругу. Потом к названию: без него не сохранить. Дальше некуда — клавиатура уходит.
     */
    fun typeNext() {
        val current = numberFields.indexOf(typing)
        val ahead = numberFields.drop(current + 1) + numberFields.take(current + 1)
        val next = ahead.firstOrNull { typing !== fiber && it !== typing && isMissing(it) }
            ?: fiber.takeIf { it !== typing && !it.filled }
            ?: name.takeIf { it !== typing && it.text.isBlank() }
        if (next != null) typing = next else stopTyping()
    }

    /** Как вписывается поле. `null` — название: это текст, а не число. */
    fun numberKind(field: ScanField): NumberKind? = when (field) {
        kcal -> NumberKind.KCAL
        barcode -> NumberKind.CODE
        prot, fat, carb, fiber -> NumberKind.GRAMS
        else -> null
    }

    /** Число с этикетки, которого ещё нет. */
    fun isMissing(field: ScanField): Boolean =
        if (field === kcal) field.text.toIntOrNull() == null else parseCentigrams(field.text) == null

    private fun firstMissingNumber(): ScanField? = numberFields.firstOrNull(::isMissing)

    /**
     * Макрос, посчитанный по калориям, и что в него вписано. `null` — такого нет.
     * Текст держится рядом: камера или человек его переписали — посчитанным он быть перестал.
     */
    private var derived by mutableStateOf<Pair<ScanField, String>?>(null)

    /** Значение в поле не прочитано и не вписано, а посчитано по калориям. */
    fun isDerived(field: ScanField): Boolean = derived?.let { (f, text) -> f === field && f.text == text } == true

    /**
     * Недостающий макрос — из калорий: 4 ккал на грамм белка и углеводов, 9 на грамм жира.
     *
     * Строку углеводов на пачке часто не видно — под сгибом, в блике, — а калории
     * и два других макроса уже есть, и уравнение решается без человека. Посчитанное —
     * предложение, как у камеры: прочитанное и вписанное его перебивают, а за
     * калориями оно идёт само. Невозможное (меньше нуля, больше ста грамм) не подставляется.
     */
    private fun deriveMissing() {
        val held = derived?.first?.takeIf(::isDerived)
        if (held == null) derived = null
        val macros = listOf(prot to KCAL_PER_PROT, fat to KCAL_PER_FAT, carb to KCAL_PER_CARB)
        val open = macros.filter { (f, _) -> f === held || isMissing(f) }
        val value = open.singleOrNull()?.let { (target, perGram) ->
            val kcal = kcal.text.toIntOrNull() ?: return@let null
            val known = macros.filter { it.first !== target }.sumOf { (f, k) -> parseCentigrams(f.text)!! * k }
            // В сотых грамма, округлено до десятой: так его и печатают на пачке.
            val centigrams = ((kcal * 100 - known).toDouble() / perGram / 10).roundToInt() * 10
            val others = macros.filter { it.first !== target }.sumOf { (f, _) -> parseCentigrams(f.text)!! }
            target to centigrams.takeIf { it >= 0 && it + others <= 100 * 100 }
        }
        if (held != null && (value == null || value.first !== held || value.second == null)) {
            held.withdraw()
            derived = null
        }
        val (target, centigrams) = value ?: return
        val text = centigrams?.let(::formatCentigrams) ?: return
        if (target === typing) return
        target.offer(text)
        if (target.text == text) derived = target to text
    }

    private fun noteProgress() {
        deriveMissing()
        val filled = filledFields
        if (filled != lastFilled) {
            lastFilled = filled
            calmSince = clock()
        }
    }

    var frame by mutableStateOf(LabelFrame(LabelReading.EMPTY, 0))
        private set

    /**
     * Сколько кадров прошло через распознавание.
     *
     * Не то же, что окно согласия: то держит последние восемь и стоит на восьми.
     * Здесь нужен растущий счётчик — он единственное на экране, что доказывает,
     * что съёмка идёт, пока ни одно значение ещё не набралось.
     */
    var seen by mutableIntStateOf(0)
        private set

    /**
     * По чему искать пачку в справочнике: название в поле, а пока его нет —
     * лучший кандидат с пачки. Поле заполняется, только когда кадры сошлись,
     * а искать можно и по догадке: найденное всё равно лишь предлагается.
     */
    val nameQuery: String? get() = LabelNameQuery.pick(listOf(name.text) + nameChoices)

    /** Что нашёл справочник и по какому запросу. Запрос держится рядом: ответ мог опоздать. */
    private var matched by mutableStateOf<Pair<String, FoodCandidate>?>(null)

    fun onMatch(query: String, found: FoodCandidate?) {
        matched = found?.let { query to it }
    }

    /**
     * Похожий продукт из справочника — предложение, а не подстановка.
     *
     * Его числа в поля не встают никогда: это числа другого продукта, и сохранить
     * их под кодом этой пачки значило бы отправить в общую базу выдумку. Взять его
     * можно только целиком, тапом, — и тогда сохраняется не новый продукт, а запись
     * справочного. Пока таблица не дочитана: числа с самой пачки вернее любых похожих.
     * Ответ про прежнее название не показывается — он уже не о той пачке.
     *
     * У пачки с кодом похожего нет вовсе: её дописывают до конца, и в базе появятся её код и числа.
     * Похожий увёл бы одним касанием, и они пропали бы.
     */
    val match: FoodCandidate?
        get() = matched?.takeIf { (query, _) -> gtin == null && query == nameQuery && missing.isNotEmpty() }?.second

    /**
     * Похожий, который просят взять, — ждёт подтверждения: он заменит карточку, и без вопроса
     * она пропадала бы непонятно куда. `null` — ничего не спрашивают.
     */
    var confirming by mutableStateOf<FoodCandidate?>(null)
        private set

    fun askPick(candidate: FoodCandidate) {
        confirming = candidate
    }

    fun cancelPick() {
        confirming = null
    }

    /** Взятый вместо заведения похожий — свой исход съёмки, см. [outcome]. */
    private var picked by mutableStateOf<FoodCandidate?>(null)

    fun onPicked(candidate: FoodCandidate) {
        confirming = null
        picked = candidate
    }

    /** Человек нажал «Сохранить». Нужно диагностике: см. [outcome]. */
    var saved by mutableStateOf(false)
        private set

    fun onSaved() {
        saved = true
    }

    /** Голоса по ключам. Считается один раз на кадр: [progress] зовут по десятку раз на перерисовку. */
    private var votes by mutableStateOf<Map<String, LabelConsensus.Field>>(emptyMap())

    fun onFrame(next: LabelFrame) {
        frame = next
        if (next.available) seen++ else withoutCamera()
        // Прочитан хоть один резкий кадр — читать есть чем: осечка была разовой.
        if (next.available && next.sharp) blind = false
        blurSince = if (next.sharp) null else blurSince ?: clock()

        val fields = next.fields.toMap()
        votes = fields

        // В поля уходит только набранное голосами, и берётся оно у самого
        // голосования, а не из черновика кадра. Черновик, пока четвёрка
        // не сошлась целиком, показывает последний кадр как есть — и когда
        // человек уже отвёл камеру на полку, это ценник «2.49 5.53», разобранный
        // арифметикой. Поле белков при этом всё ещё считалось набранным:
        // три кадра с этикетки из окна не ушли, — и в него уезжало 5,5 с ценника
        // вместо нуля, за который кадры голосовали.
        offer(kcal, fields["ккал"]?.settledValue?.toString())
        offer(prot, fields["Б"]?.settledValue?.let(::formatCentigrams))
        offer(fat, fields["Ж"]?.settledValue?.let(::formatCentigrams))
        offer(carb, fields["У"]?.settledValue?.let(::formatCentigrams))

        // Название не пересматривается на каждом кадре, в отличие от чисел,
        // и это не мелочь, а разница в природе величины. Числа на этикетке
        // напечатаны в одной таблице: пока камера смотрит на пачку, она видит
        // их все и голосует за них разом. Название же стоит на другой стороне
        // упаковки, и как только человек переводит камеру на таблицу, окно
        // согласия за пять секунд забывает его целиком — а голоса набирает
        // то, что осталось в кадре: «Масса», «Хранить», обрывок состава.
        // Прочитанное название так затиралось служебной надписью ровно в тот
        // момент, когда человек уводил камеру, чтобы дочитать КБЖУ.
        //
        // Поэтому первое подтверждённое остаётся. Человек не заперт: поле можно
        // переписать, а чипсы под ним держат остальных кандидатов — включая тот,
        // что камера видит прямо сейчас.
        if (!name.filled) offer(name, next.name)
        noteProgress()
    }

    /**
     * В поле, которое сейчас набирают, камера не пишет вовсе. Камера прочла «5,5»,
     * человек стёр — и следующий же кадр вписывал «5,5» обратно: стёртое поле
     * снова считалось свободным.
     */
    private fun offer(field: ScanField, value: String?) {
        if (field !== typing) field.offer(value)
    }

    fun onBarcode(code: String) {
        offer(barcode, code)
    }

    fun progress(key: String): Float = when {
        field(key).manual -> 1f
        field(key).filled -> 1f
        else -> votes[key]?.progress ?: 0f
    }

    private fun field(key: String): ScanField = when (key) {
        "ккал" -> kcal
        "Б" -> prot
        "Ж" -> fat
        else -> carb
    }

    /** Названия-кандидаты с пачки, уже отсортированные голосованием кадров. */
    val nameChoices: List<String> get() = frame.names

    val nutriments: Nutriments?
        get() = kcal.text.toIntOrNull()?.let {
            // Пустой макрос здесь — ноль, но только ради проверки на лету:
            // «950 ккал» или «120 г белка» должны краснеть сразу, не дожидаясь
            // остальных чисел. Сохранить с пустыми не даёт [canSave].
            Nutriments(
                kcal100 = it,
                prot100 = parseCentigrams(prot.text) ?: 0,
                fat100 = parseCentigrams(fat.text) ?: 0,
                carb100 = parseCentigrams(carb.text) ?: 0,
                fiber100 = parseCentigrams(fiber.text),
            )
        }

    val check get() = nutriments?.let(NutrimentValidator::check)

    /**
     * Числа с этикетки, которых ещё нет: камера их не прочла, человек не вписал.
     *
     * Пустое поле — не ноль. Раньше продукт сохранялся с одними калориями, а
     * недочитанные белки, жиры и углеводы молча становились нулями и потом врали
     * в дневнике. Ноль, вписанный руками, — ответ: у масла белков и правда нет.
     */
    val missing: List<String>
        get() = buildList {
            if (kcal.text.toIntOrNull() == null) add("калории")
            if (parseCentigrams(prot.text) == null) add("белки")
            if (parseCentigrams(fat.text) == null) add("жиры")
            if (parseCentigrams(carb.text) == null) add("углеводы")
        }

    /**
     * Замечание сверки по Этуотеру — когда есть что сверять.
     *
     * Пока числа вписаны не все, «выходит 0 ккал, а указано 121» — не замечание,
     * а упрёк человеку, который ещё не дописал.
     */
    val warning: String? get() = check?.warning?.takeIf { missing.isEmpty() }

    /** Код уходит в сохранение только пройдя контрольную цифру. */
    val gtin: String? get() = BarcodeValidator.normalize(barcode.text)

    /** Название нельзя ни вычислить, ни проверить, числа — только прочесть или вписать. */
    val canSave: Boolean get() = name.text.isNotBlank() && missing.isEmpty() && check?.valid == true

    /**
     * Что написано на кнопке сохранения.
     *
     * С упаковкой мы не спорим: у водки и правда нули при двухстах калориях. Но и «всё
     * верно» там, где калории не бьются с БЖУ, не говорим — решает человек, глядя на пачку.
     */
    val saveTitle: String
        get() = if (warning == null) "Всё верно — сохранить" else "Числа не сходятся — всё равно сохранить"

    /**
     * Сколько из пяти полей заполнено: название и четыре числа с этикетки.
     *
     * Штрихкод не считается: он необязателен, а после промаха скана заполнен
     * с самого начала — засчитай его, и пустая карточка считалась бы начатой.
     */
    val filledFields: Int
        get() = listOf(kcal, prot, fat, carb, name).count { it.filled }

    /** Код, с которым карточка открылась: он был до неё и потерей не считается. */
    private val initialBarcode = initialGtin.orEmpty()

    /**
     * Есть ли что терять, если закрыть карточку.
     *
     * Закрыть — одно касание «назад», а заполнить — минута с пачкой в руке:
     * камера набирала голоса кадр за кадром, человек дописывал то, что она
     * не прочла. Пока всё это есть, закрытие сначала спрашивает.
     */
    val hasDraft: Boolean
        get() = listOf(kcal, prot, fat, carb, fiber).any { it.filled } ||
            (name.filled && name.text != initialName) ||
            (barcode.filled && barcode.text != initialBarcode)

    /** Сколько полей заполнила камера, а не человек, — для отклика ладони. */
    val cameraFilled: Int
        get() = listOf(kcal, prot, fat, carb, name, barcode).count { it.filled && !it.manual && !isDerived(it) }

    /**
     * Чем кончилась съёмка — последняя и самая ценная строка диагностики.
     *
     * Кадры показывают, что видел распознаватель. Эта строка показывает, где он
     * ошибся: рядом стоит то, что предложила камера, и то, что человек оставил
     * в поле. Расхождение и есть готовая разметка — по ней правится разбор,
     * а без неё остаётся гадать, почему съёмку бросили.
     */
    fun outcome(saved: Boolean): String = buildString {
        val taken = picked
        append(
            when {
                saved -> "сохранено"
                taken != null -> "взят похожий из справочника «${taken.displayName}»"
                else -> "закрыто без сохранения"
            }
        )
        line("название", name)
        line("ккал", kcal)
        line("Б", prot)
        line("Ж", fat)
        line("У", carb)
        line("Кл", fiber)
        line("код", barcode)
    }

    private fun StringBuilder.line(label: String, field: ScanField) {
        if (!field.filled && field.rejected == null) return

        append("\n ").append(label).append(": ")
        append(field.text.ifEmpty { "—" })
        append(
            when {
                // Самый интересный случай: камера прочитала своё, человек стёр
                // и написал другое. Здесь виден и её ответ, и верный.
                field.rejected != null && field.manual ->
                    " (руками, камера читала «${field.rejected}»)"
                field.rejected != null -> " (стёрто, камера читала «${field.rejected}»)"
                field.manual -> " (руками)"
                isDerived(field) -> " (по калориям)"
                else -> " (камера)"
            }
        )
    }

    companion object {
        /** Сколько ждать нового числа с камеры, прежде чем просить вписать руками. */
        const val STALL_MS = 20_000L

        /** Сколько терпеть мыло подряд: дольше — камера не наведётся сама. */
        const val BLUR_MS = 6_000L

        /** Сколько ждать нового числа с камеры, прежде чем спросить нейросеть. */
        const val VISION_MS = 8_000L
    }
}

/** Часы карточки: с нуля в момент, когда она открылась. */
private fun monotonicClock(): () -> Long {
    val start = TimeSource.Monotonic.markNow()
    return { start.elapsedNow().inWholeMilliseconds }
}

/**
 * Состояние переживает поворот экрана.
 *
 * Не роскошь: съёмка идёт с пачкой в руках, телефон в ней же, и случайный
 * поворот, стирающий набранное вручную, обесценивает всю затею.
 */
@Composable
internal fun rememberScanState(initialGtin: String?, initialName: String? = null): ScanState =
    rememberSaveable(initialGtin, initialName, saver = ScanStateSaver) { ScanState(initialGtin, initialName) }

private val ScanStateSaver: Saver<ScanState, Any> = listSaver(
    save = { state ->
        listOf(
            state.name.text, state.kcal.text, state.prot.text,
            state.fat.text, state.carb.text, state.barcode.text,
            state.initialName.orEmpty(), state.fiber.text,
        )
    },
    restore = { saved ->
        ScanState(
            initialGtin = saved.getOrNull(5)?.takeIf { it.isNotEmpty() },
            initialName = saved.getOrNull(6)?.takeIf { it.isNotEmpty() },
        ).apply {
            // Восстановленное считается набранным человеком: после поворота
            // камера начнёт читать заново, и затирать пережившее поворот нельзя.
            name.type(saved[0])
            kcal.type(saved[1])
            prot.type(saved[2])
            fat.type(saved[3])
            carb.type(saved[4])
            fiber.type(saved.getOrNull(7).orEmpty())
        }
    },
)

