package n7.kcalai.feature.scanner

import n7.kcalai.model.Mascot

/** С чем персонаж сидит над камерой. */
internal enum class MascotMood {
    /** Ждёт своё число с камеры — рука поднята. */
    ASKING,

    /** Своё получил, назвал и ждёт остальных. */
    WAITING,

    /** Камера не справилась — просит вписать руками. */
    TYPING,

    /** Всё заполнено и сходится — просят проверить и сохранить. */
    DONE,
}

/** @param text что персонаж говорит; `null` — молчит: слово сейчас у другого. */
internal data class MascotLine(val mascot: Mascot, val mood: MascotMood, val text: String?)

/**
 * Трое над камерой, пока заполняется карточка: кто с чем сидит и кто из них говорит.
 *
 * Каждый отвечает за свой макрос — тот же, что в его плитке дневника: белки —
 * Яйцо, жиры — Масло, углеводы — Зёрнышко. У калорий и названия своего персонажа
 * нет; о них, когда больше не о чем, говорит Яйцо — староста.
 *
 * Говорит один: первый, кому чего-то не хватает. Остальные молчат и ждут своей
 * очереди — кто своё получил, сидит, поджав ручки, а число его и так стоит в поле
 * карточки. Просить некому — слово у того, чьё число посчитано по калориям и ждёт
 * сверки: промолчать о нём нельзя, даже когда всё сошлось. Иначе итог подводит Яйцо.
 *
 * Голоса — из `specs/2026-11-01-living-mascots-design.md`: к человеку на «ты»,
 * Яйцо собранное и докладывает, Масло мягкое, Зёрнышко торопится. Ни одной
 * выдуманной цифры: числа в репликах — ровно те, что стоят в полях.
 */
internal fun ScanState.mascotLines(): List<MascotLine> {
    // Числа не бьются с БЖУ — хвалить рано, даже если сохранить уже можно.
    val complete = canSave && warning == null
    val wishes = listOf(
        eggLine(complete),
        macroLine(Mascot.BUTTER, fat, BUTTER, complete),
        macroLine(Mascot.GRAIN, carb, GRAIN, complete),
    )
    val speaker = wishes.firstOrNull { it.mood == MascotMood.ASKING || it.mood == MascotMood.TYPING }
        ?: wishes.firstOrNull { it.text != null }
    return wishes.map { if (it === speaker) it else it.copy(text = null) }
}

private fun ScanState.macroLine(mascot: Mascot, field: ScanField, voice: Voice, complete: Boolean) = when {
    isDerived(field) -> MascotLine(mascot, MascotMood.WAITING, voice.derived(field.text))
    complete -> MascotLine(mascot, MascotMood.DONE, voice.done)
    !isMissing(field) -> MascotLine(mascot, MascotMood.WAITING, text = null)
    manual -> MascotLine(mascot, MascotMood.TYPING, voice.typing)
    else -> MascotLine(mascot, MascotMood.ASKING, voice.asking)
}

/**
 * Яйцо говорит о белках, пока они не прочитаны. Потом — о том, что осталось
 * без хозяина: калории, название, не сошедшиеся цифры.
 */
private fun ScanState.eggLine(complete: Boolean): MascotLine {
    val egg = Mascot.EGG
    val macrosRead = listOf(prot, fat, carb).none(::isMissing)
    return when {
        isDerived(prot) -> macroLine(egg, prot, EGG, complete)
        complete -> MascotLine(egg, MascotMood.DONE, EGG.done.takeUnless { isDerived(fat) || isDerived(carb) })
        // Пока не прочитано ничего — сначала о том, почему карточка вообще открылась.
        isMissing(prot) && fromMiss && filledFields == 0 && !manual ->
            MascotLine(egg, MascotMood.ASKING, "Такого ещё нет! Покажи, пожалуйста, белки")
        !macrosRead -> macroLine(egg, prot, EGG, complete = false)
        isMissing(kcal) && manual -> MascotLine(egg, MascotMood.TYPING, "Осталось вписать калории")
        isMissing(kcal) -> MascotLine(egg, MascotMood.ASKING, "Осталось: калории. Покажи эту строку")
        name.text.isBlank() -> MascotLine(egg, MascotMood.ASKING, "Как называется продукт? Впиши сверху")
        else -> MascotLine(egg, MascotMood.ASKING, "Цифры не сходятся. Проверь, пожалуйста")
    }
}

/**
 * Реплики персонажа о своём макросе. Вписать просят без «не вижу»: руками вписывают
 * и тогда, когда камеры нет вовсе, и смотреть персонажу нечем.
 */
private class Voice(
    val asking: String,
    val typing: String,
    /** Своего числа не видно, но оно посчитано по калориям. */
    val derived: (String) -> String,
    /** Всё сошлось. Говорит об этом один — Яйцо; у остальных слова нет. */
    val done: String? = null,
)

private val EGG = Voice(
    asking = "Покажи, пожалуйста, белки",
    typing = "Впиши, пожалуйста, белки",
    derived = { grams -> "Белки по калориям — $grams г. Сверь с пачкой" },
    done = "Всё на месте. Проверь и сохраняй",
)

private val BUTTER = Voice(
    asking = "А я тихонько жду жиры",
    typing = "Впишешь жиры? Я подожду",
    derived = { grams -> "По калориям жиров $grams г. Сойдётся?" },
)

private val GRAIN = Voice(
    asking = "Углеводы, пожалуйста! Погнали!",
    typing = "Впиши углеводы, а? Погнали!",
    derived = { grams -> "Углеводов не вижу — по калориям $grams г! Сверишь?" },
)

/**
 * Строка-инструкция в панели — или `null`, когда говорить нечего.
 *
 * Персонаж говорит, чего не хватает; подсказка — как это дать: навести камеру
 * или нажать на поле. Повторять персонажа она не должна: «впиши белки» и «как
 * называется продукт» он уже сказал. Когда вписывают руками — про строку, которой
 * на пачке нет: у сахара строк «Белки» и «Жиры» нет вовсе, и человек ищет, что
 * вписать в поле, которого на пачке не найти.
 *
 * @param camera доступ к камере есть
 * @param answered человек ответил на запрос доступа
 * @param ocr распознавание на этом устройстве работает
 * @param manual числа вписывают руками
 * @param numbersMissing каких-то чисел с этикетки ещё нет
 * @param paused камеру забрала система, см. [ScanCamera.paused]
 */
internal fun panelHint(
    camera: Boolean,
    answered: Boolean,
    ocr: Boolean,
    manual: Boolean,
    numbersMissing: Boolean,
    paused: Boolean = false,
): String? {
    // Числа вписаны — про камеру и про ноль говорить поздно, а название спрашивает Яйцо.
    if (!numbersMissing) return null
    return when {
        !camera && !answered -> "Жду доступа к камере"
        !camera -> ZERO_HINT
        paused && !manual -> PAUSED_HINT
        !ocr -> "Распознать не выйдет — впиши числа с пачки"
        manual -> ZERO_HINT
        else -> "Держи таблицу КБЖУ в рамке — или нажми на поле и впиши"
    }
}

private const val ZERO_HINT = "Если строки на пачке нет — впиши 0"
