package n7.kcalai.feature.diary

import n7.kcalai.model.CENTIGRAMS_PER_GRAM
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.datetime.LocalDate
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.model.DEFAULT_STEPS_GOAL
import n7.kcalai.model.FiberTotal
import n7.kcalai.model.Mascot
import n7.kcalai.model.NutrimentTotals
import n7.kcalai.model.formatDateCaps
import n7.kcalai.model.formatDateShort
import n7.kcalai.model.formatFiber
import n7.kcalai.repositories.DaySummary
import n7.kcalai.ui.CapsLabel
import n7.kcalai.ui.KcalShapes
import n7.kcalai.ui.KcalTheme
import n7.kcalai.ui.Macro
import n7.kcalai.ui.MiniBar
import n7.kcalai.ui.SproutIcon
import n7.kcalai.ui.colors
import n7.kcalai.ui.mascot.mascot
import n7.kcalai.ui.tileLabel

/**
 * Шапка: дата, остаток, три макроса и неделя.
 *
 * Закреплена, а не уезжает со лентой, и сжимается при прокрутке. Это разрешение
 * старого противоречия: полная шапка занимает треть небольшого экрана, но остаток
 * до цели — единственное число, за которым трекер и открывают, и терять его
 * из вида при прокрутке нельзя. Поэтому при скролле от неё остаётся одна строка.
 *
 * Полосы прогресса калорий здесь нет намеренно: остаток уже стоит крупным числом,
 * а полоса повторяла бы ту же величину второй раз, отбирая место у недели.
 *
 * Лента идёт под шапкой, фон — матовое стекло с mesh-градиентом ([meshGlass]).
 */
@Composable
fun Header(
    date: LocalDate,
    today: LocalDate,
    onSelectDay: (Long) -> Unit,
    totals: NutrimentTotals,
    fiber: FiberTotal,
    fiberGoal: Int,
    goal: DailyGoalEntity?,
    week: List<DaySummary>,
    collapsed: Boolean,
    emptyHomes: Set<Mascot>,
    onOpenGoal: () -> Unit,
    onFiberTap: () -> Unit,
    modifier: Modifier = Modifier,
    /** Шаги по дням недели — полосками под столбиками. */
    weekSteps: Map<Long, Int> = emptyMap(),
    stepsGoal: Int = DEFAULT_STEPS_GOAL,
    /** Широкое окно: сводка стоит панелью слева от ленты, во всю высоту, и отделена от неё чертой справа. */
    pane: Boolean = false,
    /** Поле слева от содержимого панели: стекло идёт до края окна, цифры — нет. */
    startInset: Dp = 0.dp,
) {
    val colors = KcalTheme.colors
    val past = date < today
    val toToday = { onSelectDay(today.toEpochDays()) }
    val edge = if (pane) {
        Modifier.drawBehind {
            val x = size.width - 1.dp.toPx() / 2
            drawLine(colors.line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
        }
    } else {
        Modifier
    }

    Column(modifier.fillMaxWidth().meshGlass().then(edge).statusBarsPadding().padding(start = startInset)) {
        AnimatedVisibility(
            visible = !collapsed,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            // Сверху почти без поля: строка состояния уже отделяет шапку от края,
            // а пустота над датой — первое, что видно на экране, и она ничего не несёт.
            BoxWithConstraints(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp)) {
                val room = maxWidth
                val numberSize = KcalTheme.type.number.fontSize
                val numberWidth = with(LocalDensity.current) { tileNumberWidth(numberSize) }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    RemainingRow(date, past, totals, goal, fiber, fiberGoal, onOpenGoal, onFiberTap, toToday, room)
                    MacroTiles(
                        totals,
                        goal,
                        emptyHomes,
                        onOpenGoal,
                        stacked = tilesStacked(room, numberWidth),
                        numberScale = tileNumberScale(room, numberWidth),
                    )
                    // Один день — одна переписка: тап по столбику открывает его ленту.
                    WeekChart(week, selected = date.toEpochDays(), onSelectDay = onSelectDay, steps = weekSteps, stepsGoal = stepsGoal)
                }
            }
        }

        AnimatedVisibility(
            visible = collapsed,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            CompactRow(date, past, totals, goal, fiber, fiberGoal, onFiberTap, toToday)
        }

        if (!pane) HorizontalDivider(color = colors.line)
    }
}

/**
 * Дата и остаток.
 *
 * Крупным числом стоит остаток, а не съеденное, и это главное решение экрана:
 * трекер открывают с вопросом «сколько мне ещё можно», а не «сколько я уже съел».
 * Второе выводится из первого, обратное — нет.
 *
 * Заголовка «Дневник» нет: что это дневник, видно и так. Дата стоит на одной
 * линии с крупным числом, под ней — клетчатка.
 *
 * Калории крупно один раз. Строка «1470 / 2100» под числом повторяла их же,
 * а цель видна тапом по числу и пунктиром на графике недели.
 */
@Composable
private fun RemainingRow(
    date: LocalDate,
    past: Boolean,
    totals: NutrimentTotals,
    goal: DailyGoalEntity?,
    fiber: FiberTotal,
    fiberGoal: Int,
    onOpenGoal: () -> Unit,
    onFiberTap: () -> Unit,
    onToToday: () -> Unit,
    room: Dp,
) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
    val head = headline(totals.kcal, goal?.kcal?.takeIf { it > 0 }, past)
    val counting by animateIntAsState(head.number, tween(NUMBERS_MS))

    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f).alignByBaseline(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // У прошлого дня дорога назад — стрелка в самой дате: тап возвращает
            // в сегодня. Отдельная кнопка под датой делала шапку выше, и при
            // переходе на прошлый день всё прыгало.
            CapsLabel(
                text = headerDate(date, past, short = dateShortened(room)),
                color = if (past) colors.text else colors.text3,
                modifier = if (past) Modifier.clickable(onClick = onToToday) else Modifier,
            )
            FiberStrip(fiber, fiberGoal, onFiberTap, fiberBarWidth(room))
        }

        // Нажимается весь блок, а не только мелкая строка под числом: в неё
        // попадали с третьего раза, а крупное число, на которое человек
        // смотрит, не отвечало вовсе.
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier
                .alignByBaseline()
                // Главное число экрана облачком не закрывают: тапнул по клетчатке — и «осталось» пропадало под репликой.
                .speechObstacle("hero")
                .clip(RoundedCornerShape(KcalShapes.tile))
                .clickable(onClick = onOpenGoal)
                .padding(start = 8.dp, top = 2.dp, bottom = 2.dp, end = 2.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = counting.toString(),
                    style = type.hero,
                    // Перебор выделяется цветом, но остаётся числом, а не упрёком:
                    // подпись рядом уже сказала, что произошло.
                    color = if (head.over) colors.error else colors.text,
                )
                Text(
                    text = head.label,
                    style = type.label,
                    color = if (head.over) colors.error else colors.text2,
                    modifier = Modifier.padding(start = 5.dp, bottom = 3.dp),
                )
            }

        }
    }
}

/**
 * Три плитки макросов.
 *
 * Тап открывает шит цели — так же, как тап по остатку. Кнопки цели в шапке больше нет: она открывала
 * ровно то же, но занимала место и не говорила, что покажет.
 *
 * @param emptyHomes чьи персонажи ушли из плитки: у них на пустом месте подпись
 * @param stacked плитки тесные — число стоит под домиком, а не рядом, см. [tilesStacked]
 * @param numberScale во сколько раз число мельче обычного, см. [tileNumberScale]
 */
@Composable
private fun MacroTiles(
    totals: NutrimentTotals,
    goal: DailyGoalEntity?,
    emptyHomes: Set<Mascot>,
    onOpenGoal: () -> Unit,
    stacked: Boolean,
    numberScale: Float,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TILE_GAP)) {
        listOf(
            Triple(Macro.PROTEIN, totals.protCg, goal?.prot),
            Triple(Macro.FAT, totals.fatCg, goal?.fat),
            Triple(Macro.CARB, totals.carbCg, goal?.carb),
        ).forEach { (macro, eatenCg, goalGrams) ->
            MacroTile(
                macro = macro,
                eatenCg = eatenCg,
                goalGrams = goalGrams,
                labelShown = macro.mascot in emptyHomes,
                onOpenGoal = onOpenGoal,
                stacked = stacked,
                numberScale = numberScale,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Плитка макроса: число, домик персонажа и полоса.
 *
 * Подписи «БЕЛКИ» над числом нет: персонаж дома сам себе подпись, он узнаётся
 * быстрее слова. Слово встаёт на его место, только когда домик пустует.
 */
@Composable
private fun MacroTile(
    macro: Macro,
    eatenCg: Int,
    goalGrams: Int?,
    labelShown: Boolean,
    onOpenGoal: () -> Unit,
    stacked: Boolean,
    numberScale: Float,
    modifier: Modifier = Modifier,
) {
    val type = KcalTheme.type
    val palette = macro.colors()
    val target = goalGrams?.takeIf { it > 0 }
    val eaten = eatenCg / CENTIGRAMS_PER_GRAM
    // Другой день — другие числа: они перетекают, а не подменяются.
    val counting by animateIntAsState(eaten, tween(NUMBERS_MS))

    Column(
        modifier = modifier
            // Облачко хозяина плитки — того же цвета, что она сама, и на ней
            // сливалось бы с ней. Оно встаёт под плиткой, а не на ней.
            .speechObstacle("tile:$macro")
            .clip(RoundedCornerShape(KcalShapes.tile))
            .background(palette.tile)
            .clickable(onClick = onOpenGoal)
            // Сверху поля меньше, чем было: над числом стоял пустой воздух — домик
            // персонажа выше числа, и плитка тянулась под него.
            .padding(start = TILE_SIDE, end = TILE_SIDE, top = 6.dp, bottom = 8.dp)
            .semantics {
                contentDescription = buildString {
                    append(macro.tileLabel.lowercase())
                    append(" $eaten")
                    if (target != null) append(" из $target")
                    append(" грамм")
                }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val numberStyle = with(LocalDensity.current) { type.number.copy(fontSize = tileNumberSize(type.number.fontSize, numberScale)) }
        val number = @Composable {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("$counting", style = numberStyle, color = KcalTheme.colors.text, maxLines = 1, softWrap = false)
                // Без цели знаменателя нет вовсе: «96/0» читалось бы как перебор,
                // а «96» — как то, что и есть, съеденные граммы.
                if (target != null) {
                    Text(
                        "/$target",
                        style = numberStyle.copy(fontWeight = FontWeight.W500),
                        color = palette.text,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        // Дом персонажа, который говорит об этом макросе в ленте: по плитке
        // человек и узнаёт, кто есть кто. Сам персонаж — слоем сверху,
        // и пока он в ленте, на пустом месте стоит слово.
        val home = @Composable {
            Box(
                modifier = Modifier.size(width = HOME_WIDTH, height = 28.dp).mascotAnchor(homeAnchor(macro.mascot)),
                contentAlignment = Alignment.BottomEnd,
            ) {
                // Полное имя — чтобы не взялась версия для Row снаружи: она здесь недоступна.
                androidx.compose.animation.AnimatedVisibility(visible = labelShown, enter = fadeIn(), exit = fadeOut()) {
                    Text(
                        text = macro.tileLabel,
                        style = type.capsTile,
                        color = palette.text,
                        maxLines = 1,
                        softWrap = false,
                        // «УГЛЕВ.» чуть шире домика: слово выходит влево, в зазор у числа,
                        // а не переносится и не режется.
                        modifier = Modifier
                            .wrapContentWidth(align = Alignment.End, unbounded = true)
                            .padding(bottom = 3.dp),
                    )
                }
            }
        }
        if (stacked) {
            Box(Modifier.align(Alignment.End)) { home() }
            number()
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f)) { number() }
                home()
            }
        }

        // Место под полосу есть всегда: у дня без цели её нет, и без запаса плитки
        // были ниже — при переходе между днями шапка прыгала.
        if (target != null) {
            MiniBar(fraction = eaten.toFloat() / target, fill = palette.fill)
        } else {
            Spacer(Modifier.height(MINI_BAR_HEIGHT))
        }
    }
}

/**
 * Клетчатка дня — компактно, под датой: росток, короткая полоса и «9/29».
 *
 * Тема Зёрнышка: росток — его хохолок, цвет — его зелёный, только темнее. Своей
 * строки во всю ширину у неё нет: место под датой освободилось, когда калории
 * перестали повторяться под крупным числом. Полоса только растёт: клетчатка —
 * минимум, перебора у неё нет.
 */
@Composable
private fun FiberStrip(fiber: FiberTotal, goalGrams: Int, onTap: () -> Unit, barWidth: Dp) {
    val palette = KcalTheme.colors.fiber
    val shown = formatFiber(fiber) ?: "–"
    Row(
        // Тап по клетчатке — Зёрнышко говорит, что это за число: подписи «клетчатка» у полосы нет.
        modifier = Modifier
            .clickable(onClick = onTap)
            .clearAndSetSemantics { contentDescription = "клетчатка $shown из $goalGrams грамм" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SproutIcon(palette.fill, size = 12.dp)
        MiniBar(
            fraction = fiber.cg / CENTIGRAMS_PER_GRAM.toFloat() / goalGrams,
            fill = palette.fill,
            height = 5.dp,
            // Вес отдаёт полосе то, что осталось от чисел: при крупном шрифте сжимается она.
            modifier = Modifier.weight(1f, fill = false).padding(horizontal = 6.dp).width(barWidth),
        )
        Text(
            shown,
            style = KcalTheme.type.macro.copy(fontWeight = FontWeight.W700),
            color = palette.text,
            maxLines = 1,
            softWrap = false,
        )
        Text("/$goalGrams", style = KcalTheme.type.macro, color = palette.text, maxLines = 1, softWrap = false)
    }
}

/** Сжатая шапка: дата и остаток. Всё остальное при прокрутке уступает место ленте. */
@Composable
private fun CompactRow(
    date: LocalDate,
    past: Boolean,
    totals: NutrimentTotals,
    goal: DailyGoalEntity?,
    fiber: FiberTotal,
    fiberGoal: Int,
    onFiberTap: () -> Unit,
    onToToday: () -> Unit,
) {
    val colors = KcalTheme.colors
    val type = KcalTheme.type
    val head = headline(totals.kcal, goal?.kcal?.takeIf { it > 0 }, past)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // В свёрнутой шапке недели нет — а дорога назад к сегодня нужна и здесь: стрелкой в дате,
        // как в раскрытой. Прошлый день — коротко: с полным днём недели числу справа не хватало места.
        BoxWithConstraints(Modifier.weight(1f)) {
            CapsLabel(
                text = headerDate(date, past, short = past || maxWidth < COMPACT_DATE_MIN),
                color = if (past) colors.text else colors.text3,
                modifier = if (past) Modifier.clickable(onClick = onToToday) else Modifier,
            )
        }
        // Клетчатка остаётся и в сжатой шапке: это то, ради чего её считают.
        Row(Modifier.clickable(onClick = onFiberTap), verticalAlignment = Alignment.CenterVertically) {
            SproutIcon(colors.fiber.fill, size = 11.dp)
            Text(
                "${formatFiber(fiber) ?: "–"}/$fiberGoal",
                style = type.label,
                color = colors.fiber.text,
                modifier = Modifier.padding(start = 3.dp, end = 12.dp),
            )
        }
        Text(
            text = head.number.toString(),
            style = type.number,
            color = if (head.over) colors.error else colors.text,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = head.label,
            style = type.label,
            color = if (head.over) colors.error else colors.text2,
        )
    }
}

/** Дата в шапке. У прошлого дня — со стрелкой назад: тап по ней возвращает в сегодня. */
fun headerDate(date: LocalDate, past: Boolean, short: Boolean = false): String {
    val shown = if (short) formatDateShort(date) else formatDateCaps(date)
    return if (past) "← $shown" else shown
}

/**
 * Число в плитке макроса — под домиком, а не рядом.
 *
 * «101/140» рядом с домиком помещается не во всякую плитку: в панели планшета и в узком окне знаменатель
 * ломался по цифре на строку. Решает только ширина [room] всего ряда, а не сами числа: иначе плитка
 * вырастала бы посреди дня от очередной записи.
 *
 * @param numberWidth место под самое длинное число: растёт вместе со шрифтом системы
 */
internal fun tilesStacked(room: Dp, numberWidth: Dp): Boolean =
    tileWidth(room) < TILE_SIDE * 2 + HOME_WIDTH + numberWidth

/**
 * Во сколько раз число плитки мельче обычного, чтобы встать в неё целиком. При крупном шрифте системы
 * «108/241» не влезало в плитку панели и без домика, и последняя цифра обрезалась. Решает тоже ширина, а не число.
 */
internal fun tileNumberScale(room: Dp, numberWidth: Dp): Float =
    ((tileWidth(room) - TILE_SIDE * 2) / numberWidth).coerceAtMost(1f)

/** Место под «101/140» шрифтом [fontSize]: моноширинный знак — 0,6 его высоты. */
internal fun Density.tileNumberWidth(fontSize: TextUnit): Dp = fontSize.toDp() * TILE_NUMBER_EMS

/** [fontSize], уменьшенный в [scale] раз на экране: в sp уменьшать нельзя, Android растит их не линейно. */
internal fun Density.tileNumberSize(fontSize: TextUnit, scale: Float): TextUnit = (fontSize.toDp() * scale).toSp()

private fun tileWidth(room: Dp): Dp = (room - TILE_GAP * 2) / 3

/** Полная дата рядом с крупным числом не встаёт. */
internal fun dateShortened(room: Dp): Boolean = room < FULL_DATE_MIN

/** Полоса клетчатки: заметная, но короче даты. Где тесно, уступает место она, а не «8/30» рядом с ней. */
internal fun fiberBarWidth(room: Dp): Dp = if (dateShortened(room)) FIBER_BAR_TIGHT else FIBER_BAR_WIDTH

/** Что крупно в шапке: число и подпись к нему. Других чисел калорий рядом нет. */
data class Headline(val number: Int, val label: String, val over: Boolean)

/**
 * Крупное число шапки.
 *
 * Сегодня — сколько ещё можно: трекер открывают с этим вопросом. Про прошедший
 * день «осталось» — неправда, оставаться больше нечему: крупно стоит съеденное,
 * а под ним — как это вышло относительно цели того дня.
 */
fun headline(eatenKcal: Int, targetKcal: Int?, past: Boolean): Headline {
    // Без цели — съеденное: цель задаётся тапом по самому числу.
    if (targetKcal == null) return Headline(eatenKcal, "съедено", over = false)
    val over = eatenKcal > targetKcal
    return if (past) {
        // Перебор прошлого дня — цветом числа; сколько именно, говорит реплика в ленте.
        Headline(number = eatenKcal, label = "съедено", over = over)
    } else {
        Headline(number = abs(targetKcal - eatenKcal), label = if (over) "перебор" else "осталось", over = over)
    }
}


/** Между плитками макросов. */
private val TILE_GAP = 6.dp

/** Поле плитки слева и справа. */
private val TILE_SIDE = 8.dp

/** Ширина домика персонажа в плитке. */
private val HOME_WIDTH = 36.dp

/** «101/140» — семь моноширинных знаков по 0,6 высоты. */
private const val TILE_NUMBER_EMS = 0.6f * 7

/** Уже — «← понедельник, 21 дек» не помещается рядом с крупным числом. */
private val FULL_DATE_MIN = 316.dp

/** Столько нужно самой длинной дате в свёрнутой шапке: «воскресенье, 14 сент». */
private val COMPACT_DATE_MIN = 172.dp

/** Высота полосы макроса — та же, что у MiniBar по умолчанию. */
private val MINI_BAR_HEIGHT = 4.dp

/** Полоса клетчатки под датой: заметная, но короче строки даты. */
private val FIBER_BAR_WIDTH = 72.dp

/** Она же в панели планшета и в узком окне. */
private val FIBER_BAR_TIGHT = 48.dp

/** За сколько числа и полосы шапки перетекают к значениям другого дня. */
private const val NUMBERS_MS = 260
