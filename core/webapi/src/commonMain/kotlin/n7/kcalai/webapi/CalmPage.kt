package n7.kcalai.webapi

/**
 * На странице прогулки главный — мир. Клик мимо дневника убирает его, следующий клик возвращает; клики по самому
 * дневнику — обычные. Мира нет — прятаться не от чего.
 *
 * @param shown виден ли дневник сейчас
 * @param onDiary клик пришёлся на колонку дневника или панель шагов
 * @return виден ли после клика
 */
fun diaryAfterClick(world: Boolean, shown: Boolean, onDiary: Boolean): Boolean = !world || !shown || onDiary

/**
 * Чей день показывает панель шагов. Над миром прогулки — всегда сегодняшний: скорость и шаги идут сейчас, и
 * листание дневника их не прячет. Без мира панель — часть сегодняшнего дня и на прошлых её нет.
 *
 * @param shown открытый в дневнике день
 * @param todaySeen последний виденный сегодняшний
 */
fun walkPanelDay(shown: WebDay, todaySeen: WebDay?, world: Boolean): WebDay? = if (world) todaySeen else shown.takeIf { it.date == it.today }
