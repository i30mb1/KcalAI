package n7.kcalai.ui

import androidx.compose.ui.text.input.PlatformImeOptions

/**
 * Клавиатура поля, куда вписывают число, — в добавок к `KeyboardType.Number` и `Decimal`.
 *
 * На iPad у цифровой клавиатуры нет своего вида: вместо неё открывается обычная буквенная, и цифры
 * там прячутся за смахиванием по клавише. Поэтому там просим раскладку, которая открывается сразу
 * на цифрах. На остальных платформах добавлять нечего — `null`.
 */
expect val digitKeyboard: PlatformImeOptions?
