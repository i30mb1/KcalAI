package n7.kcalai.feature.diary

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import n7.kcalai.database.Choice
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.fiber
import n7.kcalai.database.totals
import n7.kcalai.mascot.MascotQuestion
import n7.kcalai.model.FiberTotal
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.Mascot
import n7.kcalai.model.MealType
import n7.kcalai.model.NutrimentTotals
import n7.kcalai.model.formatTime
import n7.kcalai.model.plus
import n7.kcalai.personal.CLUSTER_GAP_MS
import n7.kcalai.personal.DayOutline
import n7.kcalai.personal.DayPlan
import n7.kcalai.personal.MEAL_WINDOWS
import n7.kcalai.personal.MealGap
import n7.kcalai.repositories.DaySummary

/**
 * Готовая лента дня.
 *
 * Экран её только рисует: ни группировки, ни выбора формулировок, ни решения
 * «что показать вместо остатка» в композициях нет. Причина простая — всё это
 * правила, а правила, размазанные по `@Composable`, невозможно ни прочитать
 * целиком, ни изменить в одном месте.
 */
sealed interface FeedItem {

    /** Ключ для `LazyColumn`: от него зависит, что переиспользуется, а что анимируется. */
    val key: String

    /**
     * «сегодня», «вчера», «четверг, 29 окт» по центру — чья это переписка.
     *
     * Один на ленту: один день — одна переписка, и прошлые дни открываются
     * каждый своей лентой, а не подклеиваются сверху.
     */
    data class DaySeparator(val label: String) : FeedItem {
        override val key get() = "separator"
    }

    /**
     * Исходящий пузырёк: то, что записал человек.
     *
     * @param active сюда попадёт запись, добавленная прямо сейчас
     * @param time время первой записи пузырька
     */
    data class Meal(
        override val key: String,
        val meal: MealType,
        val entries: List<DiaryEntryEntity>,
        val totals: NutrimentTotals,
        val time: String,
        val active: Boolean,
        val fiber: FiberTotal = FiberTotal.ZERO,
        /** Приём, отделённый от своего начала репликой персонажа. */
        val continued: Boolean = false,
        /** Сегодняшний: собран по паузе, а не по приёму, и приём не называет. */
        val timed: Boolean = false,
    ) : FeedItem

    /**
     * Сводка дня: приветствие и раскладка типичного дня. Пока записей нет.
     *
     * @param intro за неделю ни одной записи — персонажи представляются
     * @param needsGoal цели нет — в реплике кнопка, которая её задаёт
     */
    data class Summary(
        val greeting: String,
        val outline: DayOutline?,
        val intro: Boolean = false,
        val needsGoal: Boolean = false,
    ) : FeedItem {
        override val key get() = "summary"
    }

    /**
     * Идея 4: приём пищи, который человек, похоже, забыл записать.
     *
     * @param picked что человек выбрал в ответ. Вопрос после этого не пропадает: лента —
     *        переписка, и он остаётся с отмеченным выбором и погасшими чипсами
     * @param told кто уже спросил об этом сообщением: слова второй раз не нужны, остаются варианты еды под ним
     */
    data class Gap(val gap: MealGap, val picked: FoodCandidate? = null, val told: Mascot? = null) : FeedItem {
        override val key get() = "gap-${gap.meal}"
    }

    /**
     * Идея 5: остаток и чем его закрыть. [mealTitle] — «на ужин», по текущему часу.
     *
     * @param declined человек ответил «Не предлагай»: пузырёк остаётся в переписке с этим ответом,
     *        варианты гаснут, а подсказка молчит месяц
     */
    data class Remaining(val plan: DayPlan, val mealTitle: String, val declined: Boolean = false) : FeedItem {
        override val key get() = "remaining"
    }

    /**
     * Съедено больше цели. Стоит в конце ленты вместо остатка.
     *
     * @param past день прошёл: это итог, и обещать «завтра это учтётся» поздно
     */
    data class Over(val overKcal: Int, val past: Boolean = false) : FeedItem {
        override val key get() = "over"
    }

    /**
     * Шаги дня — тихая плашка после записей, одна на день: число меняется на месте, новой не добавляется.
     * Тап открывает цель шагов и рост.
     *
     * @param liveKmh темп, пока идут по дорожке: на плашке горит огонёк; иначе `null`
     */
    data class Steps(val steps: Int, val goal: Int, val liveKmh: Double? = null) : FeedItem {
        override val key get() = "steps"
    }

    /**
     * Прошлый день без записей: не утренняя сводка, а приглашение дописать.
     *
     * «Доброе утро!» над вчерашним днём было бы неправдой,
     * а пустая лента — непонятной: сломано или правда ничего.
     */
    data object EmptyDay : FeedItem {
        override val key get() = "empty-day"
    }

    /**
     * Набранное не находится. Ответ репликой, а не строкой в композере.
     *
     * @param assist что здесь может нейросеть: см. [Assist]
     */
    data class NotFound(val query: String, val assist: Assist = Assist.NONE) : FeedItem {
        override val key get() = "not-found"
    }

    /**
     * Вопрос человека к дневнику — исходящий пузырёк, как приём пищи.
     *
     * Живёт до конца сессии экрана, как [Reply]: вопрос и ответ — разговор,
     * а не запись дневника.
     */
    data class Question(val id: Int, val text: String, val time: String) : FeedItem {
        override val key get() = "question-$id"
    }

    /**
     * Ответ нейросети на [Question]. Растёт по мере того, как модель его пишет.
     *
     * @param done модель закончила: пока нет, вместо пустого текста — многоточие
     */
    data class Answer(val id: Int, val text: String, val time: String, val done: Boolean) : FeedItem {
        override val key get() = "answer-$id"
    }

    /**
     * Вес записан. Реплика живёт до конца сессии экрана.
     *
     * [id] — порядковый номер реплики. Ключ по весу и времени схлопнул бы два
     * взвешивания одной минутой в один элемент, а `LazyColumn` на повторяющемся
     * ключе падает.
     */
    data class WeightLogged(val id: Int, val grams: Int, val time: String) : FeedItem {
        override val key get() = "weight-$id"
    }

    /**
     * Очередь отправки на сервер: что скопилось и кнопка «отправить».
     *
     * Воркеры шлют сами, но молча — а человеку надо видеть, что ушло.
     * Пузырёк появляется, только пока очередь не пуста. Отправленный остаётся
     * в переписке с погасшей кнопкой, и ответ встаёт под ним.
     *
     * @param id номер реплики сессии: отправленный пузырёк остаётся, и новая очередь
     *        встаёт отдельным — со своим ключом
     * @param done отправка кончилась, кнопка погасла
     */
    data class Outbox(
        val count: OutboxCount,
        val sending: Boolean,
        val id: Int = 0,
        val done: Boolean = false,
        /** «Не сейчас»: кнопки погасли, ничего не ушло. */
        val declined: Boolean = false,
    ) : FeedItem {
        override val key get() = "outbox-$id"
    }

    /** Ответ на действие: «Отправил 2 продукта, спасибо!» Живёт до конца сессии экрана, как [WeightLogged]. */
    data class Reply(val id: Int, val text: String, val time: String) : FeedItem {
        override val key get() = "reply-$id"
    }

    /**
     * Запись удалена — и её можно вернуть.
     *
     * Удаление идёт без вопроса «вы уверены?»: на десятой записи за день он
     * дороже самой опечатки. Но без отмены случайный тап стирал запись насовсем,
     * поэтому ответ на удаление несёт кнопку «Вернуть». После возврата реплика
     * остаётся в переписке, а кнопка гаснет: второй тап вставил бы запись ещё раз.
     *
     * [entry] — снимок записи целиком: вернуть надо ту же запись, а не похожую.
     *
     * @param restored запись вернули — кнопка погасла
     */
    /**
     * Удалённые записи — одной репликой на несколько минут: удалил подряд — «Вернуть» возвращает всё.
     *
     * @param at когда удалили последнюю, мс: к реплике моложе пяти минут дописываются следующие
     */
    data class Deleted(
        val id: Int,
        val entries: List<DiaryEntryEntity>,
        val time: String,
        val restored: Boolean = false,
        val at: Long = 0,
    ) : FeedItem {
        override val key get() = "deleted-$id"
    }

    /**
     * Сообщение персонажа из базы — сказанное или спрошенное.
     *
     * Хранится в базе, а не в сессии, — и поэтому стоит в переписке дня, когда
     * человек откроет приложение по уведомлению: персонаж действительно ему писал.
     * Встаёт между пузырьками по времени, когда сказано, см. [interleave].
     */
    sealed interface Message : FeedItem, Spoken {
        override val item: FeedItem get() = this
    }

    /** Сообщение персонажа: написанное первым в шторку или ответ в ленте. */
    data class Said(
        val id: Long,
        val mascot: Mascot,
        val text: String,
        val time: String,
        override val minute: Int,
        override val at: Long = Long.MAX_VALUE,
        /** Ссылка, которой можно поделиться, — адрес страницы дневника; `null` — делиться нечем. */
        val share: String? = null,
        /** Корзинка есть. У адреса страницы нет: его потом ищут, см. [n7.kcalai.mascot.MascotBrain.hide]. */
        val hidable: Boolean = true,
    ) : Message {
        override val key get() = "said-$id"
    }

    /**
     * Персонаж спрашивает, и ответить можно одним тапом.
     *
     * Ответ вопрос не убирает: лента — переписка, поэтому кнопки гаснут, а выбранная
     * отмечена. Повторный тап по отвеченному ничего не запускает.
     *
     * @param choice что человек ответил; `null` — ответа ещё нет, и кнопки живые
     */
    data class Ask(
        val id: Long,
        val question: MascotQuestion,
        val text: String,
        val time: String,
        override val minute: Int,
        override val at: Long = Long.MAX_VALUE,
        val choice: Choice? = null,
    ) : Message {
        override val key get() = "ask-$id"
    }

    /**
     * Телефон рядом предлагает записать еду, и ответить можно одним тапом.
     *
     * Как и вопрос, стоит в переписке своего дня по времени и после ответа
     * не пропадает: кнопки гаснут, выбранная отмечена. В дневник до ответа
     * не попадает ничего — предложение до него живёт только здесь.
     *
     * @param choice что человек ответил; `null` — ответа ещё нет, и кнопки живые
     */
    data class Offer(
        val id: Long,
        val fromName: String,
        val food: String,
        val grams: Int,
        val time: String,
        override val minute: Int,
        override val at: Long = Long.MAX_VALUE,
        val choice: Choice? = null,
    ) : Message {
        override val key get() = "offer-$id"
    }

    /**
     * Еда, которую человек отправил другому. Карточка одна и меняется на месте: ответ друга новой реплики
     * не добавляет.
     */
    data class Sent(
        val id: Long,
        val text: String,
        val state: SentState,
        val time: String,
        override val minute: Int,
        override val at: Long = Long.MAX_VALUE,
    ) : Message {
        override val key get() = "sent-$id"
    }

    /**
     * Браузер просится в дневник со страницы на телефоне — ответ одним тапом.
     *
     * @param code тот же, что на экране браузера: по нему видно, что пускаешь свой
     */
    data class Browser(
        val id: Long,
        val label: String,
        val code: String,
        val time: String,
        override val minute: Int,
        override val at: Long = Long.MAX_VALUE,
        val choice: Choice? = null,
    ) : Message {
        override val key get() = "browser-$id"
    }
}


/**
 * Сводка пустого дня.
 *
 * Сказать есть что, только если история подтверждает ритм дня, нет цели или
 * человек здесь впервые. Выдуманное хуже молчания: «обычно вы завтракаете в 8:00»
 * на второй день использования — ложь, которую человек сразу заметит.
 *
 * Калорий цели и итогов недели здесь нет: остаток виден в шапке, неделя —
 * на графике, а «вчера в цель» говорит Масло.
 *
 * Знакомство — только для того, у кого за неделю нет ни одной записи: каждое утро
 * представляться заново навязчиво, а новичок без него остаётся с пустым экраном
 * и непонятными картинками у реплик. Вернувшийся после недели перерыва услышит
 * знакомство ещё раз, и это не беда: он мог и забыть, кто здесь кто.
 *
 * @param goalKcal цель на сегодня, `null` — её нет
 * @return `null` — сказать нечего: голое «Доброе утро!» — пустая реплика
 */
fun daySummary(goalKcal: Int?, week: List<DaySummary>, outline: DayOutline?, hour: Int): FeedItem.Summary? {
    val intro = week.all { it.kcal == 0 }
    val outline = outline?.let { plausible(it, goalKcal) }
    val head = when {
        intro -> "Привет! Я Яйцо, слежу за белком"
        goalKcal == null -> "${greeting(hour)} Цели на день у нас пока нет. Поставим?"
        outline != null -> greeting(hour)
        else -> return null
    }

    return FeedItem.Summary(
        greeting = head,
        outline = outline,
        intro = intro,
        needsGoal = goalKcal == null,
    )
}

/**
 * Ритм дня, в который можно поверить. «Обычно обед ~150 ккал» при цели 2 500 — это записанный перекус, а не
 * обед: остальное человек не вносит, и пересказывать такую историю — говорить ерунду. Основной приём меньше
 * [MEAL_MIN_SHARE] цели выпадает; перекус и должен быть маленьким — он остаётся, но только рядом с настоящим
 * приёмом.
 *
 * @return `null` — верить нечему
 */
private fun plausible(outline: DayOutline, goalKcal: Int?): DayOutline? {
    if (goalKcal == null) return outline
    val meals = outline.meals.filter { it.meal == MealType.SNACK || it.kcal >= goalKcal * MEAL_MIN_SHARE }
    return if (meals.any { it.meal != MealType.SNACK }) DayOutline(meals) else null
}

/** Меньше этой доли цели основной приём — не приём, а записанный кусочек. */
private const val MEAL_MIN_SHARE = 0.1

/** Что может нейросеть с фразой, которую не нашёл поиск. */
enum class Assist {
    /** Нейросети на телефоне нет — реплика как была. */
    NONE,

    /** Есть: в реплике кнопка «разобрать». */
    OFFER,

    /** Разбирает прямо сейчас. */
    THINKING,

    /** Разбирала и тоже не поняла — второй раз не предлагается. */
    FAILED,
}

/**
 * Кто из троих говорит реплику. `null` — реплика не приложения, а человека.
 *
 * Голос привязан к смыслу: перебор — про жиры, пропущенный приём — про энергию,
 * остаток с недобранным белком — про белок. Всё остальное — служебные ответы,
 * и их ведёт Яйцо: у ленты должен быть один голос по умолчанию, а не жребий.
 */
fun speakerOf(item: FeedItem): Mascot? = when (item) {
    // Плашка шагов — отметка в переписке, как дата: её никто не говорит.
    // Отправил человек сам — и карточка его.
    is FeedItem.DaySeparator, is FeedItem.Meal, is FeedItem.Question, is FeedItem.Steps, is FeedItem.Sent -> null
    is FeedItem.Said -> item.mascot
    is FeedItem.Ask -> item.question.mascot
    is FeedItem.Over -> Mascot.BUTTER
    is FeedItem.Gap -> item.told ?: Mascot.GRAIN
    is FeedItem.Remaining -> if (item.plan.remainingProtCg > 0) Mascot.EGG else Mascot.GRAIN
    is FeedItem.Summary,
    is FeedItem.EmptyDay,
    is FeedItem.NotFound,
    is FeedItem.WeightLogged,
    is FeedItem.Reply,
    is FeedItem.Answer,
    is FeedItem.Deleted,
    // Еду приносит Яйцо — и чужую тоже.
    is FeedItem.Offer,
    // Кого пускать в дневник, спрашивает тоже Яйцо: оно хозяин ленты.
    is FeedItem.Browser,
    is FeedItem.Outbox -> Mascot.EGG
}

/**
 * Где пузырьку стоять в ленте, минуты от начала суток.
 *
 * Завтрак, обед и ужин держатся своего окна: запись 13:00, перенесённую человеком
 * в завтрак, лента показывала после обеда 12:30 — время у неё осталось обеденное,
 * а смысл уже нет. Время за пределами окна прижимается к его границе, и поздний
 * ужин остаётся после обеда, а ранний завтрак — перед всем. Перекусы стоят там,
 * когда были: своего окна у них нет.
 */
private fun bubbleOrder(group: List<DiaryEntryEntity>, zone: TimeZone, continued: Boolean): Int {
    val first = localAt(group.first().createdAt, zone)
    val minuteOfDay = first.hour * 60 + first.minute
    // Продолжение приёма стоит там, когда записано: иначе оно вернулось бы над репликой, из-за которой отделилось.
    val window = MEAL_WINDOWS[group.first().meal]?.takeUnless { continued } ?: return minuteOfDay
    return minuteOfDay.coerceIn(window.first * 60, window.last * 60 + 59)
}

/**
 * Записи дня, сгруппированные в пузырьки.
 *
 * Завтрак, обед и ужин — по одному пузырьку на тип, даже если человек возвращался
 * к обеду через два часа: это один приём пищи, разнесённый во времени, и разрывать
 * его значило бы показывать два обеда.
 *
 * Перекусы — наоборот: у них нет «своего» времени, и два перекуса с разрывом
 * в четыре часа это две разные еды. Поэтому перекусы бьются на кластеры по часу.
 */
fun groupIntoBubbles(
    entries: List<DiaryEntryEntity>,
    zone: TimeZone,
    activeMeal: MealType? = null,
    breaks: List<Long> = emptyList(),
): List<FeedItem.Meal> {
    if (entries.isEmpty()) return emptyList()

    val sorted = entries.sortedWith(compareBy({ it.createdAt }, { it.id }))
    if (activeMeal == null) return pausedBubbles(sorted, breaks, zone)
    val groups = mutableListOf<MutableList<DiaryEntryEntity>>()
    val byMeal = HashMap<MealType, MutableList<DiaryEntryEntity>>()
    var lastSnack: MutableList<DiaryEntryEntity>? = null
    // Приёмы, отделённые репликой от своего начала, — по первой записи.
    val continued = HashSet<Long>()
    /** После последней записи [group] до [until] кто-то говорил: дописывать в неё — прятать новое над репликой. */
    fun spokenAfter(group: List<DiaryEntryEntity>, until: Long): Boolean = breaks.any { it > group.last().createdAt && it <= until }

    for (entry in sorted) {
        if (entry.meal == MealType.SNACK) {
            val cluster = lastSnack?.takeIf { entry.createdAt - it.last().createdAt <= CLUSTER_GAP_MS && !spokenAfter(it, entry.createdAt) }
            if (cluster != null) {
                cluster += entry
            } else {
                val fresh = mutableListOf(entry)
                groups += fresh
                lastSnack = fresh
            }
        } else {
            val existing = byMeal[entry.meal]
            if (existing != null && !spokenAfter(existing, entry.createdAt)) {
                existing += entry
            } else {
                if (existing != null) continued += entry.id
                val fresh = mutableListOf(entry)
                byMeal[entry.meal] = fresh
                groups += fresh
            }
        }
    }

    // Куда попадёт следующая запись: в выбранный приём, а перекус — в последний: «остывать» в прошлом
    // дне нечему, время у записи — время того дня, см. [pastEntryTime].
    val activeGroup = (if (activeMeal != MealType.SNACK) byMeal[activeMeal] else lastSnack)
        ?.takeUnless { spokenAfter(it, Long.MAX_VALUE) }

    return groups.sortedBy { bubbleOrder(it, zone, it.first().id in continued) }.map { group ->
        bubble(group, zone, active = group === activeGroup, continued = group.first().id in continued)
    }
}

/**
 * Сегодня пузырёк — это записанное подряд: пауза дольше четверти часа или чья-то реплика между
 * записями начинают новый, ниже. Не нужно гадать, в какой из пузырьков выше уехало блюдо.
 */
private fun pausedBubbles(sorted: List<DiaryEntryEntity>, breaks: List<Long>, zone: TimeZone): List<FeedItem.Meal> {
    val groups = mutableListOf<MutableList<DiaryEntryEntity>>()
    for (entry in sorted) {
        val last = groups.lastOrNull()?.takeIf { group ->
            val before = group.last().createdAt
            entry.createdAt - before <= BUBBLE_PAUSE_MS && breaks.none { it > before && it <= entry.createdAt }
        }
        if (last != null) last += entry else groups += mutableListOf(entry)
    }
    return groups.map { bubble(it, zone, timed = true) }
}

private const val BUBBLE_PAUSE_MS = 15 * 60 * 1000L

private fun bubble(
    group: List<DiaryEntryEntity>,
    zone: TimeZone,
    active: Boolean = false,
    continued: Boolean = false,
    timed: Boolean = false,
) = FeedItem.Meal(
    key = "meal-${group.first().id}",
    meal = group.first().meal,
    entries = group,
    totals = group.fold(NutrimentTotals.ZERO) { acc, entry -> acc + entry.totals() },
    time = formatTime(group.first().createdAt, zone),
    active = active,
    fiber = group.fiber(),
    continued = continued,
    timed = timed,
)

/**
 * Куда встаёт вопрос про пропущенный приём.
 *
 * После последнего пузырька, начавшегося раньше типичного часа: пропущенный обед
 * должен стоять между завтраком и ужином, а не в конце ленты, где он читался бы
 * как вопрос про то, что происходит сейчас.
 */
fun gapPosition(body: List<FeedItem>, gap: MealGap, zone: TimeZone): Int =
    body.indexOfLast { item ->
        item is FeedItem.Meal && localAt(item.entries.first().createdAt, zone).hour < gap.typicalHour
    } + 1

/** Сказанное в переписке дня не записью: сообщение из базы или ответ этой сессии. */
interface Spoken {
    val item: FeedItem

    /** Минута суток, когда оно написано: по ней встаёт между пузырьками. */
    val minute: Int

    /** Когда написано, мс: в одну минуту с записью решает, кто был раньше. */
    val at: Long
}

/**
 * Пузырьки дня и всё сказанное между ними — по времени.
 *
 * Сообщение встаёт после всех пузырьков, начавшихся раньше него: «Три часа без
 * еды» в 15:30 стоит после обеда. В одну минуту с записью решают секунды: вопрос
 * из шторки — выше записи, которой на него ответили, а ответ персонажа — ниже.
 */
fun interleave(bubbles: List<FeedItem.Meal>, spoken: List<Spoken>, zone: TimeZone): List<FeedItem> {
    val said = spoken.sortedWith(compareBy({ it.minute }, { it.at }))
    val body = mutableListOf<FeedItem>()
    var next = 0
    for (bubble in bubbles) {
        val order = bubbleOrder(bubble.entries, zone, bubble.continued || bubble.timed)
        val firstAt = bubble.entries.first().createdAt
        while (next < said.size && (said[next].minute < order || said[next].minute == order && said[next].at < firstAt)) {
            body += said[next++].item
        }
        body += bubble
    }
    while (next < said.size) body += said[next++].item
    return body
}


/** Самая свежая запись ленты и место её пузырька: к ней лента и подъезжает. */
data class NewestEntry(val id: Long, val index: Int)

fun newestEntry(feed: List<FeedItem>): NewestEntry? =
    feed.withIndex()
        .mapNotNull { (index, item) -> (item as? FeedItem.Meal)?.let { meal -> NewestEntry(meal.entries.maxOf { it.id }, index) } }
        .maxByOrNull { it.id }

private fun localAt(millis: Long, zone: TimeZone) =
    kotlin.time.Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone)
