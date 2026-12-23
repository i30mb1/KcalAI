package n7.kcalai.feature.diary

import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import n7.kcalai.model.exactCentigrams
import n7.kcalai.model.parseCentigrams
import n7.kcalai.model.MascotLine
import n7.kcalai.model.NAME_DISH_LINE
import n7.kcalai.model.DishPart
import androidx.compose.runtime.mutableStateListOf
import n7.kcalai.model.plus
import n7.kcalai.model.NutrimentTotals
import n7.kcalai.model.formatGrams
import n7.kcalai.model.Dish
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.database.feedName
import n7.kcalai.database.fiber
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.totals
import n7.kcalai.model.FoodRef
import n7.kcalai.model.GoalMacros
import n7.kcalai.model.Mascot
import n7.kcalai.model.MealType
import n7.kcalai.model.Nutriments
import n7.kcalai.model.needsShortName
import n7.kcalai.model.shortNameShown
import n7.kcalai.model.Sex
import n7.kcalai.model.formatCentigrams
import n7.kcalai.model.parseFoodRef
import n7.kcalai.model.portionFiber
import n7.kcalai.model.FiberTotal
import n7.kcalai.model.suggestedFiber
import n7.kcalai.model.title
import n7.kcalai.personal.TdeeEstimate
import n7.kcalai.ui.CapsLabel
import n7.kcalai.ui.KcalChip
import androidx.compose.foundation.layout.widthIn
import n7.kcalai.ui.ChipNumbers
import n7.kcalai.ui.KcalShapes
import n7.kcalai.ui.KcalTheme
import n7.kcalai.ui.Macro
import n7.kcalai.ui.MacroColors
import n7.kcalai.ui.SproutIcon
import n7.kcalai.ui.Unfold
import n7.kcalai.ui.WideButton
import n7.kcalai.ui.digitKeyboard
import n7.kcalai.ui.filterInput
import n7.kcalai.ui.rememberExternalTextField
import n7.kcalai.ui.swapPages
import n7.kcalai.ui.colors
import n7.kcalai.ui.letter
import n7.kcalai.ui.mascot.mascot
import n7.kcalai.ui.tileLabel

/**
 * Цель на день: белки, жиры и углеводы. Калории из них складываются сами.
 *
 * Отдельного поля калорий нет: оно давало сохранить невозможное, «200 ккал и 120 г
 * белка», хотя 120 г белка — это уже 480 ккал. Нет и подписей с пояснениями: макрос
 * узнаётся по персонажу, как в шапке, а итог крупно стоит сверху.
 *
 * Клавиатура не выскакивает сама: шит открывают посмотреть не реже, чем править,
 * и она закрывала бы половину экрана. Курсор встаёт, когда по полю тапнули.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoalSheet(
    goal: DailyGoalEntity?,
    tdee: TdeeEstimate?,
    lastWeightGrams: Int?,
    /** [fiber] `null` — своей цели клетчатки нет, считается по калориям. */
    onConfirm: (kcal: Int, prot: Int, fat: Int, carb: Int, fiber: Int?) -> Unit,
    onDismiss: () -> Unit,
    /** Пол из помощника — отдаётся вместе с сохранённой целью, чтобы персонажи не путали род. */
    onSex: (Sex) -> Unit = {},
    /** Рост, уже известный: помощник подставляет его сам. */
    heightCm: Int? = null,
    /** Рост из помощника — вместе с сохранённой целью: по нему же меряется шаг на дорожке. */
    onHeight: (Int) -> Unit = {},
) {
    val colors = KcalTheme.colors
    val start = remember { goalMacros(goal) }
    var prot by remember { mutableStateOf(start?.prot?.toString().orEmpty()) }
    var fat by remember { mutableStateOf(start?.fat?.toString().orEmpty()) }
    var carb by remember { mutableStateOf(start?.carb?.toString().orEmpty()) }
    var fiber by remember { mutableStateOf(goal?.fiber?.toString().orEmpty()) }
    val macros = GoalMacros(prot.toIntOrNull() ?: 0, fat.toIntOrNull() ?: 0, carb.toIntOrNull() ?: 0)

    // Пол из помощника запоминается, только если цель сохранили: посчитать
    // и закрыть шит — не повод что-то о человеке хранить.
    var helperSex by remember { mutableStateOf<Sex?>(null) }
    var helperHeight by remember { mutableStateOf<Int?>(null) }
    var focused by remember { mutableStateOf<Macro?>(null) }
    var fiberFocused by remember { mutableStateOf(false) }
    // Помощник закрыт и у новичка: раскрытый сразу, он заслонял поля граммов и решал за человека, что
    // своих цифр тот не знает. Кто не знает — тапнет «Не знаешь своих цифр?». Раскрытый переживает поворот.
    var helperOpen by rememberSaveable { mutableStateOf(false) }
    val helper = remember { HelperForm(heightCm, lastWeightGrams) }

    // Своя сцена в шите: он — отдельное окно, и персонажи главного экрана над ним
    // не рисуются. Здесь они перебегают с места на место так же, как там.
    val anchors = remember { MascotAnchors() }
    val pointer = remember { StagePointer() }
    val line = goalSheetLine(focused, helper.line.takeIf { helperOpen }, macros.kcal, fiberFocused)
    val places = goalSheetPlaces(line)

    Sheet(onDismiss) {
    CompositionLocalProvider(LocalMascotAnchors provides anchors) {
    Box(Modifier.observeTouches(pointer)) {
    Column {
        SheetSpeech(line, Modifier.padding(bottom = 14.dp))

        // Итог трёх чисел — крупно, как остаток в шапке; рядом клетчатка: калорий она не складывает.
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(2f), verticalAlignment = Alignment.Bottom) {
                Text(
                    "${macros.kcal}",
                    style = KcalTheme.type.heroInput,
                    color = if (macros.kcal > 0) colors.text else colors.text3,
                )
                Text(" ккал", style = KcalTheme.type.label, color = colors.text2, modifier = Modifier.padding(bottom = 4.dp))
            }
            FiberGoalField(
                value = fiber,
                onValueChange = { fiber = it },
                suggested = suggestedFiber(macros.kcal),
                onFocus = { fiberFocused = it },
                modifier = Modifier.weight(1f),
            )
        }

        // Поля проходятся с клавиатуры подряд: «далее» вместо «готово».
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            val onFocus = { macro: Macro, has: Boolean ->
                if (has) focused = macro else if (focused == macro) focused = null
            }
            val away = emptyHomes(places)
            MacroField(Macro.PROTEIN, prot, { prot = it }, onFocus, Mascot.EGG !in away, Modifier.weight(1f))
            MacroField(Macro.FAT, fat, { fat = it }, onFocus, Mascot.BUTTER !in away, Modifier.weight(1f))
            MacroField(
                Macro.CARB, carb, { carb = it }, onFocus, Mascot.GRAIN !in away, Modifier.weight(1f),
                imeAction = ImeAction.Done,
            )
        }

        // Расход по весу — одна строка, и только когда он посчитан: тап подставляет его в углеводы.
        Unfold(tdee) { estimate ->
            KcalChip(
                onClick = { carb = carbsFor(estimate.kcalPerDay, macros.prot, macros.fat).toString() },
                background = colors.chip,
                modifier = Modifier.padding(top = 12.dp),
            ) {
                Text("Расход по весу ≈ ${estimate.kcalPerDay} ккал", style = KcalTheme.type.chip, color = colors.text)
            }
        }

        GoalHelper(
            open = helperOpen,
            onToggle = { helperOpen = it },
            form = helper,
            onSuggest = { suggestion, body ->
                helperSex = body.sex
                helperHeight = body.heightCm
                prot = suggestion.prot.toString()
                fat = suggestion.fat.toString()
                carb = suggestion.carb.toString()
            },
            modifier = Modifier.padding(top = 12.dp),
        )

        // Пока помощник раскрыт, кнопка одна — его «Посчитать»: две погасшие подряд
        // не говорили, какую из них человек ждёт.
        Unfold(visible = !helperOpen) {
            WideButton(
                text = "Сохранить",
                enabled = macros.kcal > 0,
                onClick = {
                    onConfirm(macros.kcal, macros.prot, macros.fat, macros.carb, fiberGoalTyped(fiber))
                    helperSex?.let(onSex)
                    helperHeight?.let(onHeight)
                },
                // Во всю ширину, как в шите правки: узкая кнопка у левого края
                // выглядела недоделанной и терялась под текстом.
                modifier = Modifier.padding(top = 16.dp).fillMaxWidth(),
            )
        }

        GoalFooter(Modifier.padding(top = 6.dp))
    }
        MascotStage(
            places = places,
            anchors = anchors,
            pointer = pointer,
            // Набирают граммы — персонажи косятся вниз, как на главном экране.
            input = prot + fat + carb + fiber,
            speech = emptyList(),
            cue = null,
            night = false,
            onEvent = {},
            modifier = Modifier.matchParentSize(),
        )
    }
    }
    }
}

/** Тихий подвал шита: источники цифр и политика. Другого места у них нет — настроек в приложении нет. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GoalFooter(modifier: Modifier = Modifier) {
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Источники:",
            style = KcalTheme.type.label,
            color = KcalTheme.colors.text2,
            modifier = Modifier.padding(vertical = QUIET_LINK_PADDING),
        )
        GOAL_SOURCES.forEach { QuietLink(it.title, it.url) }
        QuietLink("Политика конфиденциальности", PRIVACY_POLICY_URL)
    }
}

@Composable
private fun QuietLink(text: String, url: String) {
    val uri = LocalUriHandler.current
    Text(
        text,
        style = KcalTheme.type.label.copy(textDecoration = TextDecoration.Underline),
        color = KcalTheme.colors.text2,
        modifier = Modifier.clickable { uri.openUri(url) }.padding(vertical = QUIET_LINK_PADDING),
    )
}

/** Строка мелкая, а палец — нет. */
private val QUIET_LINK_PADDING = 10.dp

/**
 * «Не знаешь своих цифр?» — одна кнопка, а под ней, если раскрыть, посчитаем
 * по росту, весу и возрасту.
 *
 * Считает по формуле Миффлина — Сан Жеора и подставляет граммы в поля шита:
 * человек их видит, правит и сохраняет сам. Подписей у полей нет — их называют
 * единицы: «лет», «см», «кг». Чего ещё не хватает, чтобы посчитать, говорит Яйцо
 * в реплике шита, см. [helperLine].
 *
 * Возраст не хранится: подсказка нужна раз, на старте. Пол и рост — хранятся, если цель
 * сохранили: по полу персонажи говорят «ты ел» и «ты ела» правильно, по росту меряется шаг.
 * Известный рост поле подставляет само.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalHelper(
    open: Boolean,
    onToggle: (Boolean) -> Unit,
    form: HelperForm,
    onSuggest: (GoalSuggestion, Body) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KcalTheme.colors
    val focusManager = LocalFocusManager.current

    Column(modifier) {
        KcalChip(
            onClick = {
                onToggle(!open)
                focusManager.clearFocus()
            },
            background = if (open) colors.bubble else colors.chip,
        ) {
            Text("Не знаешь своих цифр?", style = KcalTheme.type.chip, color = if (open) colors.onBubble else colors.text)
        }

        Unfold(visible = open) { Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Choices(Sex.entries, form.sex, Sex::title) { form.sex = it }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                HelperField("возраст", form.age, { form.age = it }, "лет", Modifier.weight(1f), maxLength = 3)
                HelperField("рост", form.height, { form.height = it }, "см", Modifier.weight(1f), maxLength = 3)
                HelperField("вес", form.weight, { form.weight = it }, "кг", Modifier.weight(1f), decimal = true, imeAction = ImeAction.Done)
            }
            Choices(Activity.entries, form.activity, Activity::title) { form.activity = it }
            Choices(Aim.entries, form.aim, Aim::title) { form.aim = it }

            val body = form.body
            WideButton(
                text = "Посчитать",
                enabled = body != null,
                onClick = {
                    body?.let { onSuggest(suggestGoal(it), it) }
                    onToggle(false)
                    focusManager.clearFocus()
                },
                modifier = Modifier.fillMaxWidth(),
            )
        } }
    }
}

/**
 * Ответы помощника цели. Живут в шите, а не в самом помощнике: по ним Яйцо в реплике
 * шита говорит, чего ещё не хватает.
 *
 * @param heightCm рост, уже известный: второй раз его не набирают
 * @param lastWeightGrams вес, уже записанный строкой «вес 82,4»
 */
@Stable
internal class HelperForm(heightCm: Int?, lastWeightGrams: Int?) {
    var sex by mutableStateOf<Sex?>(null)
    var age by mutableStateOf("")
    var height by mutableStateOf(heightCm?.toString().orEmpty())
    var weight by mutableStateOf(lastWeightGrams?.let { formatKg(it).removeSuffix(" кг") }.orEmpty())
    var activity by mutableStateOf(Activity.LIGHT)
    var aim by mutableStateOf(Aim.KEEP)

    val body: Body? get() = bodyOrNull(sex, age, height, weight, activity, aim)

    val line: String get() = helperLine(sex, age, height, weight)
}

/**
 * Персонаж говорит, что делать в шите: облокотился на пузырёк, как в ленте.
 * Сменилась реплика — сменяются и пузырёк, и тот, кто говорит.
 */
@Composable
internal fun SheetSpeech(line: MascotLine, modifier: Modifier = Modifier) {
    val colors = KcalTheme.colors
    val lines = if (narrowWindow()) SPEECH_LINES + 1 else SPEECH_LINES
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        // Место говорящего: он сам перебегает сюда со сцены шита.
        Box(Modifier.size(width = 44.dp, height = 37.dp).mascotAnchor(SHEET_SPEECH_ANCHOR))
        // Пузырёк всегда в две строки, в узком окне — в три: реплики разной длины, и без запаса
        // всё, что ниже, прыгало бы при каждой смене.
        Crossfade(
            targetState = line.text,
            label = "goal-speech",
            modifier = Modifier
                .padding(start = 4.dp)
                .weight(1f)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 4.dp))
                .background(colors.bg)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) { text ->
            Text(text, style = KcalTheme.type.body, color = colors.text, minLines = lines, maxLines = lines)
        }
    }
}

private const val SPEECH_LINES = 2

/** Окно уже телефона — треть экрана iPad: туда не входит то, что рассчитано на самый узкий телефон. */
@Composable
private fun narrowWindow(): Boolean = LocalWindowInfo.current.containerDpSize.width < NARROW_WINDOW

private val NARROW_WINDOW = 360.dp

/** Выбор одного из нескольких — чипсами, выбранный тёмный. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> Choices(options: List<T>, selected: T?, title: (T) -> String, onPick: (T) -> Unit) {
    val colors = KcalTheme.colors
    // Одна категория — одна строка равных частей: длинный вариант переносится внутри своей части,
    // а не уезжает на вторую строку отдельно от соседей. Высота у всех — по самому высокому.
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        options.forEach { option ->
            val chosen = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(KcalShapes.chip))
                    .background(if (chosen) colors.bubble else colors.chip)
                    .clickable { onPick(option) }
                    .semantics { this.selected = chosen }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    title(option),
                    style = KcalTheme.type.chip,
                    color = if (chosen) colors.onBubble else colors.text,
                    textAlign = TextAlign.Center,
                    // В узком окне «Спорт 3–5 раз в неделю» — три строки: на двух пропадала «неделя».
                    maxLines = 3,
                )
            }
        }
    }
}

/** Поле помощника: число и единица. Что это за число, говорит единица; [label] — для экранного диктора. */
@Composable
private fun HelperField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    unit: String,
    modifier: Modifier = Modifier,
    decimal: Boolean = false,
    /** Сколько знаков помещается: возраст и рост — три, вес с запятой — пять («82,5»). */
    maxLength: Int = HELPER_DIGITS,
    /** У последнего поля — [ImeAction.Done]: дальше полей нет, и «далее» уводило в начало шита. */
    imeAction: ImeAction = ImeAction.Next,
) {
    val colors = KcalTheme.colors

    Column(
        modifier
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(colors.chip)
            .padding(horizontal = 11.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) {
                BasicTextField(
                    state = rememberExternalTextField(value, onValueChange),
                    inputTransformation = filterInput { text ->
                        text.filter { it.isDigit() || (decimal && (it == ',' || it == '.')) }.take(maxLength)
                    },
                    textStyle = KcalTheme.type.number.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.text),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
                        imeAction = imeAction,
                        platformImeOptions = digitKeyboard,
                    ),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$label, $unit" },
                )
                if (value.isEmpty()) {
                    Text("—", style = KcalTheme.type.number, color = colors.text3)
                }
            }
            Text(" $unit", style = KcalTheme.type.macro, color = colors.text3)
        }
    }
}

private const val HELPER_DIGITS = 5

/**
 * Плитка макроса с полем в граммах.
 *
 * Подписи нет: макрос узнаётся по персонажу и цвету, как в шапке. Цвета те же,
 * что там: это одна и та же величина.
 */
@Composable
private fun MacroField(
    macro: Macro,
    value: String,
    onValueChange: (String) -> Unit,
    onFocus: (Macro, Boolean) -> Unit,
    mascotShown: Boolean,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Next,
) {
    val palette = macro.colors()

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(palette.tile)
            .padding(start = 11.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NumberInput(
            value = value,
            onValueChange = onValueChange,
            style = KcalTheme.type.number,
            placeholder = "0",
            imeAction = imeAction,
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { onFocus(macro, it.isFocused) }
                .semantics { contentDescription = "${macro.tileLabel.lowercase()} — граммы" },
        )
        // «г» у поля нет: граммы здесь и так единственная мера, а рядом с персонажем
        // буква мешала слову встать на его место.
        // Дом персонажа в поле: сам он рисуется сценой шита поверх. Ушёл к реплике —
        // на пустом месте слово макроса, как подпись пустого домика в шапке.
        Box(
            Modifier.padding(start = 4.dp).size(width = 30.dp, height = 25.dp).mascotAnchor(homeAnchor(macro.mascot)),
            contentAlignment = Alignment.CenterEnd,
        ) {
            androidx.compose.animation.AnimatedVisibility(visible = !mascotShown, enter = fadeIn(), exit = fadeOut()) {
                Text(
                    macro.tileLabel,
                    style = KcalTheme.type.capsTile,
                    color = palette.text,
                    maxLines = 1,
                    softWrap = false,
                    // Слово шире домика: оно выходит влево, в зазор у числа, а не
                    // переносится и не режется — так же, как в плитке шапки.
                    modifier = Modifier.wrapContentWidth(align = Alignment.End, unbounded = true),
                )
            }
        }
    }
}

/** Цель клетчатки — плиткой её цвета, с ростком. Пусто — серым то, что считается по калориям. */
@Composable
private fun FiberGoalField(
    value: String,
    onValueChange: (String) -> Unit,
    suggested: Int,
    onFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = KcalTheme.colors.fiber
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(palette.tile)
            .padding(start = 11.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NumberInput(
            value = value,
            onValueChange = onValueChange,
            style = KcalTheme.type.number,
            placeholder = "~$suggested",
            imeAction = ImeAction.Next,
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { onFocus(it.hasFocus) }
                .semantics { contentDescription = "клетчатка — граммы" },
        )
        SproutIcon(palette.fill, size = 14.dp)
    }
}

/**
 * Правка записи — две разные правки в одном шите.
 *
 * Порция: вес, приём пищи, удаление. Это про то, сколько и когда человек съел,
 * и правится молча. Вес правится кнопками и полем сразу: правка веса — самый
 * чистый сигнал для памяти личных порций, потому что человек видел подставленное
 * число и заменил его своим.
 *
 * Продукт: цифры на 100 г. Это про саму еду, а не про порцию, и правка уходит
 * дальше дневника — у продукта с кодом в общую базу. Поэтому она отдельным шагом
 * за карточкой продукта, и ведёт её Яйцо: оно говорит, куда уйдут цифры.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EntrySheet(
    entry: DiaryEntryEntity,
    pickMeal: Boolean,
    /** Состав, если запись — своё блюдо: виден под названием, а карандаш правит его, а не цифры на 100 г. */
    dish: Dish?,
    /** Сохранить порцию; [name] — короткое имя продукта в ленте, как его оставили в заголовке. */
    onSave: (grams: Int, meal: MealType, name: String) -> Unit,
    /** Поправить продукт; [shortName] — короткое имя из его правки, `null` — поля не было. */
    onSaveProduct: (name: String, per100: Nutriments, shortName: String?) -> Unit,
    onSaveDish: (name: String, grams: List<Int>) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    /** Справочная клетчатка продукта по названию — для пустого поля в его правке. */
    fiberHint: suspend (name: String) -> Int? = { null },
) {
    // Порция переживает переход к продукту и обратно: набранный вес не сбрасывается. Поправленное блюдо
    // меняет вес записи само — тогда и поле с ним.
    var grams by remember(entry.grams) { mutableStateOf(entry.grams.toString()) }
    var meal by remember { mutableStateOf(entry.meal) }
    // Короткое имя — как в ленте; правится прямо в заголовке.
    // У длинного товара без своего имени — уже предложенное: сохранишь порцию — запомнится.
    var name by remember(entry.feedName, entry.shortName) { mutableStateOf(portionTitle(entry)) }
    // Пока имени нет, Яйцо говорит, что его можно поправить. Реплика — с открытия шита: интерфейс не прыгает.
    val nameSpeech = remember(entry.shortName) { portionNameSpeech(entry) }
    var productMode by remember { mutableStateOf(false) }
    val anchors = remember { MascotAnchors() }
    val pointer = remember { StagePointer() }

    // Сохранить и удалить сначала уводят шит вниз: пропавший за один кадр — это рывок, а не закрытие.
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun closing(then: () -> Unit) {
        scope.launch { sheet.hide() }.invokeOnCompletion { then() }
    }

    SheetOn(onDismiss, sheet) {
    CompositionLocalProvider(LocalMascotAnchors provides anchors) {
    Box(Modifier.observeTouches(pointer)) {
        val page = entryPage(productMode, isDish = dish != null)
        Column {
            // Реплика — над страницами, а не в каждой своя: страницы сменяются, а Яйцо стоит на месте.
            val speech = when (page) {
                EntryPage.PORTION -> nameSpeech
                EntryPage.PRODUCT -> productSpeech(hasBarcode = parseFoodRef(entry.foodRef) is FoodRef.Barcode)
                EntryPage.DISH -> DISH_SPEECH
            }
            Unfold(speech) { SheetSpeech(it, Modifier.padding(bottom = 14.dp)) }
            AnimatedContent(page, transitionSpec = { swapPages() }, label = "entry-page") { shown ->
                when (shown) {
                    EntryPage.DISH -> if (dish != null) DishEditor(
                        dish = dish,
                        onSave = { name, parts ->
                            onSaveDish(name, parts)
                            productMode = false
                        },
                        onBack = { productMode = false },
                    )
                    EntryPage.PRODUCT -> ProductEditor(
                        entry = entry,
                        fiberHint = fiberHint,
                        onSave = { name, per100, shortName ->
                            onSaveProduct(name, per100, shortName)
                            productMode = false
                        },
                        onBack = { productMode = false },
                    )
                    EntryPage.PORTION -> PortionEditor(
                        entry = entry,
                        dish = dish,
                        pickMeal = pickMeal,
                        grams = grams,
                        onGrams = { grams = it },
                        meal = meal,
                        onMeal = { meal = it },
                        name = name,
                        onName = { name = it },
                        onOpenProduct = { productMode = true },
                        onSave = { grams, meal -> closing { onSave(grams, meal, name) } },
                        onDelete = { closing(onDelete) },
                    )
                }
            }
        }
        MascotStage(
            places = entrySheetPlaces(productMode, nameSpeech = nameSpeech != null),
            anchors = anchors,
            pointer = pointer,
            input = grams,
            speech = emptyList(),
            cue = null,
            night = false,
            onEvent = {},
            modifier = Modifier.matchParentSize(),
        )
    }
    }
    }
}

/** Что открыто в шите записи: порция, а за карандашом — продукт или состав блюда. */
internal enum class EntryPage { PORTION, PRODUCT, DISH }

internal fun entryPage(productMode: Boolean, isDish: Boolean): EntryPage = when {
    !productMode -> EntryPage.PORTION
    isDish -> EntryPage.DISH
    else -> EntryPage.PRODUCT
}

/** Порция: сколько и в какой приём. Продукт — карточкой, тап по ней открывает его правку. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortionEditor(
    pickMeal: Boolean,
    entry: DiaryEntryEntity,
    dish: Dish?,
    grams: String,
    onGrams: (String) -> Unit,
    meal: MealType,
    onMeal: (MealType) -> Unit,
    /** Короткое имя в заголовке; [onName] `null` — заголовок не правится (продукт в составе блюда). */
    name: String = entry.feedName,
    onName: ((String) -> Unit)? = null,
    /** Карандаш — правка продукта или блюда; `null` — карандаша нет. */
    onOpenProduct: (() -> Unit)?,
    onSave: (grams: Int, meal: MealType) -> Unit,
    /** `null` — удалять нечего: строки «Удалить» нет. */
    onDelete: (() -> Unit)?,
    /** Как названо удаление: у записи — «Удалить», у продукта раскрытого блюда — «Убрать». */
    deleteLabel: String = "Удалить",
) {
    val colors = KcalTheme.colors
    val value = grams.toIntOrNull()?.coerceAtLeast(MIN_GRAMS)
    val totals = entry.copy(grams = value ?: 0).totals()

    Column {
        // Название и под ним цифры на 100 г. Карандаш стоит на том, что он правит: у продукта — на его
        // цифрах, у блюда — на составе. Отдельной кнопкой рядом с названием он спорил с самим названием,
        // которое тоже правится: два входа в правку, и не понять, какой про что.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                // Как в ленте — коротким именем, его и правят прямо здесь; полное — под ним: товар видно целиком.
                if (onName != null) {
                    TitleField(name, onName)
                } else {
                    Text(
                        name,
                        style = KcalTheme.type.title,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Unfold(visible = name.trim() != entry.displayName) {
                    Text(entry.displayName, style = KcalTheme.type.macro, color = colors.text2, modifier = Modifier.padding(top = 3.dp))
                }
                val editsProduct = onOpenProduct != null && dish == null
                Row(
                    Modifier.padding(top = 6.dp).then(if (editsProduct) Modifier.editable("Поправить продукт", onOpenProduct) else Modifier),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val ink = if (editsProduct) colors.text2 else colors.text3
                    Text(per100Line(entry), style = KcalTheme.type.macro, color = ink)
                    per100Fiber(entry, editable = editsProduct)?.let { fiber ->
                        Text("  ·  ", style = KcalTheme.type.macro, color = ink)
                        SproutIcon(ink, size = 10.dp)
                        Text(" $fiber", style = KcalTheme.type.macro, color = ink)
                    }
                    if (editsProduct) Pencil()
                }
            }
        }
        // У блюда — из чего оно: состав одной строкой, и правится он тапом по ней.
        if (dish != null) {
            Row(
                Modifier.padding(top = 8.dp).then(if (onOpenProduct != null) Modifier.editable("Поправить блюдо", onOpenProduct) else Modifier),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    dishLine(dish),
                    style = KcalTheme.type.macro,
                    color = colors.text2,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (onOpenProduct != null) Pencil()
            }
        }

        // Вес — крупно посередине, шаги по бокам.
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StepButton("−10") {
                onGrams(((value ?: MIN_GRAMS) - GRAMS_STEP).coerceAtLeast(MIN_GRAMS).toString())
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.Center) {
                NumberInput(
                    value = grams,
                    onValueChange = onGrams,
                    style = KcalTheme.type.heroInput.copy(fontSize = GRAMS_SIZE, textAlign = TextAlign.Center),
                    placeholder = "0",
                    modifier = Modifier.width(GRAMS_WIDTH),
                )
                Text("г", style = KcalTheme.type.title, color = colors.text3, modifier = Modifier.padding(bottom = 10.dp))
            }
            StepButton("+10") {
                onGrams(((value ?: MIN_GRAMS) + GRAMS_STEP).toString())
            }
        }

        // Блюдо едят целиком или половину — одним тапом, без клавиатуры.
        if (dish != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            ) {
                PortionChip("половина", value == dish.grams / 2) { onGrams((dish.grams / 2).toString()) }
                PortionChip("вся порция", value == dish.grams) { onGrams(dish.grams.toString()) }
            }
        }

        Text(
            "${totals.kcal} ккал",
            style = KcalTheme.type.number,
            color = colors.text2,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp),
        )

        PortionTiles(totals, entry.copy(grams = value ?: 0).fiber())

        if (pickMeal) {
            CapsLabel("приём пищи", Modifier.padding(top = 18.dp, bottom = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                MealType.entries.forEach { candidate ->
                    val selected = candidate == meal
                    KcalChip(
                        onClick = { onMeal(candidate) },
                        background = if (selected) colors.bubble else colors.chip,
                    ) {
                        Text(
                            candidate.title,
                            style = KcalTheme.type.chip,
                            color = if (selected) colors.onBubble else colors.text,
                        )
                    }
                }
            }
        }

        WideButton(
            text = "Сохранить",
            enabled = value != null,
            onClick = { value?.let { onSave(it, meal) } },
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
        )
        // Без подтверждения: в ленте после удаления встаёт «Удалил… Вернуть».
        if (onDelete != null) Text(
            deleteLabel,
            style = KcalTheme.type.chip,
            color = colors.error,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .clip(RoundedCornerShape(KcalShapes.tile))
                .clickable(onClickLabel = "$deleteLabel ${entry.displayName}", onClick = onDelete)
                .padding(vertical = 10.dp),
        )
    }
}

/** Строка, которую правят тапом: плашка чипса вокруг неё говорит, что она нажимается. */
@Composable
private fun Modifier.editable(label: String, onClick: () -> Unit): Modifier =
    clip(RoundedCornerShape(KcalShapes.chip))
        .background(KcalTheme.colors.chip)
        .clickable(onClickLabel = label, onClick = onClick)
        // Высота под палец: строка мелкая, а попадать в неё надо с первого раза.
        .heightIn(min = 36.dp)
        .padding(horizontal = 10.dp, vertical = 6.dp)

/** Карандаш в конце строки, которую правят. */
@Composable
private fun Pencil() {
    Icon(
        Icons.Outlined.Edit,
        contentDescription = null,
        tint = KcalTheme.colors.text2,
        modifier = Modifier.padding(start = 8.dp).size(13.dp),
    )
}

/** Калории на 100 г под названием. */
internal fun per100Line(entry: DiaryEntryEntity): String = "на 100 г: ${entry.kcal100} ккал"

/** Клетчатка на 100 г — следом, за ростком. Неизвестная — прочерком, если её можно вписать; иначе её нет вовсе. */
internal fun per100Fiber(entry: DiaryEntryEntity, editable: Boolean): String? =
    entry.fiber100?.let(::formatCentigrams) ?: "–".takeIf { editable }

/**
 * Вес продукта в раскрытом блюде — только для этой записи: рецепт блюда не меняется. Тот же вид, что у правки
 * записи, без карандаша и приёма пищи; «Убрать» — продукт уходит из этой записи.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PartSheet(entry: DiaryEntryEntity, part: DishPart, removable: Boolean, onSave: (grams: Int) -> Unit, onDismiss: () -> Unit) {
    val asEntry = entry.copy(
        displayName = part.name,
        grams = part.grams,
        kcal100 = part.nutriments.kcal100,
        prot100 = part.nutriments.prot100,
        fat100 = part.nutriments.fat100,
        carb100 = part.nutriments.carb100,
        fiber100 = part.nutriments.fiber100,
    )
    var grams by remember(part) { mutableStateOf(part.grams.toString()) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun closing(then: () -> Unit) {
        scope.launch { sheet.hide() }.invokeOnCompletion { then() }
    }

    SheetOn(onDismiss, sheet) {
        PortionEditor(
            pickMeal = false,
            entry = asEntry,
            dish = null,
            grams = grams,
            onGrams = { grams = it },
            meal = entry.meal,
            onMeal = {},
            onOpenProduct = null,
            onSave = { value, _ -> closing { onSave(value) } },
            // Последний продукт не убирается: убрать всё — это удалить запись, для этого правка всего блюда.
            onDelete = if (removable) ({ closing { onSave(0) } }) else null,
            deleteLabel = "Убрать",
        )
    }
}

/** Готовая порция блюда чипсом: выбранная — тёмная. */
@Composable
private fun PortionChip(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    KcalChip(onClick = onClick, background = if (selected) colors.bubble else colors.chip) {
        Text(text, style = KcalTheme.type.chip, color = if (selected) colors.onBubble else colors.text)
    }
}

/** Состав блюда строкой: «Гречка 200 · Куриная грудка 150». */
internal fun dishLine(dish: Dish): String = dish.parts.joinToString("  ·  ") { "${it.name} ${it.grams}" }

/**
 * Правка блюда: название и граммы составляющих. Ноль убирает продукт. Яйцо говорит, что прошлые дни
 * останутся как были: дневник хранит снимки.
 */
@Composable
private fun DishEditor(dish: Dish, onSave: (name: String, grams: List<Int>) -> Unit, onBack: () -> Unit) {
    val colors = KcalTheme.colors
    var name by remember(dish) { mutableStateOf(dish.name) }
    val grams = remember(dish) { mutableStateListOf(*dish.parts.map { it.grams.toString() }.toTypedArray()) }
    val values = grams.map { it.toIntOrNull() ?: 0 }
    val ready = name.isNotBlank() && values.any { it > 0 }

    Column {
        NameField(name, onValueChange = { name = it })
        dish.parts.forEachIndexed { index, part ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 7.dp)
                    .clip(RoundedCornerShape(KcalShapes.tile))
                    .background(colors.bg)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    part.name,
                    style = KcalTheme.type.chip,
                    // Ноль — продукт уйдёт из блюда: строка гаснет.
                    color = if (values[index] > 0) colors.text else colors.text3,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                NumberInput(
                    value = grams[index],
                    onValueChange = { grams[index] = it },
                    style = KcalTheme.type.number,
                    placeholder = "0",
                    modifier = Modifier.padding(start = 10.dp).width(DISH_GRAMS_WIDTH),
                )
                Text("г", style = KcalTheme.type.label, color = colors.text3)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(KcalShapes.tile))
                    .background(colors.chip)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "К порции", tint = colors.text, modifier = Modifier.size(20.dp))
            }
            WideButton(
                text = "Сохранить",
                enabled = ready,
                onClick = { if (ready) onSave(name, values) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Реплика Яйца в правке блюда: что делает ноль и что будет с прошлыми днями. */
private val DISH_SPEECH = MascotLine(Mascot.EGG, "Поправь граммы — ноль уберёт продукт. Прошлые дни останутся как были.")
private val DISH_GRAMS_WIDTH = 56.dp

/**
 * Название для пузырька: его продукты станут одним своим блюдом. Что происходит, говорит Яйцо — хозяин
 * блюд; состав, общий вес и итог — чтобы было видно, что именно сохраняется. Клавиатура — только по тапу в поле.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NameDishSheet(entries: List<DiaryEntryEntity>, onSave: (name: String) -> Unit, onDismiss: () -> Unit) {
    val colors = KcalTheme.colors
    var name by rememberSaveable { mutableStateOf("") }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val totals = entries.fold(NutrimentTotals.ZERO) { acc, entry -> acc + entry.totals() }
    val ready = name.isNotBlank()
    val anchors = remember { MascotAnchors() }
    val pointer = remember { StagePointer() }

    SheetOn(onDismiss, sheet) {
    CompositionLocalProvider(LocalMascotAnchors provides anchors) {
    Box(Modifier.observeTouches(pointer)) {
    Column {
        SheetSpeech(NAME_DISH_LINE, Modifier.padding(bottom = 14.dp))
        NameField(name, onValueChange = { name = it }, placeholder = "Название")
        Column(Modifier.padding(top = 10.dp)) {
            entries.forEach { entry ->
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.feedName,
                        style = KcalTheme.type.chip,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(formatGrams(entry.grams), style = KcalTheme.type.macro, color = colors.text2, modifier = Modifier.padding(start = 10.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
            Text(formatGrams(entries.sumOf { it.grams }), style = KcalTheme.type.title, color = colors.text, modifier = Modifier.weight(1f))
            Text("${totals.kcal} ккал", style = KcalTheme.type.number, color = colors.text2)
        }
        PortionTiles(totals, entries.fiber())
        WideButton(
            text = "Сохранить блюдом",
            enabled = ready,
            onClick = {
                if (ready) {
                    val title = name
                    // Шит сначала уходит вниз, потом пузырёк меняется: пропавший за кадр шит — рывок.
                    scope.launch { sheet.hide() }.invokeOnCompletion { onSave(title) }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
        )
    }
        MascotStage(
            places = nameDishSheetPlaces(),
            anchors = anchors,
            pointer = pointer,
            input = name,
            speech = emptyList(),
            cue = null,
            night = false,
            onEvent = {},
            modifier = Modifier.matchParentSize(),
        )
    }
    }
    }
}

/** Кто где стоит в шите «сохранить блюдом»: Яйцо у реплики, остальные за сценой. */
internal fun nameDishSheetPlaces(): Map<Mascot, MascotPlace> =
    Mascot.entries.associateWith { if (it == Mascot.EGG) MascotPlace.Reply(SHEET_SPEECH_ANCHOR) else MascotPlace.Offstage }

/** Макросы порции и её клетчатка — плитками их цветов, как в шапке дневника. */
@Composable
private fun PortionTiles(totals: NutrimentTotals, fiber: FiberTotal) {
    val sprout = KcalTheme.colors.fiber
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        listOf(Macro.PROTEIN to totals.protCg, Macro.FAT to totals.fatCg, Macro.CARB to totals.carbCg).forEach { (macro, centigrams) ->
            val palette = macro.colors()
            PortionTile(formatCentigrams(centigrams), palette, Modifier.weight(1f)) {
                Text(macro.letter, style = KcalTheme.type.label, color = palette.text)
            }
        }
        val shown = portionFiber(fiber)
        PortionTile(shown, sprout, Modifier.weight(1f).clearAndSetSemantics { contentDescription = "клетчатка $shown" }) {
            SproutIcon(sprout.fill, Modifier.padding(bottom = 3.dp), size = 12.dp)
        }
    }
}

@Composable
private fun PortionTile(value: String, palette: MacroColors, modifier: Modifier, sign: @Composable () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(KcalShapes.tile)).background(palette.tile)
            .padding(horizontal = if (narrowWindow()) 5.dp else 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(value, style = KcalTheme.type.number, color = palette.text, maxLines = 1)
        sign()
    }
}

/**
 * Правка самого продукта: цифры на 100 г по упаковке. Яйцо говорит, куда они уйдут.
 *
 * Поля заводятся от записи: после сохранения шит возвращается к порции уже
 * с поправленным продуктом, и следующая правка начинается с новых цифр.
 */
@Composable
private fun ProductEditor(
    entry: DiaryEntryEntity,
    fiberHint: suspend (name: String) -> Int?,
    onSave: (name: String, per100: Nutriments, shortName: String?) -> Unit,
    onBack: () -> Unit,
) {
    val colors = KcalTheme.colors
    var name by remember(entry) { mutableStateOf(entry.displayName) }
    // Своё короткое имя продукта; нет — поле предлагает его само.
    var shortName by remember(entry) { mutableStateOf(entry.shortName) }
    val savedShortName = if (needsShortName(name)) shortNameShown(name, shortName).trim() else null
    var kcal by remember(entry) { mutableStateOf(entry.kcal100.toString()) }
    var prot by remember(entry) { mutableStateOf(entry.prot100.gramsField()) }
    var fat by remember(entry) { mutableStateOf(entry.fat100.gramsField()) }
    var carb by remember(entry) { mutableStateOf(entry.carb100.gramsField()) }
    var fiber by remember(entry) { mutableStateOf(entry.fiber100?.gramsField() ?: "") }
    val per100 = per100Nutriments(entry, kcal, prot, fat, carb, fiber)
    val hint = rememberFiberHint(name, fiberHint)

    Column {
        NameField(name, onValueChange = { name = it })
        // Длинное название растянуло бы чипс в ленте на две строки — под ним короткое имя, уже предложенное.
        Unfold(visible = needsShortName(name)) {
            ShortNameField(shortNameShown(name, shortName), onValueChange = { shortName = it }, grams = entry.grams)
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            NutrientField("ккал на 100 г", kcal, { kcal = it }, Modifier.weight(2f), decimal = false)
            // Клетчатку можно не знать: пустое поле — «неизвестно», а не ноль.
            NutrientField(
                label = "",
                value = fiber,
                onValueChange = { fiber = it },
                modifier = Modifier.weight(1f),
                icon = { SproutIcon(colors.fiber.fill, size = 12.dp) },
                // Пусто — неизвестна, и подсказка не выдаёт это за ноль; справочная — серым под тильдой.
                placeholder = fiberPlaceholder(hint),
                onTap = { fiberOnTap(fiber, hint)?.let { fiber = it } },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            NutrientField("Б", prot, { prot = it }, Modifier.weight(1f))
            NutrientField("Ж", fat, { fat = it }, Modifier.weight(1f))
            NutrientField("У", carb, { carb = it }, Modifier.weight(1f))
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(KcalShapes.tile))
                    .background(colors.chip)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "К порции",
                    tint = colors.text,
                    modifier = Modifier.size(20.dp),
                )
            }
            WideButton(
                text = "Сохранить",
                enabled = per100 != null && name.isNotBlank(),
                onClick = { if (per100 != null && name.isNotBlank()) onSave(name, per100, savedShortName) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Название продукта — полем во всю ширину, тем же шрифтом, что заголовок шита. Клавиатура — только по тапу. */
@Composable
private fun NameField(value: String, onValueChange: (String) -> Unit, placeholder: String = "") {
    val colors = KcalTheme.colors
    BasicTextField(
        state = rememberExternalTextField(value, onValueChange),
        textStyle = KcalTheme.type.title.copy(color = colors.text),
        cursorBrush = SolidColor(colors.text),
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 2),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            imeAction = ImeAction.Done,
        ),
        decorator = { field ->
            Box {
                if (value.isEmpty()) Text(placeholder, style = KcalTheme.type.title, color = colors.text3)
                field()
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .leavesByKey()
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(colors.bg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

/**
 * С внешней клавиатуры название покидают так же, как однострочное поле: Tab — к следующему полю, Enter
 * цифрового блока — готово. Поле в две строки иначе вписывало в название табуляцию и перенос.
 */
@Composable
private fun Modifier.leavesByKey(): Modifier {
    val focus = LocalFocusManager.current
    return onPreviewKeyEvent { event ->
        when {
            event.type != KeyEventType.KeyDown -> false
            event.key == Key.Tab && !event.isShiftPressed -> {
                focus.moveFocus(FocusDirection.Next)
                true
            }
            event.key == Key.NumPadEnter -> {
                focus.clearFocus()
                true
            }
            else -> false
        }
    }
}

/**
 * Заголовок, который правится: короткое имя продукта в ленте. Плиткой, как поля ввода, — видно, что его можно
 * поменять. Клавиатура — только по тапу. Стёрли — в ленте снова сокращённое название.
 */
@Composable
private fun TitleField(value: String, onValueChange: (String) -> Unit) {
    val colors = KcalTheme.colors
    BasicTextField(
        state = rememberExternalTextField(value, onValueChange),
        inputTransformation = filterInput { it.take(SHORT_NAME_INPUT) },
        textStyle = KcalTheme.type.title.copy(color = colors.text),
        cursorBrush = SolidColor(colors.text),
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 2),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Как звать в ленте" }
            .leavesByKey()
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(colors.bg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

private const val SHORT_NAME_INPUT = 40

/**
 * Короткое имя продукта для ленты — под названием, видом чипса ленты: без подписей ясно, что так он будет
 * зваться в ленте. Стёрли — в ленте полное название.
 *
 * @param grams вес порции, как на чипсе; `null` — порции ещё нет
 */
@Composable
private fun ShortNameField(value: String, onValueChange: (String) -> Unit, grams: Int? = null) {
    val colors = KcalTheme.colors
    Box(
        Modifier
            .padding(top = 7.dp)
            .clip(RoundedCornerShape(KcalShapes.bubble))
            .background(colors.bubble)
            .padding(6.dp),
    ) {
        KcalChip(onClick = null, background = colors.chipOnBubble) {
            BasicTextField(
                state = rememberExternalTextField(value, onValueChange),
                inputTransformation = filterInput { it.take(SHORT_NAME_INPUT) },
                textStyle = KcalTheme.type.chip.copy(color = colors.onBubble),
                cursorBrush = SolidColor(colors.onBubble),
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                decorator = { field ->
                    Box {
                        if (value.isEmpty()) Text("Коротко — для ленты", style = KcalTheme.type.chip, color = colors.onBubble2)
                        field()
                    }
                },
                modifier = Modifier
                    .weight(1f, fill = false)
                    .width(IntrinsicSize.Min)
                    .widthIn(min = 120.dp)
                    .semantics { contentDescription = "Как звать в ленте" },
            )
            grams?.let { ChipNumbers("· ${formatGrams(it)}", colors.onBubble2) }
        }
    }
}

/** Реплика Яйца в правке продукта: куда уйдут поправленные цифры. */
internal fun productSpeech(hasBarcode: Boolean): MascotLine = MascotLine(
    Mascot.EGG,
    if (hasBarcode) "Сверь с упаковкой и поправь. Сохраню у себя, а в общую базу — только если разрешишь."
    else "Сверь с упаковкой и поправь. Пересчитаю запись в дневнике.",
)

/** Кто где стоит в шите записи: в правке продукта и блюда Яйцо у реплики, в остальное время все за сценой. */
internal fun entrySheetPlaces(productMode: Boolean, nameSpeech: Boolean = false): Map<Mascot, MascotPlace> =
    Mascot.entries.associateWith { mascot ->
        if ((productMode || nameSpeech) && mascot == Mascot.EGG) MascotPlace.Reply(SHEET_SPEECH_ANCHOR) else MascotPlace.Offstage
    }

/**
 * Свой продукт из ненайденного слова — форма без камеры.
 *
 * Те же поля, что у правки продукта: название уже вписано тем, что набрано, дальше
 * цифры на 100 г и штрих-код. Код необязателен — у маминого пирога его нет, — и вписывается
 * руками или снимается камерой по кнопке рядом. Ведёт Яйцо — хозяин общей базы.
 * Клавиатура сама не открывается: только по тапу в поле.
 */
@Composable
fun NewProductSheet(
    form: NewProductForm,
    onChange: (NewProductForm) -> Unit,
    onScanCode: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    fiberHint: suspend (name: String) -> Int? = { null },
) {
    Sheet(onDismiss) {
        NewProductPanel(form, onChange, onScanCode, onSave, fiberHint)
    }
}

/** Содержимое формы без шита вокруг — его же показывает превью: всплывающий шит оно не рисует. */
@Composable
fun NewProductPanel(
    form: NewProductForm,
    onChange: (NewProductForm) -> Unit,
    onScanCode: () -> Unit,
    onSave: () -> Unit,
    fiberHint: suspend (name: String) -> Int? = { null },
) {
    val colors = KcalTheme.colors
    val hint = rememberFiberHint(form.name, fiberHint)
    val anchors = remember { MascotAnchors() }
    val pointer = remember { StagePointer() }

    CompositionLocalProvider(LocalMascotAnchors provides anchors) {
    Box(Modifier.observeTouches(pointer)) {
        Column {
            SheetSpeech(newProductSpeech(form), Modifier.padding(bottom = 14.dp))
            NameField(form.name, onValueChange = { onChange(form.copy(name = it)) })
            // Длинное название растянуло бы чипс в ленте на две строки — под ним короткое имя, уже предложенное.
            Unfold(visible = form.needsShortName) {
                ShortNameField(form.shortNameShown, onValueChange = { onChange(form.copy(shortName = it)) })
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                NutrientField("ккал на 100 г", form.kcal, { onChange(form.copy(kcal = it)) }, Modifier.weight(2f), decimal = false)
                // Клетчатку можно не знать: пустое поле — «неизвестно», а не ноль.
                NutrientField(
                    label = "",
                    value = form.fiber,
                    onValueChange = { onChange(form.copy(fiber = it)) },
                    modifier = Modifier.weight(1f),
                    icon = { SproutIcon(colors.fiber.fill, size = 12.dp) },
                    placeholder = fiberPlaceholder(hint),
                    onTap = { fiberOnTap(form.fiber, hint)?.let { onChange(form.copy(fiber = it)) } },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                NutrientField("Б", form.prot, { onChange(form.copy(prot = it)) }, Modifier.weight(1f))
                NutrientField("Ж", form.fat, { onChange(form.copy(fat = it)) }, Modifier.weight(1f))
                NutrientField("У", form.carb, { onChange(form.copy(carb = it)) }, Modifier.weight(1f))
            }

            BarcodeField(
                value = form.barcode,
                wrong = form.barcodeWrong,
                onValueChange = { onChange(form.copy(barcode = it)) },
                onScan = onScanCode,
                modifier = Modifier.padding(top = 7.dp),
            )

            WideButton(
                text = "Сохранить",
                enabled = form.canSave,
                onClick = onSave,
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
            )
        }
        MascotStage(
            places = newProductSheetPlaces(),
            anchors = anchors,
            pointer = pointer,
            input = form.name,
            speech = emptyList(),
            cue = null,
            night = false,
            onEvent = {},
            modifier = Modifier.matchParentSize(),
        )
    }
    }
}

/** В форме своего продукта Яйцо у реплики, остальные за сценой. */
internal fun newProductSheetPlaces(): Map<Mascot, MascotPlace> =
    Mascot.entries.associateWith { mascot ->
        if (mascot == Mascot.EGG) MascotPlace.Reply(SHEET_SPEECH_ANCHOR) else MascotPlace.Offstage
    }

/**
 * Штрих-код: цифры руками или камерой по кнопке. Опечатка в контрольной цифре красит
 * цифры, а не добавляет строку под полем: форма не прыгает, пока код набирают.
 */
@Composable
private fun BarcodeField(
    value: String,
    wrong: Boolean,
    onValueChange: (String) -> Unit,
    onScan: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = KcalTheme.colors
    val style = KcalTheme.type.macro.copy(color = if (wrong) colors.error else colors.text)

    // Высота — как у полей цифр над ним, и кнопка камеры ей в рост: форма одной сеткой.
    Row(
        modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(KcalShapes.tile))
                .background(colors.bg)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                state = rememberExternalTextField(value, onValueChange),
                inputTransformation = filterInput { it.filter(Char::isDigit).take(BARCODE_DIGITS) },
                textStyle = style,
                cursorBrush = SolidColor(colors.text),
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done, platformImeOptions = digitKeyboard),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "штрих-код" },
            )
            if (value.isEmpty()) Text("штрих-код", style = KcalTheme.type.label, color = colors.text3)
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(KcalShapes.tile))
                .background(colors.chip)
                .clickable(onClick = onScan),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Default.QrCodeScanner,
                contentDescription = "Снять штрих-код",
                tint = colors.text,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/** EAN-13 — самый длинный код на пачке; GTIN-14 — на коробке, и на него тоже хватит. */
private const val BARCODE_DIGITS = 14

/** Поле цифры на 100 г: подпись слева от значения, без рамки — как у веса. */
@Composable
private fun NutrientField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    icon: (@Composable () -> Unit)? = null,
    decimal: Boolean = true,
    placeholder: String = "0",
    /** Тап в поле — вместе с клавиатурой: пустое поле клетчатки берёт подсказку. */
    onTap: (() -> Unit)? = null,
) {
    val colors = KcalTheme.colors
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(colors.bg)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NumberInput(
            value = value,
            onValueChange = onValueChange,
            style = KcalTheme.type.macro,
            placeholder = placeholder,
            modifier = Modifier.weight(1f).onFocusChanged { if (it.hasFocus) onTap?.invoke() },
            decimal = decimal,
        )
        if (icon != null) {
            icon()
        } else {
            Text(label, style = KcalTheme.type.label, color = colors.text2)
        }
    }
}

/**
 * Цифры на 100 г из полей. Поле, которого человек не трогал, сохраняет свои сотые:
 * иначе «2,95» округлилось бы до «3» на одном только открытии шита, и правка ушла бы
 * к людям, которой никто не делал.
 */
private fun per100Nutriments(
    entry: DiaryEntryEntity,
    kcal: String,
    prot: String,
    fat: String,
    carb: String,
    fiber: String,
): Nutriments? {
    val kcalValue = kcal.toIntOrNull()?.takeIf { it >= 0 } ?: return null
    // Клетчатку можно не знать: пустое поле — не ноль, а честное «неизвестно».
    val fiberValue = if (fiber.isBlank()) null else centigrams(fiber, entry.fiber100) ?: return null
    return Nutriments(
        kcal100 = kcalValue,
        prot100 = centigrams(prot, entry.prot100) ?: return null,
        fat100 = centigrams(fat, entry.fat100) ?: return null,
        carb100 = centigrams(carb, entry.carb100) ?: return null,
        fiber100 = fiberValue,
    )
}

private fun centigrams(text: String, original: Int?): Int? =
    if (original != null && text == original.gramsField()) original
    else parseCentigrams(text)

/** Сотые грамма в поле: «2,9», «2,95», «3» — без хвостовых нулей. */
private fun Int.gramsField(): String = exactCentigrams(this)

/**
 * Справочная клетчатка продукта с таким названием — ищется, когда набор затих.
 * Название сменилось — старая подсказка гаснет сразу.
 */
@Composable
private fun rememberFiberHint(name: String, fiberHint: suspend (String) -> Int?): Int? {
    val hint by produceState<Int?>(null, name) {
        value = null
        delay(FIBER_HINT_PAUSE_MS)
        value = fiberHint(name)
    }
    return hint
}

private const val FIBER_HINT_PAUSE_MS = 300L

/** Пустое поле клетчатки: справочное «~7,5» серым; не знаем — прочерк, а не ноль. */
internal fun fiberPlaceholder(hint: Int?): String = hint?.let { "~${it.gramsField()}" } ?: "–"

/** Что впишет тап по полю клетчатки: подсказку — только в пустое; `null` — ничего. */
internal fun fiberOnTap(value: String, hint: Int?): String? = hint?.takeIf { value.isEmpty() }?.gramsField()

/** Шаг веса: два тапа быстрее, чем вызвать клавиатуру и напечатать «210». */
@Composable
private fun StepButton(label: String, onClick: () -> Unit) {
    val colors = KcalTheme.colors
    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(CircleShape)
            .background(colors.chip)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = KcalTheme.type.number, color = colors.text)
    }
}

/** Общая обвязка шита: своя поверхность, свой радиус, отступы под навигацию. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) =
    SheetOn(onDismiss, rememberModalBottomSheetState(skipPartiallyExpanded = true), content)

/**
 * Шит начал уезжать вниз. Закрытие он сообщает только доехав, а экран за ним снимает
 * размытие сразу — вместе с уходом шита, а не после.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal fun sheetLeaving(current: SheetValue, target: SheetValue): Boolean =
    current != SheetValue.Hidden && target == SheetValue.Hidden

/** Шит начал уходить (`true`) или снова раскрылся: экрану за ним — снять или вернуть размытие. */
internal val LocalSheetLeaving = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/** Тот же шит с состоянием снаружи — тому, кто сам уводит его вниз перед действием. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SheetOn(onDismiss: () -> Unit, state: SheetState, content: @Composable () -> Unit) {
    val colors = KcalTheme.colors
    val leaving = LocalSheetLeaving.current
    LaunchedEffect(state) {
        snapshotFlow { sheetLeaving(state.currentValue, state.targetValue) }.collect(leaving)
    }
    DisposableEffect(state) { onDispose { leaving(false) } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        // Планшет повернули с открытой клавиатурой — на миг она «во всё окно», и высоты шиту не остаётся.
        // Нулевую высоту Material запоминает как «закрыт», и шит застревал под клавиатурой, без затемнения.
        modifier = Modifier.requiredHeightIn(min = 1.dp),
        // Шит светлее ленты, а затемнение за ним гуще: одного цвета с перепиской
        // он с ней сливался, и было непонятно, где кончается окно. Поля внутри —
        // наоборот, цвета ленты: углублены в светлую карточку.
        containerColor = colors.surface,
        contentColor = colors.text,
        scrimColor = Color(0xFF1C1914).copy(alpha = 0.6f),
        shape = RoundedCornerShape(topStart = KcalShapes.sheet, topEnd = KcalShapes.sheet),
    ) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
                .navigationBarsPadding()
                .imePadding()
        ) {
            content()
        }
    }
}

/**
 * Поле для целого числа.
 *
 * `BasicTextField`, а не `OutlinedTextField`: в обводке и плавающей подписи
 * Material нет ничего от этого экрана, а кегль числа здесь задаётся по месту —
 * от 15sp на плитке до 34sp у веса.
 */
@Composable
internal fun NumberInput(
    value: String,
    onValueChange: (String) -> Unit,
    style: TextStyle,
    placeholder: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Done,
    /** Граммы на 100 г с дробью — «2,9»; вес порции и калории — целые. */
    decimal: Boolean = false,
) {
    val colors = KcalTheme.colors

    // Курсора наготове нет: клавиатура появляется, только когда по полю тапнули.
    Box(modifier) {
        BasicTextField(
            state = rememberExternalTextField(value, onValueChange),
            inputTransformation = filterInput { text ->
                if (decimal) decimalInput(text) else text.filter(Char::isDigit).take(MAX_DIGITS)
            },
            textStyle = style.copy(color = colors.text),
            cursorBrush = SolidColor(colors.text),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number,
                imeAction = imeAction,
                platformImeOptions = digitKeyboard,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        if (value.isEmpty()) {
            Text(placeholder, style = style, color = colors.text3)
        }
    }
}

/**
 * Граммы с дробью из того, что набрано: цифры и одна запятая, не больше двух знаков
 * после неё — цифры хранятся в сотых грамма. Точка становится запятой: на разных
 * клавиатурах разделитель разный, а читается у нас запятая.
 */
internal fun decimalInput(text: String): String {
    val out = StringBuilder()
    var separator = -1
    for (char in text) {
        when {
            char.isDigit() -> if (separator < 0 || out.length - separator <= DECIMALS) out.append(char)
            (char == ',' || char == '.') && separator < 0 -> {
                separator = out.length
                out.append(',')
            }
        }
    }
    return out.toString().take(MAX_DIGITS + 1 + DECIMALS)
}

private const val GRAMS_STEP = 10
private val GRAMS_SIZE = 48.sp
private val GRAMS_WIDTH = 118.dp
private const val MIN_GRAMS = 1
private const val MAX_DIGITS = 5
private const val DECIMALS = 2
