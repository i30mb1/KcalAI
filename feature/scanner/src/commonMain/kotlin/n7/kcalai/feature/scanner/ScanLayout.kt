package n7.kcalai.feature.scanner

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import n7.kcalai.ui.KcalTheme

/*
 * Размеры и раскладка окна съёмки — общие для платформ.
 *
 * Своя у платформ только камера: превью, кадры и штрих-код. Где стоит рамка,
 * сколько места занимает панель и как выглядит кнопка — одно и то же, и
 * расходиться этому незачем: окно на обеих платформах одно и то же окно.
 */

/** Что стоит внизу окна. Анимируется смена вида, а не каждое изменение внутри. */
internal sealed interface Bottom {
    data class Hint(val searching: Boolean) : Bottom
    data class Code(val searching: Boolean) : Bottom
    data class Card(val state: ScanState) : Bottom
}

/** @param fits рамка помещается над панелью целиком */
internal class ViewfinderWindow(val top: Dp, val height: Dp, val width: Dp, val fits: Boolean)

/**
 * Где окно видоискателя: полоса под штрих-код (fit = 0) или окно под таблицу (fit = 1).
 *
 * Полоса — чуть выше середины свободного места: штрих-код узкий, а не таблица. Окно
 * под таблицу — от персонажей до низа кадра: кадр стоит по ширине от верха, и ниже
 * него только карточка.
 *
 * Полоса под код не шире [CODE_WINDOW_MAX]: на раскрытом складном щель во весь экран
 * не подсказывает, куда наводить. Таблица — во всю ширину кадра.
 *
 * @param codePanel что закрывает низ на шаге кода: ввод цифр с клавиатурой
 * @param cardPanel что закрывает низ в карточке
 * @param fillsWindow кадр во всё окно, а не по ширине от верха, см. [ScanCamera.fillsWindow]
 */
internal fun viewfinderWindow(
    width: Dp,
    height: Dp,
    shelfTop: Dp,
    codePanel: Dp,
    cardPanel: Dp,
    fit: Float,
    fillsWindow: Boolean = false,
): ViewfinderWindow {
    val free = height - codePanel
    val codeRoom = free - shelfTop - 12.dp
    val codeHeight = minOf(height * CODE_WINDOW_SHARE, codeRoom).coerceAtLeast(MIN_WINDOW)
    val codeTop = maxOf((free - codeHeight) * 0.42f, shelfTop)

    val tableTop = shelfTop + SHELF_HEIGHT + 10.dp
    val picture = if (fillsWindow) height else width * 4f / 3f
    val aboveCard = height - cardPanel
    // Рамка доходит до карточки — оставляем место под варианты названия, пока самой рамке его хватает.
    // Запас растёт плавно: рамка не прыгает, пока карточку поднимает клавиатура.
    val choices = (picture - aboveCard).coerceIn(0.dp, NAME_CHOICES_HEIGHT)
    val tableBottom = maxOf(
        minOf(picture, aboveCard) - choices - 12.dp,
        minOf(picture, aboveCard, tableTop + MIN_WINDOW + 12.dp) - 12.dp,
    )
    val tableHeight = (tableBottom - tableTop).coerceAtLeast(MIN_WINDOW)

    val tableWidth = width - WINDOW_INSET * 2
    val codeWidth = codeWindowWidth(width)

    return ViewfinderWindow(
        top = lerp(codeTop, tableTop, fit),
        height = lerp(codeHeight, tableHeight, fit),
        width = lerp(codeWidth, tableWidth, fit),
        fits = if (fit < 0.5f) codeRoom >= MIN_WINDOW else tableBottom - tableTop >= MIN_WINDOW,
    )
}

/** Ширина полосы под штрих-код. */
internal fun codeWindowWidth(width: Dp): Dp = minOf(width - WINDOW_INSET * 2, CODE_WINDOW_MAX)

/**
 * Персонажи над карточкой уступают ей место: клавиатура съела столько, что окошки чисел
 * под ними не помещаются. Так бывает на планшете лёжа — клавиатура там в полэкрана.
 */
internal fun shelfGivesWay(height: Dp, shelfTop: Dp, keyboard: Dp): Boolean =
    keyboard > 0.dp && height - (shelfTop + SHELF_HEIGHT + CARD_GAP) - keyboard < TYPING_ROOM_MIN

/**
 * Карточка — сбоку от камеры, а не под ней: лёжа на планшете она закрывала снизу полэкрана, и таблице
 * оставалась щель.
 */
internal fun cardBeside(width: Dp, height: Dp): Boolean =
    width > height && width >= BESIDE_WIDTH_MIN && height >= BESIDE_HEIGHT_MIN

/**
 * С какого приближения начинать этикетку. На широком экране картинка и без него крупная.
 *
 * @param readsSmall читает ли камера мелкую строку без приближения, см. [ScanCamera.readsSmall]
 */
internal fun startZoom(width: Dp, readsSmall: Boolean): Float = if (readsSmall && width >= WIDE_SCREEN) 1f else LABEL_ZOOM

/**
 * Окно выше любого телефона — узкая полоса на планшете. Кадр 4:3 занял бы в ней треть, и рамка тянется
 * до карточки. На телефоне под кадром стоит карточка с запасом под варианты названия — там рамка по кадру.
 */
internal fun tallWindow(width: Dp, height: Dp): Boolean = height > width * 2.3f

@Composable
internal fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(KcalTheme.colors.surface.copy(alpha = 0.92f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(text, style = KcalTheme.type.label, color = KcalTheme.colors.text)
    }
}

/** Верхняя строка: крестик 44 dp и отступы вокруг. Персонажи стоят сразу под ней. */
internal val TOP_BAR_HEIGHT = 56.dp

/** Высота полосы под штрих-код — доля экрана. Код — узкая полоса, а не таблица. */
internal const val CODE_WINDOW_SHARE = 0.22f

/** Шире полоса под штрих-код не бывает: сам код на пачке — сантиметров пять. */
internal val CODE_WINDOW_MAX = 420.dp

/** Шире карточка, ввод кода и ряд персонажей не бывают: на планшете лёжа поле с «12» было бы в четверть экрана. */
internal val SCAN_CONTENT_MAX = 640.dp

/** Ширина карточки сбоку: четыре окошка чисел в ряд и кнопка — как на телефоне. */
internal val CARD_BESIDE_WIDTH = 440.dp

/** Уже окно не делится: рядом с карточкой рамке остаётся не меньше, чем на телефоне. */
private val BESIDE_WIDTH_MIN = 840.dp

/** Ниже — телефон лёжа: карточке сбоку не хватит высоты. */
private val BESIDE_HEIGHT_MIN = 600.dp

/** С этой ширины экран — планшет, а не телефон. */
private val WIDE_SCREEN = 600.dp

/** Отступ рамки от краёв экрана. */
internal val WINDOW_INSET = 24.dp

/** Сколько обычно занимает карточка, пока читает камера: окно под таблицу — выше неё. */
internal val READING_PANEL_HEIGHT = 314.dp

/** Сколько занимает карточка над клавиатурой: название, окошки чисел и клетчатка. */
internal val TYPING_PANEL_HEIGHT = 234.dp

/** Меньше карточке над клавиатурой нельзя: название и окошки чисел вместе с отступами. */
private val TYPING_ROOM_MIN = 160.dp

/** Строка вариантов названия с отступом: появляется, когда камера прочла название, и карточка на столько выше. */
internal val NAME_CHOICES_HEIGHT = 58.dp

/** Просвет между персонажами и карточкой, выросшей до них. */
internal val CARD_GAP = 8.dp

/** Кнопка сохранения с отступом над ней: появляется и над клавиатурой, и карточка на столько выше. */
internal val SAVE_BUTTON_HEIGHT = 60.dp

/** Сколько занимает ввод штрих-кода над клавиатурой: заголовок, цифры и две кнопки. */
internal val CODE_PANEL_HEIGHT = 216.dp

/** Меньше окно не бывает даже на самом низком экране: в него должна влезать строка. */
internal val MIN_WINDOW = 96.dp

/** Переход от кода к этикетке: камера, рамка и приближение — одним движением. */
internal const val FIT_MS = 650

internal const val PANEL_MS = 320

internal const val TICK_MS = 1_000L

/** Пауза перед поиском по названию: дольше смены кадра, короче, чем человек ждёт подсказки. */
internal const val MATCH_DELAY_MS = 700L
