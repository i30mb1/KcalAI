package n7.kcalai.feature.diary

import n7.kcalai.model.MascotLine
import kotlin.math.roundToInt
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.model.HEIGHT_CM_RANGE
import n7.kcalai.model.GoalMacros
import n7.kcalai.model.KCAL_PER_CARB
import n7.kcalai.model.KCAL_PER_FAT
import n7.kcalai.model.KCAL_PER_PROT
import n7.kcalai.model.Mascot
import n7.kcalai.model.Sex
import n7.kcalai.model.suggestedFiber
import n7.kcalai.ui.Macro

/*
 * Цель для новичка по росту, весу и возрасту.
 *
 * Расход по факту (модель 6) появляется только через две недели взвешиваний,
 * а до тех пор новичку не на что опереться, кроме собственной догадки. Формула
 * Миффлина — Сан Жеора ошибается на ±20%, и поэтому она здесь отправная точка,
 * а не ответ: цифры встают в поля шита, человек их правит, а через две недели
 * карточка расхода по факту предложит его собственное число.
 */

/** Подпись выбора в помощнике цели. */
val Sex.title: String
    get() = when (this) {
        Sex.MALE -> "Мужчина"
        Sex.FEMALE -> "Женщина"
    }

/** Сколько человек двигается: множитель к обмену покоя. */
enum class Activity(val factor: Double, val title: String) {
    LOW(1.2, "Мало двигаюсь"),
    LIGHT(1.375, "Хожу, иногда спорт"),
    ACTIVE(1.55, "Спорт 3–5 раз в неделю"),
}

/** Чего человек хочет от веса: доля от расхода. */
enum class Aim(val factor: Double, val title: String) {
    LOSE(0.85, "Похудеть"),
    KEEP(1.0, "Держать вес"),
    GAIN(1.1, "Набрать"),
}

data class Body(
    val sex: Sex,
    val age: Int,
    val heightCm: Int,
    val weightKg: Double,
    val activity: Activity,
    val aim: Aim,
)

/** Цель в тех же единицах, что и шит: ккал и граммы. */
data class GoalSuggestion(val kcal: Int, val prot: Int, val fat: Int, val carb: Int)

/**
 * Калории — расход по формуле с поправкой на цель, белок — от веса, жиры —
 * треть калорий, углеводы — остаток.
 *
 * Белка при похудении и наборе больше: при дефиците он бережёт мышцы,
 * при наборе — строит их. Ниже 1200 ккал без врача не опускаются, и подсказка
 * не опускает.
 */
fun suggestGoal(body: Body): GoalSuggestion {
    val sexTerm = if (body.sex == Sex.MALE) 5.0 else -161.0
    val restingKcal = 10 * body.weightKg + 6.25 * body.heightCm - 5 * body.age + sexTerm
    val kcal = roundToTen(maxOf(restingKcal * body.activity.factor * body.aim.factor, MIN_KCAL.toDouble()))

    val protPerKg = if (body.aim == Aim.KEEP) PROT_KEEP else PROT_CHANGE
    val prot = (body.weightKg * protPerKg).roundToInt()
    val fat = (kcal * FAT_SHARE / KCAL_PER_FAT).roundToInt()
    val carb = ((kcal - prot * KCAL_PER_PROT - fat * KCAL_PER_FAT) / KCAL_PER_CARB.toDouble())
        .roundToInt()
        .coerceAtLeast(0)

    return GoalSuggestion(kcal = kcal, prot = prot, fat = fat, carb = carb)
}

/**
 * Данные из полей — или `null`, пока они неправдоподобны.
 *
 * Опечатка в росте («18» вместо «180») даёт цель, по которой нельзя жить;
 * кнопка «Посчитать» ждёт правдоподобного, а не пересчитывает всё подряд.
 */
fun bodyOrNull(
    sex: Sex?,
    age: String,
    height: String,
    weight: String,
    activity: Activity,
    aim: Aim,
): Body? {
    val years = yearsOrNull(age) ?: return null
    val cm = cmOrNull(height) ?: return null
    val kg = kgOrNull(weight) ?: return null
    return Body(sex ?: return null, years, cm, kg, activity, aim)
}

private fun yearsOrNull(age: String): Int? = age.trim().toIntOrNull()?.takeIf { it in AGE_RANGE }

private fun cmOrNull(height: String): Int? = height.trim().toIntOrNull()?.takeIf { it in HEIGHT_CM_RANGE }

private fun kgOrNull(weight: String): Double? =
    weight.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in WEIGHT_RANGE }

/**
 * Что Яйцо говорит, пока помощник раскрыт: чего ещё не хватает, чтобы посчитать.
 *
 * «Посчитать» ждёт всех четырёх ответов и правдоподобных чисел, см. [bodyOrNull]. Молча
 * погасшая кнопка — тупик: человек вписал рост «18» и не знает, почему она серая.
 * Опечатка называется первой и вместе с числом — её не найти в списке «осталось».
 */
fun helperLine(sex: Sex?, age: String, height: String, weight: String): String {
    val typo = when {
        age.isNotBlank() && yearsOrNull(age) == null -> "Возраст ${age.trim()}"
        height.isNotBlank() && cmOrNull(height) == null -> "Рост ${height.trim()} см"
        weight.isNotBlank() && kgOrNull(weight) == null -> "Вес ${weight.trim()} кг"
        else -> null
    }
    if (typo != null) return "$typo? Похоже на опечатку."

    val missing = listOfNotNull(
        "пол".takeIf { sex == null },
        "возраст".takeIf { age.isBlank() },
        "рост".takeIf { height.isBlank() },
        "вес".takeIf { weight.isBlank() },
    )
    return when (missing.size) {
        0 -> "Всё есть. Жми «Посчитать» — а граммы потом поправишь."
        // Все четыре слова — мужского рода: «остался» подходит любому.
        1 -> "Остался ${missing.single()}."
        HELPER_ANSWERS -> "Расскажи о себе — посчитаю по формуле, а ты поправишь."
        else -> "Осталось: ${missing.dropLast(1).joinToString(", ")} и ${missing.last()}."
    }
}

/**
 * Что встаёт в поля шита цели.
 *
 * Граммы сохранённой цели — как есть. Цель из одних калорий, заведённая до того,
 * как калории стали считаться из граммов, раскладывается 20/30/50: иначе в шите
 * стояли бы нули, и прежние калории пропали бы при первом же сохранении.
 */
fun goalMacros(goal: DailyGoalEntity?): GoalMacros? = when {
    goal == null -> null
    goal.prot + goal.fat + goal.carb > 0 -> GoalMacros(goal.prot, goal.fat, goal.carb)
    goal.kcal > 0 -> GoalMacros(
        prot = (goal.kcal * KCAL_SPLIT_PROT / KCAL_PER_PROT).roundToInt(),
        fat = (goal.kcal * KCAL_SPLIT_FAT / KCAL_PER_FAT).roundToInt(),
        carb = (goal.kcal * KCAL_SPLIT_CARB / KCAL_PER_CARB).roundToInt(),
    )
    else -> null
}

/** Углеводы, с которыми цель даёт [kcal]: белок и жир человек выбрал сам, углеводы — остаток. */
fun carbsFor(kcal: Int, prot: Int, fat: Int): Int =
    ((kcal - prot * KCAL_PER_PROT - fat * KCAL_PER_FAT) / KCAL_PER_CARB.toDouble()).roundToInt().coerceAtLeast(0)

/**
 * Реплика в шите цели.
 *
 * Без неё шит — три пустых поля и ноль, и непонятно, что от человека хотят.
 * Объясняет Яйцо: оно главное в знакомстве. Тап по полю — слово берёт хозяин
 * макроса и говорит про своё, а у раскрытого помощника — своя строка, см. [helperLine].
 *
 * @param focus поле, в котором сейчас курсор
 * @param helper что говорит раскрытый помощник; `null` — он закрыт
 * @param kcal сколько калорий уже складывают граммы в полях
 * @param fiberFocused курсор в поле клетчатки: она росток Зёрнышка, своего макроса у неё нет
 */
fun goalSheetLine(focus: Macro?, helper: String?, kcal: Int, fiberFocused: Boolean = false): MascotLine = when {
    fiberFocused -> MascotLine(Mascot.GRAIN, "Клетчатка — это сытость. Оставь пустым — посчитаю по калориям.")
    focus == Macro.PROTEIN -> MascotLine(Mascot.EGG, "Белок — 1,6–1,8 г на килограмм веса. Бережёт мышцы.")
    focus == Macro.FAT -> MascotLine(Mascot.BUTTER, "Жиры — около трети калорий дня. Спокойно, без перегибов.")
    focus == Macro.CARB -> MascotLine(Mascot.GRAIN, "Углеводы — всё остальное. Топливо на день!")
    helper != null -> MascotLine(Mascot.EGG, helper)
    kcal == 0 -> MascotLine(Mascot.EGG, "Сколько белков, жиров и углеводов в день? Калории сложу сам.")
    else -> MascotLine(Mascot.EGG, "Это твоя цель на день. Поправь граммы — калории пересчитаю.")
}

/** Место у реплики в шите цели — туда перебегает тот, кто говорит. */
const val SHEET_SPEECH_ANCHOR = "sheet-speech"

/**
 * Кто где стоит в шите цели: говорящий — у реплики, остальные — дома, в своих полях.
 *
 * Та же расстановка, что на главном экране: персонаж один и перебегает с места
 * на место, а пустое место в поле подписано буквой.
 */
fun goalSheetPlaces(line: MascotLine): Map<Mascot, MascotPlace> =
    Mascot.entries.associateWith { mascot ->
        if (mascot == line.mascot) MascotPlace.Reply(SHEET_SPEECH_ANCHOR) else MascotPlace.Home
    }

/** Цель клетчатки дня: заданная руками, а без неё — посчитанная по калориям. */
fun fiberGoal(goal: DailyGoalEntity?): Int = goal?.fiber ?: suggestedFiber(goal?.kcal)

/** Цель клетчатки из поля шита; пусто или ноль — своей нет, см. [fiberGoal]. */
fun fiberGoalTyped(text: String): Int? = text.toIntOrNull()?.takeIf { it > 0 }

/** Откуда взята цифра цели: слово в подвале шита и страница за ним. */
data class GoalSource(val title: String, val url: String)

/**
 * На чём стоят цифры помощника и реплик шита: обмен покоя — статья Миффлина и Сан Жеора, белок — обзор
 * исследований о мышцах, жиры и клетчатка — рекомендации ВОЗ. App Store без источников такие расчёты не принимает.
 */
val GOAL_SOURCES = listOf(
    GoalSource("калории", "https://pubmed.ncbi.nlm.nih.gov/2305711/"),
    GoalSource("белок", "https://pubmed.ncbi.nlm.nih.gov/28698222/"),
    GoalSource("жиры и клетчатка", "https://www.who.int/news-room/fact-sheets/detail/healthy-diet"),
)

/** Она же — в карточках магазинов; текст — в `docs/privacy-policy.md`. */
const val PRIVACY_POLICY_URL = "https://i30mb1.github.io/kcalai/policy/"

private fun roundToTen(kcal: Double): Int = (kcal / 10).roundToInt() * 10

/** Сколько ответов нужно помощнику: пол, возраст, рост и вес. */
private const val HELPER_ANSWERS = 4
private const val MIN_KCAL = 1200
private const val KCAL_SPLIT_PROT = 0.2
private const val KCAL_SPLIT_FAT = 0.3
private const val KCAL_SPLIT_CARB = 0.5
private const val PROT_KEEP = 1.6
private const val PROT_CHANGE = 1.8
private const val FAT_SHARE = 0.3

private val AGE_RANGE = 14..100
private val WEIGHT_RANGE = 30.0..300.0
