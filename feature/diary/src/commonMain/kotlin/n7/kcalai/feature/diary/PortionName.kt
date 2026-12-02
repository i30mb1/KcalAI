package n7.kcalai.feature.diary

import n7.kcalai.model.MascotLine
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.feedName
import n7.kcalai.model.FoodRef
import n7.kcalai.model.Mascot
import n7.kcalai.model.needsShortName
import n7.kcalai.model.parseFoodRef
import n7.kcalai.model.suggestShortName

/**
 * Имени у длинного товара ещё нет: заголовок порции предлагает его сам, и сохранение порции его запоминает.
 * Свой продукт человек назвал сам — его название не трогаем.
 */
internal fun DiaryEntryEntity.awaitsShortName(): Boolean =
    shortName.isNullOrBlank() && needsShortName(displayName) && parseFoodRef(foodRef) !is FoodRef.User

/** Что в заголовке шита порции: своё короткое имя, у длинного товара без него — подсказка, иначе как в ленте. */
internal fun portionTitle(entry: DiaryEntryEntity): String =
    entry.takeIf { it.awaitsShortName() }?.let { suggestShortName(it.displayName) } ?: entry.feedName

/**
 * Реплика Яйца в шите порции, пока у длинного товара нет своего имени: заголовок можно поправить.
 * Сохранил порцию — имя запомнилось, и Яйцо об этом больше не говорит.
 */
internal fun portionNameSpeech(entry: DiaryEntryEntity): MascotLine? =
    if (entry.awaitsShortName()) MascotLine(Mascot.EGG, "Название длинное, в ленте зову короче. Поправь, если не так.") else null
