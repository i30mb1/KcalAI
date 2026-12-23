package n7.kcalai.feature.diary

import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.mapNotNull
import n7.kcalai.database.SentOfferDao
import n7.kcalai.database.SentOfferEntity
import n7.kcalai.model.DAYS_IN_WEEK
import kotlinx.coroutines.withTimeoutOrNull
import n7.kcalai.nearby.toPacket
import n7.kcalai.nearby.toSent
import n7.kcalai.ui.DISH_WARN_MS
import n7.kcalai.ui.DISH_RESEAL_MS
import n7.kcalai.ui.VANISH_MS
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.StateFlow
import n7.kcalai.database.stepsGoalOrDefault
import n7.kcalai.database.feedName
import n7.kcalai.repositories.DaySteps
import n7.kcalai.model.walkingPace
import n7.kcalai.model.TreadmillSample
import n7.kcalai.model.Walk
import n7.kcalai.repositories.TreadmillPairing
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import n7.kcalai.assistant.FoodAssistant
import n7.kcalai.database.Choice
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.database.MascotMessageEntity
import n7.kcalai.database.PeerOfferDao
import n7.kcalai.database.PeerOfferEntity
import n7.kcalai.database.WebClientEntity
import n7.kcalai.database.fiber
import n7.kcalai.database.totals
import n7.kcalai.feature.scanner.ScanStep
import n7.kcalai.mascot.MascotBrain
import n7.kcalai.mascot.MascotEvent
import n7.kcalai.mascot.Reaction
import n7.kcalai.mascot.Speech
import n7.kcalai.mascot.awaitsAnswer
import n7.kcalai.mascot.isNight
import n7.kcalai.mascot.question
import n7.kcalai.mascot.voice.Topic
import n7.kcalai.model.lineIsName
import n7.kcalai.model.DEFAULT_STEPS_GOAL
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FiberTotal
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.Log
import n7.kcalai.model.Mascot
import n7.kcalai.model.MealType
import n7.kcalai.model.gramsTypedAfter
import n7.kcalai.model.NutrimentTotals
import n7.kcalai.model.Nutriments
import n7.kcalai.model.Sex
import n7.kcalai.model.dayLabel
import n7.kcalai.model.fiberSpeech
import n7.kcalai.model.formatTime
import n7.kcalai.model.parseFoodRef
import n7.kcalai.model.Dish
import n7.kcalai.model.DishPart
import n7.kcalai.model.FoodRef
import n7.kcalai.model.serialize
import n7.kcalai.nearby.OfferPacket
import n7.kcalai.nearby.offerLink
import n7.kcalai.nearby.offerParts
import n7.kcalai.nearby.parseOfferLink
import n7.kcalai.nearby.toOffer
import n7.kcalai.personal.ConfirmedPick
import n7.kcalai.personal.DayOutline
import n7.kcalai.personal.DayPlan
import n7.kcalai.personal.MealGap
import n7.kcalai.personal.PAST_MEAL_HOURS
import n7.kcalai.personal.PersonalContext
import n7.kcalai.personal.PersonalRepository
import n7.kcalai.personal.PlanOption
import n7.kcalai.personal.PortionObservation
import n7.kcalai.personal.ShownCandidate
import n7.kcalai.personal.TdeeEstimate
import n7.kcalai.personal.defaultPastMeal
import n7.kcalai.personal.mealForHour
import n7.kcalai.personal.pastEntryTime
import n7.kcalai.repositories.BarcodeLookup
import n7.kcalai.repositories.DaySummary
import n7.kcalai.repositories.DayTotals
import n7.kcalai.repositories.DiaryRepository
import n7.kcalai.repositories.DishRepository
import n7.kcalai.repositories.FoodRepository
import n7.kcalai.repositories.LabelReading
import n7.kcalai.resolver.ResolvedItem
import n7.kcalai.resolver.Units
import n7.kcalai.resolver.TextFoodResolver
import n7.kcalai.resolver.listParts

/** Поле шита цели, в котором должен стоять курсор при открытии. */

/**
 * Блюдо, раскрытое прямо в пузырьке: запись и её продукты на её вес.
 *
 * @param closing сейчас соберётся само: по плашке пробегает блик — тронешь что-нибудь, и не соберётся
 */
data class OpenDish(val entryId: Long, val parts: List<DishPart>, val closing: Boolean = false)

/** Сколько после открытия приложения ждёт вопрос «как вчера»: открыли записать — успеют начать. */
internal const val REPEAT_OFFER_DELAY_MS = 20_000L

/** Сколько искать получателя для «Ещё раз»: он или рядом сейчас, или нет. */
private val AGAIN_LOOK = 10.seconds

/** Удаления моложе этого — одной репликой «Удалил…». */
private const val DELETED_MERGE_MS = 5 * 60_000L

/** Сколько раскрытое блюдо ждёт без действий, прежде чем собраться обратно. */
internal const val RESEAL_MS = DISH_RESEAL_MS

/** За сколько до сборки по плашке пробегает блик — предупреждение. */
internal const val WARN_MS = DISH_WARN_MS

/** Сколько первых блюд Яйцо подтверждает словами: учит, что дальше хватит названия. */
private const val TAUGHT_DISHES = 2

/** Что сейчас поверх экрана. Шиты и диалоги взаимоисключающие, поэтому это одно состояние. */
sealed interface Overlay {
    data object None : Overlay

    /** Цель на день. [field] — куда человек ткнул: остаток или конкретная плитка. */
    data object Goal : Overlay

    /**
     * Правка записи: вес, приём пищи, удаление. Открывается тапом по чипсу в пузырьке.
     *
     * @param pickMeal выбирать ли приём: только у прошлого дня — сегодня его не называют
     * @param dish состав, если запись — своё блюдо: его видно и можно поправить
     */
    data class EditEntry(val entry: DiaryEntryEntity, val pickMeal: Boolean = false, val dish: Dish? = null) : Overlay

    /** Название для пузырька — тапом по его цифрам: записи пузырька станут одним своим блюдом. */
    data class NameDish(val entries: List<DiaryEntryEntity>) : Overlay

    /**
     * Вес продукта в раскрытом блюде — только для этой записи; рецепт блюда не меняется.
     *
     * @param removable можно ли убрать: последний продукт — нет, убрать всё — это удалить запись
     */
    data class EditPart(val entry: DiaryEntryEntity, val index: Int, val part: DishPart, val removable: Boolean) : Overlay

    /** Камера: от штрих-кода до карточки нового продукта — одно окно, см. [ScanStep]. */
    data class Scan(val step: ScanStep = ScanStep.Barcode) : Overlay

    /**
     * Свой продукт из ненайденного слова — форма без камеры.
     *
     * @param scanning поверх формы камера читает штрих-код; форма ждёт под ней и не теряет набранное
     */
    data class AddProduct(val form: NewProductForm, val scanning: Boolean = false) : Overlay

    /**
     * Съёмка этикетки вхолостую — чтобы посмотреть, что вообще читается.
     *
     * Обычный путь к распознаванию идёт через промах штрих-кода, и проверить
     * разбор на конкретной пачке значит каждый раз найти товар, которого нет
     * в базе. Здесь то же распознавание запускается сразу и показывает себя
     * целиком: строки, маршрут разбора, что принято за ноль. В дневник отсюда
     * не попадает ничего.
     *
     * Точка входа — долгое нажатие на кнопку сканера: кнопок в шапке экран
     * больше не носит, а отладке отдельный жест дешевле отдельной кнопки.
     */
    data object LabelDebug : Overlay

    /** «Как тебя зовут?» — ответ на вопрос Яйца. */
    data object Name : Overlay

    /**
     * Цель шагов и рост — тапом по плашке шагов в ленте; открывается с тем, что уже задано.
     *
     * @param treadmill сигнал дорожки ловили: рост меряет её шаг — шит спрашивает и его
     */
    data class Steps(val goal: Int, val heightCm: Int?, val treadmill: Boolean = false) : Overlay
}

/** Что стоит над строкой ввода. Ряд ровно один — выбор между ними делает состояние. */
sealed interface ComposerRow {
    data object None : ComposerRow

    /** Набранное похоже на вес. Поиск не запускался вовсе. */
    data class Weight(val grams: Int) : ComposerRow

    /**
     * Идея 1: что человек, скорее всего, съест сейчас. Поле пустое.
     *
     * @param meal приём прошлого дня, для которого подобрано; `null` — сегодня, «сейчас»
     */
    data class Predictions(val items: List<FoodCandidate>, val meal: MealType? = null) : ComposerRow

    /** Выдача поиска по набранному. */
    data class Results(val items: List<ResolvedItem>) : ComposerRow

    /** Несколько блюд одной строкой: отправка записывает все, тап — одно. */
    data class Several(val items: List<ResolvedItem>) : ComposerRow

    /** Товар, опознанный по штрих-коду. */
    data class Scanned(val item: ResolvedItem) : ComposerRow

    /** Выбранное первым тапом без веса: стоит в строке, ждёт веса или второго тапа. */
    data class Chosen(val item: ResolvedItem) : ComposerRow

    /** Просят адрес страницы дневника («адрес», «компьютер»): чипс Зёрнышка, тап — адрес. Поиск не запускался. */
    data object Page : ComposerRow

    /** «шаги», «ходьба»: чипс Зёрнышка, тап — считать шаги телефона. */
    data object Steps : ComposerRow

    /** «дорожка»: чипс Зёрнышка, тап — выбор дорожки. @param change дорожка уже выбрана — сменить */
    data class Treadmill(val change: Boolean) : ComposerRow

    /** «отправить»: чипс Яйца, тап — предложение отправить на сервер сейчас, а не вечером. */
    data object Send : ComposerRow

    /**
     * Примеры, как писать, — в пустой строке новичка, у которого «обычно в это время» взять неоткуда.
     * Состояние его не ставит: ряд решает экран, по фокусу строки, см. `visibleRow`.
     */
    data object Examples : ComposerRow
}

/** В ряду набранная еда — то, что запишется: ею и можно поделиться. «Обычно в это время» — ещё не набранное. */
internal fun ComposerRow.hasFood(): Boolean =
    this is ComposerRow.Results || this is ComposerRow.Several || this is ComposerRow.Scanned || this is ComposerRow.Chosen

/** Всё, что посчитали модели персонализации для этого дня. */
data class PersonalState(
    /** Идея 1: что человек, скорее всего, съест сейчас. */
    val predictions: List<FoodCandidate> = emptyList(),
    /** Идея 4: приём пищи, который человек, похоже, забыл записать. */
    val mealGap: MealGap? = null,
    /** Идея 5: чем закрыть остаток дня. */
    val dayPlan: DayPlan? = null,
    /** Идея 6: расход по факту веса и съеденного. */
    val tdee: TdeeEstimate? = null,
    /** Раскладка типичного дня — для сводки в начале дня. */
    val dayOutline: DayOutline? = null,
    /** Последний записанный вес, граммы: с него начинается помощь с целью. */
    val lastWeightGrams: Int? = null,
)

data class DiaryUiState(
    val input: String = "",
    /** Готовая лента: экран её только рисует. */
    val feed: List<FeedItem> = emptyList(),
    /** Ряд чипсов над строкой ввода. */
    val composer: ComposerRow = ComposerRow.None,
    /** Чем сейчас стала кнопка у строки ввода. См. [composerAction]. */
    val action: ComposerAction = ComposerAction.SCAN,
    val totals: NutrimentTotals = NutrimentTotals.ZERO,
    /** Клетчатка открытого дня: известная часть и сколько продуктов без данных. */
    val fiber: FiberTotal = FiberTotal.ZERO,
    /** Переписки соседних дней — чтобы при перелистывании они ехали рядом с открытой. */
    val around: Map<Long, List<FeedItem>> = emptyMap(),
    /** Калории по дням за неделю, последний элемент — сегодня. Всегда семь элементов. */
    val week: List<DaySummary> = emptyList(),
    /** Шаги по дням той же недели — тонкой полоской под днём; пусто — шагов нет вовсе. */
    val weekSteps: Map<Long, Int> = emptyMap(),
    /** Цель шагов — до неё растут полоски недели. */
    val stepsGoal: Int = DEFAULT_STEPS_GOAL,
    /** Открытый день: его переписка в ленте, его итоги в шапке. */
    val date: LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault()),
    /** Сегодня по календарю. Открытый день бывает прошлым, сегодня — нет. */
    val today: LocalDate = date,
    /** Цель открытого дня — та, что действовала тогда. */
    val goal: DailyGoalEntity? = null,
    /** Цель на сегодня — её правит шит: новая цель всегда действует с сегодня. */
    val todayGoal: DailyGoalEntity? = null,
    /** В какой приём пишется прошлый день. `null` — открыт сегодняшний. */
    val pastMeal: MealType? = null,
    /** В конце ряда подсказок — «поделиться»: есть что записать, человек назвался и соседи включены. */
    val canShare: Boolean = false,
    /** Ряд «кому» открыт: кто нашёлся рядом и идёт ли ещё поиск. `null` — ряд еды. */
    val share: ShareRow? = null,
    /** Нужен шиту цели: расход по факту подставляется в калории одним тапом. */
    val tdee: TdeeEstimate? = null,
    /** Нужен шиту цели: помощь с целью начинается с уже записанного веса. */
    val lastWeightGrams: Int? = null,
    val overlay: Overlay = Overlay.None,
    /** Облачки над персонажами. */
    val speech: List<SpeechUi> = emptyList(),
    /** Последний сигнал сцене: кому подпрыгнуть, когда праздновать. */
    val cue: CueUi? = null,
    /** Запись, что сейчас рассыпается перед удалением. */
    val vanishing: Long? = null,
    /** Ночь: персонажей застают спящими. */
    val night: Boolean = false,
    /**
     * Пущенный браузер на связи со страницей дневника: экрану гаснуть нельзя —
     * страница живёт, пока открыт дневник, и отвалилась бы посреди ввода.
     */
    val keepScreenOn: Boolean = false,
    /**
     * База ответила: день, цель и неделя прочитаны.
     *
     * До этого экран не рисует ничего — ни нулей в шапке, ни сводки «цель
     * не задана»: это не пустой день, а ещё не прочитанный.
     */
    val loaded: Boolean = false,
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class DiaryViewModel(
    private val diary: DiaryRepository,
    private val resolver: TextFoodResolver,
    private val personal: PersonalRepository,
    private val food: FoodRepository,
    /** Мозг персонажей: их сообщения в ленте, вопросы и ответы на них. */
    private val brain: MascotBrain,
    /** Свои блюда: пузырёк под одним названием. `null` — их нет, и цифры пузырька не нажимаются. */
    private val dishes: DishRepository? = null,
    /**
     * Пнуть очередь отправки после того, как человек завёл продукт.
     *
     * Колбэк, а не WorkManager напрямую: планировщик — деталь сборки приложения,
     * и тащить его в модуль экрана ради одного вызова незачем.
     */
    private val onContributionQueued: () -> Unit = {},
    /** Экран съёмки этикетки закрылся — сессия записана, её можно отправлять. */
    private val onScanFinished: () -> Unit = {},
    /** Очередь отправки. `null` — сервера нет, и пузырька про него не будет. */
    private val outbox: DiaryOutbox? = null,
    /**
     * Предложения с телефона рядом. `null` — фича выключена, и предложений
     * в ленте не бывает вовсе.
     *
     * Кладёт их сюда приёмник, а не экран: сосед присылает, когда присылает,
     * и переживать закрытие экрана это должно в базе.
     */
    private val peerOffers: PeerOfferDao? = null,
    /** Отправленная другим еда и их ответы. `null` — отправлять некуда. */
    private val sentOffers: SentOfferDao? = null,
    /**
     * Телефоны рядом. `null` — фича выключена: ни соседей в ленте, ни отправки.
     */
    private val peers: NearbyPeers? = null,
    /** Браузеры у страницы дневника. `null` — страницы нет, и просьб в ленте не бывает. */
    private val browsers: Browsers? = null,
    private val assistant: FoodAssistant? = null,
    /** Шаги дня — телефона и дорожки. `null` — шагов нет вовсе, и плашки в ленте не бывает. */
    private val daySteps: ((Long) -> Flow<DaySteps>)? = null,
    /** Шаги семи дней, кончая данным: пары (день, шаги). `null` — шагов нет, и полосок под неделей тоже. */
    private val weekSteps: ((Long) -> Flow<List<Pair<Long, Int>>>)? = null,
    /** Ловили ли сигнал беговой дорожки: без неё о ней не говорят, и рост не нужен. */
    private val treadmillSeen: Flow<Boolean> = flowOf(false),
    /** Выбранная беговая дорожка. `null` — телефон дорожек не умеет, и строки дорожки в шите шагов нет. */
    private val treadmill: TreadmillPairing? = null,
    /** Прогулки дня по дорожке. `null` — дорожек нет, и заходов в шите шагов тоже. */
    private val walks: ((Long) -> Flow<List<Walk>>)? = null,
    /** Последний пакет подключённой дорожки; `null` — её нет на связи. */
    private val treadmillLive: Flow<TreadmillSample?> = flowOf(null),
    /** Виджет на рабочем столе. `null` — на этой платформе его нет, и Яйцо о нём молчит. */
    private val homeWidget: HomeWidget? = null,
    private val clock: Clock = Clock.System,
    /** Зона, в которой считаются день и час: `createdAt` хранится в UTC. */
    private val zone: TimeZone = TimeZone.currentSystemDefault(),
) : ViewModel() {

    private fun nowMillis(): Long = clock.now().toEpochMilliseconds()

    private fun hourNow(): Int = clock.now().toLocalDateTime(zone).hour


    private val input = MutableStateFlow("")
    private val answer = MutableStateFlow<Answer?>(null)

    /** Строка, которую отправили раньше, чем на неё ответил поиск. */
    private var submitted: String? = null
    private val scanned = MutableStateFlow<ResolvedItem?>(null)

    /** Выбранное первым тапом без веса — см. [onPick]. */
    private val chosen = MutableStateFlow<Chosen?>(null)
    private val overlay = MutableStateFlow<Overlay>(Overlay.None)
    private val personalState = MutableStateFlow(PersonalState())

    /** Что сейчас с нейросетью: есть ли она, что разбирает, что разобрать не смогла. */
    private val assist = MutableStateFlow(AssistState())

    /**
     * Реплики, которые сказало приложение в этой сессии.
     *
     * Не в базе: «Записал 82,4 кг» — это ответ на действие, а не запись дневника,
     * и возвращать его при каждом открытии экрана значило бы копить в ленте
     * отчёты о прошлых разговорах.
     */
    private val sessionReplies = MutableStateFlow<List<DayReply>>(emptyList())

    /**
     * Номер следующей реплики сессии — сквозной, а не размер списка.
     *
     * Номер по размеру списка повторил бы ключ реплики, которая уже стоит:
     * у ответов на вопрос и очереди отправки свои номера из того же счёта,
     * а `LazyColumn` на повторном ключе падает.
     */
    private var replyCount = 0

    private fun nextReplyId(): Int = replyCount++

    /** Что ждёт отправки. `null` — пусто или сервера нет; пузырька нет. */
    private val outboxItem = MutableStateFlow<FeedItem.Outbox?>(null)

    /** Облачки над персонажами — по одному на каждого. */
    private val speech = MutableStateFlow<List<SpeechUi>>(emptyList())

    /** Последний сигнал сцене. */
    private val cue = MutableStateFlow<CueUi?>(null)

    /** Сквозной номер облачков и сигналов: одинаковые подряд различаются. */
    private var stageIds = 0L

    /**
     * Сегодняшняя дата — одна на экран и на записи.
     *
     * День берётся в локальной зоне, а не из UTC-инстанта: иначе при перелёте
     * запись уезжает в соседние сутки. Состояние, а не `LocalDate.now()` на каждое
     * обращение: экран, оставленный открытым через полночь, показывал бы вчера,
     * а записывал в сегодня. Обновляется в [onResume].
     */
    private val date = MutableStateFlow(clock.todayIn(zone))
    private val today: Long get() = date.value.toEpochDays()

    /**
     * Открытый день — одна переписка. `null` — сегодня: так открытый сегодняшний
     * день сам переходит на новый, когда наступает полночь.
     */
    private val picked = MutableStateFlow<LocalDate?>(null)

    /** Приём, в который пишется прошлый день. `null` — первый незаписанный, см. [defaultPastMeal]. */
    private val pickedMeal = MutableStateFlow<MealType?>(null)

    private val shownDate: LocalDate get() = picked.value ?: date.value
    private val shownDay: Long get() = shownDate.toEpochDays()

    /** Открыт прошлый день: пишем в него задним числом, о «сейчас» не спрашиваем. */
    private val isPast: Boolean get() = shownDay < today

    /** Сколько раз разрешили читать шаги: на каждый раз шагомер перечитывается. */
    private val stepsGranted = MutableStateFlow(0)

    /** Темп с десятой, пока идут по дорожке; стоит или её нет на связи — `null`. */
    private val pace: Flow<Double?> = treadmillLive.map { it?.walkingPace() }.distinctUntilChanged()

    /**
     * Шаги зависят только от сегодняшней даты, а не от открытого дня: чтение шагомера и записи
     * шагов небыстрое, и переключение дня, ждавшее его, подтормаживало. Пока шаги не прочитаны, экран
     * их не ждёт.
     */
    private fun walking(): Flow<Walked> = combine(date, stepsGranted, ::Pair).flatMapLatest { (now, granted) ->
        val day = now.toEpochDays()
        var steps = daySteps?.invoke(day)?.map<DaySteps, DaySteps?> { it } ?: flowOf(null)
        var week = weekSteps?.invoke(day)?.map { it.toMap() } ?: flowOf(emptyMap())
        // Пустышка — только для самого первого чтения: перечитывая, показанное не гасят.
        if (granted == 0) {
            steps = steps.onStart { emit(null) }
            week = week.onStart { emit(emptyMap()) }
        }
        combine(steps, week, brain.profile.map { it.stepsGoalOrDefault }.distinctUntilChanged(), pace, ::Walked)
    }.distinctUntilChanged().onEach { walked ->
        // Дошли до цели — персонажи подпрыгнут; что это раз в день, помнит мозг.
        if ((walked.today?.total ?: 0) >= walked.goal) show(brain.react(MascotEvent.StepsGoal, clock.now()))
    }

    /**
     * День, цель и неделя — одним потоком и без выдуманного начального значения.
     *
     * `null` — база ещё не ответила. Раньше у каждого потока было своё начальное
     * «пусто», и на холодном старте экран полсекунды показывал пустой день без
     * цели, а потом настоящие записи выпрыгивали с анимацией, будто их только
     * что добавили. Порознь потоки к тому же приходили в любом порядке: неделя
     * со столбиком за сегодня — и «0 съедено» в шапке над ней.
     */
    private val shownAndToday = combine(date, picked) { now, chosen -> now to (chosen ?: now) }.distinctUntilChanged()

    /** Шаги — отдельным потоком поверх дней: переключение дня их не ждёт и не перечитывает. */
    private val walked = walking().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Шит шагов — пульт прогулки: шаги дня по источникам, заходы на дорожку за сегодня
     * и идущий сейчас. Читается, только пока шит открыт.
     */
    val stepsNow: StateFlow<StepsNow> = combine(
        walked,
        date.flatMapLatest { now -> walks?.invoke(now.toEpochDays()) ?: flowOf(emptyList()) },
    ) { steps, today -> StepsNow(steps?.today, today, walking = steps?.liveKmh != null) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StepsNow())

    private val data = shownAndToday
        .flatMapLatest { (now, day) -> dayData(now, day) }
        .combine(walked) { day, steps -> day.withSteps(steps) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Соседние дни открытого — их переписки тянутся за пальцем, когда листают. */
    private val around = shownAndToday
        .flatMapLatest { (now, shown) ->
            val week = now.toEpochDays() - (DAYS_IN_WEEK - 1)..now.toEpochDays()
            val days = listOf(shown.toEpochDays() - 1, shown.toEpochDays() + 1).filter { it in week }
            combine(days.map { dayData(now, LocalDate.fromEpochDays(it)) }) { it.toList() }
        }
        .onStart { emit(emptyList()) }
        .combine(walked) { days, steps -> days.map { it.withSteps(steps) } }

    private val shownAndAround = combine(data, around) { day, near -> day to near }

    /** День из базы: записи, цель, неделя и всё сказанное в нём. */
    private fun dayData(now: LocalDate, day: LocalDate): Flow<DayData> {
        // Сказанное и предложенное — одним потоком: у типизированного combine
        // потолок в пять, а дню нужно больше.
        val saidAndOffered = combine(
            // Что персонажи написали в этот день — из шторки или ответом в ленте.
            brain.messages(day.toEpochDays()),
            // Что предложили с телефона рядом; без шва предложений не бывает.
            peerOffers?.observeDay(day.toEpochDays()) ?: flowOf(emptyList()),
            // Какие браузеры просились в дневник; без страницы их не бывает.
            browsers?.requests?.observeDay(day.toEpochDays()) ?: flowOf(emptyList()),
            sentOffers?.observeDay(day.toEpochDays()) ?: flowOf(emptyList()),
            ::Said,
        )
        return combine(
            diary.observeDay(day.toEpochDays()),
            diary.observeGoal(day.toEpochDays()),
            // Неделя — всегда последние семь дней до сегодня: по ней и выбирают день.
            diary.observeWeek(now.toEpochDays()),
            diary.observeGoal(now.toEpochDays()),
            saidAndOffered,
        ) { dayTotals, goal, week, todayGoal, (said, offers, asked, sent) ->
            DayData(day, now, dayTotals, goal, week, todayGoal, said, offers, asked, sent)
        }
    }

    /**
     * Записи открытого дня — для правил, которым нужен день прямо сейчас.
     *
     * Пока база не ответила на только что открытый день, в [data] ещё лежит
     * прошлый, и его записи сюда не годятся.
     */
    private val shownEntries: List<DiaryEntryEntity>
        get() = data.value?.takeIf { it.date == shownDate }?.day?.entries.orEmpty()

    /** Номера отправок, что идут прямо сейчас. */
    private val sendingNow = MutableStateFlow<Set<String>>(emptySet())

    private val typing = combine(input, answer, combine(scanned, chosen, ::Pair), overlay, assist) { typed, found, (scan, pick), shown, ai ->
        TypingState(typed, found, scan, pick?.item, shown, ai)
    }

    /** Вложенный combine: у типизированного [combine] потолок в пять потоков, а их больше. */
    private val typingAndReplies = combine(typing, sessionReplies, outboxItem, pickedMeal, sendingNow) { typed, replies, pending, meal, sending ->
        Session(typed, replies, pending, meal, sending)
    }

    /** Запись, что сейчас рассыпается на экране перед удалением. */
    private val vanishing = MutableStateFlow<Long?>(null)

    /** Свои продукты, которые блюда: их плашки в ленте под плёнкой и стопкой. */
    val dishIds: StateFlow<Set<Long>> = dishes?.observeIds()?.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
        ?: MutableStateFlow(emptySet())

    private val openDish = MutableStateFlow<OpenDish?>(null)

    /** Блюдо, раскрытое прямо в пузырьке: плёнка снята, видны продукты этой записи. */
    val opened: StateFlow<OpenDish?> = openDish

    /** Каждое действие в раскрытом блюде откладывает его сборку. */
    private val touched = MutableStateFlow(0)

    init {
        // Раскрытое собирается само, когда с ним ничего не делают: пять секунд без действий. Пока открыто окно
        // правки, время не идёт — поправить успеешь.
        viewModelScope.launch {
            // Ключ — какое блюдо, нет ли окна и сколько раз трогали; блик предупреждения отсчёт не сбрасывает.
            combine(openDish, overlay, touched) { open, sheet, times -> Triple(open?.entryId, sheet == Overlay.None, times) }
                .distinctUntilChanged()
                .collectLatest { (entryId, free, _) ->
                    openDish.update { it?.copy(closing = false) }
                    if (entryId != null && free) {
                        delay(RESEAL_MS - WARN_MS)
                        openDish.update { it?.copy(closing = true) }
                        delay(WARN_MS)
                        openDish.value = null
                    }
                }
        }
    }

    /** Облачки, сигнал сцене и рассыпающееся — одним потоком: у [combine] потолок в пять. */
    private val stage = combine(speech, cue, vanishing) { lines, signal, gone -> Triple(lines, signal, gone) }

    /** Кому уходит то, что сейчас запишется; `null` — только себе. */
    private val sendingTo = MutableStateFlow<ShareTarget?>(null)

    /** Открыт ли ряд «кому». */
    private val sharing = MutableStateFlow(false)

    /** Последний ряд «кому» — по нему выбирают соседа: он мог найтись и до того, как поиск погас. */
    private var shareShown: ShareRow? = null

    /**
     * Ряд «кому», пока он открыт. Поиск — по Wi-Fi и Bluetooth, не дольше [SHARE_LOOK]: он держит радио.
     * Кто нашёлся, остаётся и после.
     */
    private val shareRow: Flow<ShareRow?> = sharing.flatMapLatest<Boolean, ShareRow?> { open ->
        val source = peers
        if (!open || source == null) {
            flowOf(null)
        } else {
            channelFlow {
                var found = emptyList<NearbyPerson>()
                send(ShareRow(found, looking = true))
                withTimeoutOrNull(SHARE_LOOK) {
                    source.look().collect {
                        found = it
                        send(ShareRow(found, looking = true))
                    }
                }
                send(ShareRow(found, looking = false))
            }
        }
    }.onEach { shareShown = it }

    /**
     * Адрес страницы дневника — пока сервер поднят и телефон в Wi-Fi. Нужен сразу,
     * в момент «Отправить», поэтому держится состоянием.
     */
    private val pageAddress = (peers?.address() ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /**
     * Что вокруг телефона — одним потоком. Приёмник соседей живёт, пока на состояние экрана подписаны.
     *
     * `onStart` обязателен: пока сервер не поднялся, приёмник молчит, а `combine` не отдаёт состояние,
     * пока не отозвался каждый поток. Без этого экран оставался пустым целиком — при живом приложении.
     */
    private val nearby = combine(
        (peers?.serve() ?: flowOf(Unit)).onStart { emit(Unit) },
        shareRow,
        browsers?.online ?: flowOf(0),
        pageAddress,
        brain.profile.map { !it.name.isNullOrBlank() }.distinctUntilChanged(),
    ) { _, share, online, address, named -> Around(share, online, address, named) }

    /** Что вокруг телефона: ряд «кому», браузеры на связи, адрес страницы и назвался ли человек — соседу видно, кто пишет. */
    private data class Around(
        val share: ShareRow?,
        val browsersOnline: Int,
        val address: String?,
        val named: Boolean,
    )

    val state = combine(typingAndReplies, shownAndAround, personalState, stage, nearby) { session, days, models, scene, near ->
        val (loaded, neighbours) = days
        val (typed, replies, pending, meal, sending) = session
        val (share, browsersOnline, address, named) = near
        if (loaded == null) {
            return@combine DiaryUiState(input = typed.input, overlay = typed.overlay, keepScreenOn = browsersOnline > 0)
        }
        val day = loaded.date.toEpochDays()
        val pastMeal = if (loaded.date < loaded.today) meal ?: defaultPastMeal(loaded.day.entries) else null
        val row = composerRow(typed, models, pastMeal)
        DiaryUiState(
            input = typed.input,
            feed = buildFeed(
                loaded = loaded,
                models = models,
                typed = typed,
                replies = replies.filter { it.day == day },
                // Очередь отправки — разговор о сегодняшнем, во вчерашней переписке ей не место.
                pending = pending.takeIf { pastMeal == null },
                pastMeal = pastMeal,
                sending = sending,
                address = address,
            ),
            around = neighbours.associate { other ->
                val otherDay = other.date.toEpochDays()
                otherDay to buildFeed(
                    loaded = other,
                    models = models,
                    typed = typed,
                    replies = replies.filter { it.day == otherDay },
                    pending = null,
                    pastMeal = if (other.date < other.today) defaultPastMeal(other.day.entries) else null,
                    sending = sending,
                    address = address,
                ).filterNot { it is FeedItem.NotFound } // «не нашлось» — про строку ввода открытого дня
            },
            composer = row,
            action = composerAction(typed.input),
            totals = loaded.day.totals,
            fiber = loaded.day.entries.fiber(),
            week = loaded.week,
            weekSteps = loaded.walked?.week.orEmpty().filterValues { it > 0 },
            stepsGoal = loaded.walked?.goal ?: DEFAULT_STEPS_GOAL,
            date = loaded.date,
            today = loaded.today,
            goal = loaded.goal,
            todayGoal = loaded.todayGoal,
            tdee = models.tdee,
            lastWeightGrams = models.lastWeightGrams,
            overlay = typed.overlay,
            pastMeal = pastMeal,
            canShare = peers != null && named && pastMeal == null && row.hasFood(),
            share = share,
            speech = scene.first,
            cue = scene.second,
            vanishing = scene.third,
            night = isNight(hourNow()),
            keepScreenOn = browsersOnline > 0,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiaryUiState())

    /**
     * Экран снова на виду. Если за это время наступил новый день — переключаемся
     * на него. И заново спрашиваем сервер: пока экран лежал в фоне, человек мог
     * прийти домой, в сеть с сервером, — или уйти из неё.
     */
    fun onResume() {
        val now = clock.todayIn(zone)
        if (now != date.value) date.value = now
        refreshOutbox()
        // Домашнюю сеть могли разрешить в настройках, пока экран лежал в фоне.
        refreshNetwork()
        // Пока экран лежал в фоне, система могла спрятать нас от соседей.
        peers?.returned()
        // Кому не смогли ответить в прошлый раз — может, они сейчас рядом.
        replyToSenders()
        // Человек снова здесь: всё написанное персонажами он видит в ленте, а планировщик
        // знает, что мешать сейчас не надо.
        // Не было три часа и больше — встречают.
        viewModelScope.launch { show(brain.onAppOpened(clock.now())) }
        // Вчерашний приём — предложением, в свою очередь и не чаще, чем на него соглашаются. Не в ту же секунду:
        // приложение открывают, чтобы записать еду, и вопрос вставал прямо перед записью. Спрашивают, когда
        // человек постоял без дела; начал писать — не спрашивают вовсе (см. onInputChange).
        repeatOffer?.cancel()
        repeatOffer = viewModelScope.launch {
            delay(REPEAT_OFFER_DELAY_MS)
            brain.offerRepeat(clock)
        }
    }

    /** Отложенный вопрос «как вчера» — до первого слова в строке ввода. */
    private var repeatOffer: Job? = null

    /** Дневник открыт тапом по уведомлению персонажа: автор радуется, что его прочитали. */
    fun onOpenedFromMessage(messageId: Long) {
        viewModelScope.launch { show(brain.react(MascotEvent.Opened(messageId), clock.now())) }
    }

    // --- Сцена: облачка и сигналы -------------------------------------------------------

    /** Касание персонажа: тык, трюк, подняли, отпустили, погладили, разбудили. */
    fun onMascotEvent(event: MascotEvent) {
        viewModelScope.launch { show(brain.react(event, clock.now())) }
    }

    /** Телефон тряхнули — голова кружится у всех. */
    fun onPhoneShaken() = onMascotEvent(MascotEvent.Shaken)

    /** Тап по клетчатке в шапке: Зёрнышко — её хозяин — говорит, что это за число. */
    fun onFiberTapped() {
        val goal = data.value?.takeIf { it.date == shownDate }?.goal
        say(Speech(Mascot.GRAIN, fiberSpeech(shownEntries.fiber(), fiberGoal(goal))))
    }

    private fun show(reaction: Reaction?) {
        reaction ?: return
        reaction.cue?.let { cue.value = CueUi(++stageIds, it.kind, it.mascot) }
        reaction.speech?.let(::say)
    }

    /** Облачко над персонажем. У каждого одно: новое сменяет прошлое, а не встаёт стопкой. */
    private fun say(line: Speech) {
        val bubble = SpeechUi(++stageIds, line.mascot, line.text)
        speech.value = speech.value.filterNot { it.mascot == line.mascot } + bubble
        viewModelScope.launch {
            delay(speechDurationMs(line.text))
            speech.value = speech.value.filterNot { it.id == bubble.id }
        }
    }

    /** Калории открытого дня прямо сейчас — точка отсчёта для «закрыл цель». */
    private fun dayKcal(): Int = shownEntries.sumOf { it.totals().kcal }

    /**
     * Еда записана: хозяин макроса гордится, а запись, точно закрывшая цель, —
     * праздник всех троих. Только сегодня: дописанный вчерашний ужин — не событие.
     *
     * @param received еду прислали, а человек согласился её записать
     */
    private suspend fun reactToMeal(entryId: Long, kcalBefore: Int, today: Boolean, received: Boolean = false) {
        if (!today) return
        val entry = diary.entry(entryId) ?: return
        val goal = data.value?.goal?.kcal?.takeIf { it > 0 }
        val reached = goal != null && reachedGoal(kcalBefore, kcalBefore + entry.totals().kcal, goal)
        show(brain.react(if (reached) MascotEvent.GoalReached else MascotEvent.Ate(entry), clock.now()))
        offerAfter(entry, received)
    }

    /**
     * После записи — самое время что-нибудь предложить: вопросом, в свою очередь. Подходит ли момент, решает мозг
     * персонажей; из подошедшего звучит первое — больше одного предложения в день он не даст.
     */
    private fun offerAfter(entry: DiaryEntryEntity, received: Boolean) {
        val hasGoal = (data.value?.goal?.kcal ?: 0) > 0
        offers?.cancel()
        offers = viewModelScope.launch {
            brain.offerYesterday(clock)
            if (hasGoal) brain.offerWeight(weighed = { personal.latestWeight(today) != null }, clock = clock)
            dishes?.let { brain.offerDish(used = it::any, clock = clock) }
            homeWidget?.takeIf { it.available }?.let { brain.offerWidget(entry, placed = it::placed, trio = it.trio, clock = clock) }
            if (peers != null) brain.offerShare(received, clock)
        }
    }

    /** Предложения после последней записи: новая запись — новый повод, прошлые уступают. */
    private var offers: Job? = null

    /**
     * Открыть переписку дня — тапом по столбику недели.
     *
     * Сегодняшний день открывается как `null`, а не датой: тогда он сам
     * перейдёт на завтра в полночь, а не застрянет вчерашним.
     */
    fun onSelectDay(epochDay: Long) {
        openDish.value = null
        picked.value = LocalDate.fromEpochDays(epochDay).takeIf { epochDay < today }
        pickedMeal.value = null
    }

    /** В какой приём писать прошлый день: чипсы над строкой ввода. */
    fun onPickMeal(meal: MealType) {
        pickedMeal.value = meal
    }

    /**
     * Что нашлось на [query].
     *
     * Запрос хранится вместе с выдачей намеренно: ответ показывается до тех пор,
     * пока не придёт следующий, и реплика «не нашлось» обязана называть тот
     * запрос, на который она отвечает, а не то, что стоит в строке сейчас.
     */
    /**
     * @param several это не варианты одного блюда, а перечень: записываются все
     * @param unknown что из перечня не нашлось — останется в строке
     */
    /**
     * Продукт, вписанный в строку первым тапом: к его названию дописывают вес.
     *
     * @param item что запишется; [ResolvedItem.sourceText] — название в строке
     * @param query выдача, из которой выбрали, — урок ранжированию при записи
     * @param prediction выбран из «обычно в это время», а не из выдачи поиска
     */
    private class Chosen(val item: ResolvedItem, val query: String, val shown: List<ResolvedItem>, val prediction: Boolean)

    private class Answer(
        val query: String,
        val items: List<ResolvedItem>,
        val several: Boolean = false,
        val unknown: List<String> = emptyList(),
    )

    /** Открытый день так, как его отдала база, — и сегодняшнее, нужное шапке и шиту цели. */
    private data class DayData(
        val date: LocalDate,
        val today: LocalDate,
        val day: DayTotals,
        val goal: DailyGoalEntity?,
        val week: List<DaySummary>,
        val todayGoal: DailyGoalEntity?,
        val said: List<MascotMessageEntity>,
        val offers: List<PeerOfferEntity> = emptyList(),
        val browsers: List<WebClientEntity> = emptyList(),
        val sent: List<SentOfferEntity> = emptyList(),
        val walked: Walked? = null,
    ) {
        fun withSteps(steps: Walked?) = copy(walked = steps)
    }

    /**
     * Шаги сегодняшнего дня (`null` — ещё не прочитаны или их нет), шаги недели по дням, цель
     * и темп, пока идут по дорожке ([liveKmh], иначе `null`).
     */
    private data class Walked(val today: DaySteps?, val week: Map<Long, Int>, val goal: Int, val liveKmh: Double?)


    /** Рост из профиля — помощник цели подставляет его сам. */
    val heightCm: StateFlow<Int?> = brain.profile.map { it.heightCm }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Что в переписке дня сказали не записи: персонажи, соседи и браузеры, — и шаги дня. */
    private data class Said(
        val said: List<MascotMessageEntity>,
        val offers: List<PeerOfferEntity>,
        val browsers: List<WebClientEntity>,
        val sent: List<SentOfferEntity>,
    )

    /**
     * Реплика сессии и день, в переписке которого она стоит.
     *
     * @param at когда сказана, мс: по нему встаёт между записями, а не в конец ленты
     */
    private data class DayReply(val day: Long, val item: FeedItem, val at: Long)

    /**
     * Реплика на своём месте в переписке дня. Сказанная в другой день — про прошлое, открытое сегодня, —
     * позже всех его записей и стоит после них.
     */
    private fun DayReply.spoken(): Spoken {
        val local = Instant.fromEpochMilliseconds(at).toLocalDateTime(zone)
        val sameDay = local.date.toEpochDays() == day
        return SpokenReply(item, minute = if (sameDay) local.hour * 60 + local.minute else Int.MAX_VALUE, at = at)
    }

    private data class SpokenReply(override val item: FeedItem, override val minute: Int, override val at: Long) : Spoken

    /** То, что живёт только в этой сессии экрана: набор, реплики, очередь, приём прошлого дня. */
    private data class Session(
        val typed: TypingState,
        val replies: List<DayReply>,
        val outbox: FeedItem.Outbox?,
        val meal: MealType?,
        val sending: Set<String>,
    )

    /**
     * Нейросеть в этой сессии экрана.
     *
     * @param ready модель на телефоне есть — без неё реплики и строка ввода ведут себя как прежде
     * @param thinking фраза, которую она разбирает прямо сейчас
     * @param failed фразы, которые она уже не разобрала: второй раз их не предлагаем
     */
    private data class AssistState(
        val ready: Boolean = false,
        val thinking: String? = null,
        val failed: Set<String> = emptySet(),
    ) {
        fun about(query: String): Assist = when {
            !ready -> Assist.NONE
            thinking == query -> Assist.THINKING
            query in failed -> Assist.FAILED
            else -> Assist.OFFER
        }
    }

    private class TypingState(
        val input: String,
        val answer: Answer?,
        val scanned: ResolvedItem?,
        val chosen: ResolvedItem?,
        val overlay: Overlay,
        val assist: AssistState,
    ) {
        val suggestions: List<ResolvedItem> get() = answer?.items.orEmpty()
        val several: Boolean get() = answer?.several == true

        /** Вес распознаётся до поиска: «вес 82,4» — это не блюдо. */
        val weightGrams: Int? = parseWeight(input)

        /**
         * Ничего не нашлось — это ответ, и его надо показать, а не молчать.
         *
         * Ответ, а не догадка: пока поиск по набранному не завершился, реплики
         * нет. Раньше она выводилась из пустой выдачи, и на каждую букву успевала
         * появиться в окно дебаунса, спрятаться на время поиска и появиться снова.
         */
        val notFound: Answer?
            get() = answer?.takeIf {
                it.items.isEmpty() && input.isNotBlank() && weightGrams == null && scanned == null && chosen == null
            }
    }

    init {
        // Выбранное держится, пока в строке стоит его название. Строку пишет не только человек:
        // её чистит запись и подменяет скан — поэтому следим за самой строкой, а не за набором.
        viewModelScope.launch {
            input.collect { text -> chosen.value?.let { if (!text.startsWith(it.item.sourceText)) chosen.value = null } }
        }
        // Страница дневника поднялась — Зёрнышко предложит вести дневник с компьютера: вопросом, в свою
        // очередь, сначала раз в неделю, потом раз в месяц, пока ни одного браузера не пускали. Когда и как, решает мозг персонажей.
        viewModelScope.launch {
            pageAddress.filterNotNull().first()
            brain.offerWeb(used = ::webUsed, clock = clock)
        }
        // Предложения пересобираются на паузу в наборе, а не на каждый символ:
        // поиск ходит в базу, и дёргать её на «г», «гр», «гре» незачем.
        viewModelScope.launch {
            input
                .debounce(SEARCH_DEBOUNCE_MS)
                .distinctUntilChanged()
                .mapLatest { text ->
                    // Вес в поиск не уходит: «82.4 кг» не блюдо, и выдача по нему
                    // была бы шумом поверх единственного осмысленного действия.
                    // Поиск не идёт и по строке, дописываемой к отсканированному:
                    // товар уже опознан кодом точнее любого совпадения по названию,
                    // а выдача поверх него была бы шумом.
                    // И по строке без единой буквы: «200» — начало «200 г гречки»,
                    // а не блюдо, и ответ «ничего не нашлось» перебивал бы человека
                    // на полуслове.
                    // И по вопросу, когда на него есть кому ответить: «сколько я
                    // съел вчера?» — не блюдо, и «ничего не нашлось» было бы глупостью.
                    // И по просьбе об адресе страницы: «компьютер» — не еда.
                    if (text.isBlank() || parseWeight(text) != null || text.continuesScan() || text.continuesChosen() ||
                        text.none(Char::isLetter) || (assist.value.ready && isQuestion(text)) ||
                        (peers != null && asksForPage(text)) || asksForTreadmill(text) || asksForSteps(text) ||
                        (outbox != null && asksForSend(text))
                    ) {
                        null
                    } else {
                        try {
                            val context = context()
                            val list = resolver.suggestList(text, context)
                            // Нашлось не всё, а есть нейросеть — строка остаётся ей: она разберёт и остальное.
                            if (list != null && (list.unknown.isEmpty() || !assist.value.ready)) Answer(text, list.items, several = true, unknown = list.unknown)
                            else Answer(text, resolver.suggest(text, context))
                        } catch (cancellation: CancellationException) {
                            throw cancellation
                        } catch (error: Exception) {
                            // Поиск идёт на каждый ввод. Сбой — это пустой список
                            // предложений, а не падение посреди набора.
                            Log.e(TAG, "поиск «$text» не удался", error)
                            Answer(text, emptyList())
                        }
                    }
                }
                .collect { found ->
                    answer.value = found
                    // Каждый ответ закрывает ожидание: строку могли переписать, и тогда
                    // отправленного в ней уже нет.
                    val waiting = submitted
                    submitted = null
                    if (found != null && found.query == waiting) record(found)
                }
        }

        // Есть ли нейросеть, спрашивается один раз: модель не появляется
        // и не пропадает посреди сессии экрана.
        assistant?.let { model ->
            viewModelScope.launch {
                val ready = try {
                    model.ready()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Log.e(TAG, "нейросеть не ответила, есть ли она", error)
                    false
                }
                assist.value = assist.value.copy(ready = ready)
            }
        }

        // Модели пересчитываются от любого изменения дня или цели. Ставить пересчёт
        // в каждый обработчик по отдельности означало бы рано или поздно забыть один
        // из них и показывать вчерашние предсказания.
        viewModelScope.launch {
            combine(
                data.filterNotNull().map { Triple(it.date, it.day, it.goal) }.distinctUntilChanged(),
                // Подсказки прошлого дня — для выбранного приёма: «обычно на ужин».
                pickedMeal,
            ) { (_, dayTotals, _), _ -> dayTotals }
                .collect { dayTotals -> recompute(dayTotals.entries) }
        }
    }

    // --- Сборка ленты -----------------------------------------------------------------

    /**
     * Лента целиком.
     *
     * Порядок реплик — порядок разговора: сначала то, что записал человек, потом
     * то, что на это отвечает приложение. Поэтому остаток и перебор стоят в конце,
     * а сводка дня — в начале и только пока записей нет.
     *
     * Прошлый день — та же переписка, но без вопросов «про сейчас»: пропущенный
     * обед, остаток и утренняя сводка про вчера звучат поздно и неправдой.
     *
     * Персонажи говорят по одному: пока вопрос ждёт ответа (см. [awaitsAnswer]),
     * пропущенный приём, остаток и перебор ждут вместе с ним — вопрос не тонет
     * среди подсказок.
     *
     * @param pastMeal приём, в который пишется прошлый день; `null` — открыт сегодняшний
     */
    private fun buildFeed(
        loaded: DayData,
        models: PersonalState,
        typed: TypingState,
        replies: List<DayReply>,
        pending: FeedItem.Outbox?,
        pastMeal: MealType?,
        sending: Set<String>,
        address: String? = null,
    ): List<FeedItem> {
        val now = nowMillis()
        val hour = hourNow()
        val isToday = pastMeal == null
        val dayTotals = loaded.day
        val goal = loaded.goal
        val feed = mutableListOf<FeedItem>(FeedItem.DaySeparator(dayLabel(loaded.date, loaded.today)))

        if (dayTotals.entries.isEmpty()) {
            if (isToday) {
                daySummary(goal?.kcal?.takeIf { it > 0 }, loaded.week, models.dayOutline, hour)?.let { feed += it }
            } else {
                feed += FeedItem.EmptyDay
            }
        }

        val lastEntryAt = dayTotals.entries.maxOfOrNull { it.createdAt }
        // Предложение соседа держит слово наравне с вопросом персонажа: и то и другое
        // ждёт ответа, а персонажи говорят по одному.
        val waiting = isToday &&
            (
                awaitsAnswer(loaded.said, lastEntryAt) ||
                    awaitsOffer(loaded.offers, lastEntryAt) ||
                    awaitsBrowser(loaded.browsers, lastEntryAt)
                )
        // Вопрос про приём стоит у своего приёма, а не по времени ответа, — см. ниже.
        // Отправленное — тоже след того, что человек только что сделал: в ленте оно рядом с ответами сессии.
        val told = replies.filterNot { it.item is FeedItem.Gap }.map { it.spoken() } +
            loaded.sent.filter { it.hiddenAt == null }.map { it.toFeedItem(sending = it.replyKey in sending, isToday = isToday) }
        // Убранное корзинкой в переписку не встаёт; ждать ответа оно не может — убирается только отвеченное.
        val spoken = loaded.said.filter { it.hiddenAt == null }.map { it.toFeedItem(address) } +
            loaded.offers.filter { it.hiddenAt == null }.map { it.toFeedItem() } +
            loaded.browsers.filter { it.hiddenAt == null }.map { it.toFeedItem() } +
            told
        // Кто когда говорил: после любой реплики блюдо встаёт новым пузырьком под ней. Сказанное в другой день
        // записей этого дня не делит.
        val breaks = spoken.filter { it.minute != Int.MAX_VALUE }.map { it.at }
        val bubbles = groupIntoBubbles(dayTotals.entries, zone, activeMeal = pastMeal, breaks = breaks)
        val body = interleave(bubbles, spoken, zone).toMutableList()
        // Отвеченный «Обед был?» стоит там же, где был задан; новый — только когда слово свободно.
        val answered = replies.mapNotNull { it.item as? FeedItem.Gap }
        val live = models.mealGap
            ?.takeIf { gap -> isToday && !waiting && answered.none { it.gap.meal == gap.meal } }
            ?.let { FeedItem.Gap(it, told = askedAbout(it, loaded.said)?.mascot) }
            // Персонаж уже спросил словами; без вариантов добавить к ним нечего.
            ?.takeIf { it.told == null || it.gap.suggestions.isNotEmpty() }
        // Позже других — первым: место считается по пузырькам, и порядок вопросов не путается.
        (answered + listOfNotNull(live)).sortedByDescending { it.gap.typicalHour }.forEach { gap ->
            val asked = askedAbout(gap.gap, loaded.said)?.takeIf { gap.told != null }
            val under = body.indexOfFirst { asked != null && it is FeedItem.Said && it.id == asked.id }
            body.add(if (under >= 0) under + 1 else gapPosition(body, gap.gap, zone), gap)
        }
        // Плашка шагов — над ответами, сказанными после последней записи: новый ответ встаёт в конец, под неё.
        stepsOf(loaded)?.let { steps ->
            val lastMeal = body.indexOfLast { it is FeedItem.Meal }
            val toldItems = told.map { it.item }
            val answer = (lastMeal + 1..body.lastIndex).firstOrNull { body[it] in toldItems }
            body.add(answer ?: body.size, steps)
        }
        feed += body
        // Предложение отправить — тоже реплика: пока вопрос ждёт ответа, оно ждёт с ним.
        pending?.takeUnless { waiting }?.let { feed += it }
        // Соседи ждут вместе с остальными: персонажи говорят по одному.

        // Перебор вытесняет остаток, а не дополняет его: это один и тот же ответ
        // на один и тот же вопрос, и показывать оба значило бы спорить с собой.
        val target = goal?.kcal?.takeIf { it > 0 }
        when {
            // Подсказки и итоги ждут ответа на вопрос.
            waiting -> Unit
            target != null && dayTotals.totals.kcal > target ->
                feed += FeedItem.Over(dayTotals.totals.kcal - target, past = !isToday)
            // Отказанная стоит среди реплик со своим ответом — вторая, живая, рядом с ней не встаёт.
            isToday -> models.dayPlan
                ?.takeIf { replies.none { it.item is FeedItem.Remaining } }
                ?.let { feed += FeedItem.Remaining(it, nextMealTitle(hour)) }
        }

        typed.notFound?.let {
            val query = it.query.trim()
            feed += FeedItem.NotFound(query, typed.assist.about(query))
        }

        return feed
    }

    /**
     * Плашка шагов дня — после записей. Сегодня она стоит и при нуле, если шагомер телефона отдаёт шаги:
     * утром ей есть куда расти. Прошлый день без шагов — без плашки: там уже ничего не прибавится.
     */
    private fun stepsOf(loaded: DayData): FeedItem.Steps? {
        val walked = loaded.walked ?: return null
        if (loaded.date != loaded.today) {
            val total = walked.week[loaded.date.toEpochDays()] ?: 0
            return if (total > 0) FeedItem.Steps(steps = total, goal = walked.goal) else null
        }
        val steps = walked.today ?: return null
        val shown = steps.phone != null || steps.treadmill > 0 || walked.liveKmh != null
        return if (shown) FeedItem.Steps(steps = steps.total, goal = walked.goal, liveKmh = walked.liveKmh) else null
    }

    /**
     * Ряд над строкой ввода.
     *
     * Порядок проверок — порядок приоритета: вес важнее поиска, потому что он
     * уже однозначен; скан важнее предсказаний, потому что человек только что
     * навёл камеру.
     */
    private fun composerRow(typed: TypingState, models: PersonalState, pastMeal: MealType?): ComposerRow = when {
        // Скан идёт первым: пока в строке стоит опознанный товар, всё остальное
        // в этом ряду было бы предложением заменить точное совпадение догадкой.
        typed.scanned != null -> ComposerRow.Scanned(typed.scanned.withTypedGrams(typed.input))
        typed.chosen != null -> ComposerRow.Chosen(typed.chosen.withTypedGrams(typed.input))
        typed.weightGrams != null -> ComposerRow.Weight(typed.weightGrams)
        peers != null && asksForPage(typed.input) -> ComposerRow.Page
        treadmill != null && asksForTreadmill(typed.input) -> ComposerRow.Treadmill(change = treadmill.chosen.value != null)
        asksForSteps(typed.input) -> ComposerRow.Steps
        outbox != null && asksForSend(typed.input) -> ComposerRow.Send
        typed.suggestions.isNotEmpty() && typed.several -> ComposerRow.Several(typed.suggestions)
        typed.suggestions.isNotEmpty() -> ComposerRow.Results(typed.suggestions)
        typed.input.isBlank() && models.predictions.isNotEmpty() ->
            ComposerRow.Predictions(models.predictions, meal = pastMeal)
        else -> ComposerRow.None
    }

    /**
     * Пересчёт всех шести моделей.
     *
     * История сбрасывается в самом начале: любое изменение дня делает её счётчики
     * неверными, а модели, посчитанные по устаревшим счётчикам, врут незаметно.
     */
    private suspend fun recompute(entries: List<DiaryEntryEntity>) {
        try {
            personal.invalidate()
            val tdee = personal.tdee(today)
            val context = context(prevRefKey = entries.lastRefKey())
            // Пропуск, остаток и раскладка дня — про «сейчас», и считать их
            // для прошлого дня незачем: в его переписке их нет.
            val forToday = !isPast
            personalState.value = PersonalState(
                predictions = personal.predictions(context),
                mealGap = if (forToday) personal.mealGap(context, entries) else null,
                dayPlan = if (forToday) personal.remainingPlan(context, entries) else null,
                // Расход нужен шиту цели, а цель всегда правится с сегодня.
                tdee = tdee,
                dayOutline = if (forToday) personal.dayOutline(context) else null,
                lastWeightGrams = personal.latestWeight(today),
            )
            // Обещали посчитать расход по весу — посчитали: Яйцо называет его, один раз за жизнь.
            if (tdee != null && tdeeNews == null) {
                tdeeNews = viewModelScope.launch { brain.tellTdee(tdee.kcalPerDay, clock) }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            // Персонализация — надстройка. Её отказ не должен уносить дневник.
            Log.e(TAG, "пересчёт моделей не удался", error)
            personalState.value = PersonalState()
        }
    }

    /** Новость о посчитанном расходе ждёт своей очереди — или уже сказана. */
    private var tdeeNews: Job? = null

    /** Строка продолжает отсканированное: к названию дописывают вес. */
    private fun String.continuesScan(): Boolean =
        scanned.value?.let { startsWith(it.sourceText) } == true

    /** Строка продолжает выбранное первым тапом: к названию дописывают вес. */
    private fun String.continuesChosen(): Boolean =
        chosen.value?.let { startsWith(it.item.sourceText) } == true

    fun onInputChange(text: String) {
        input.value = text
        // Человек пишет сам — «как вчера» его уже не перебивает.
        if (text.isNotBlank()) repeatOffer?.cancel()
        if (text.isBlank()) answer.value = null

        // Отсканированное держится, пока в строке стоит его название: человек
        // дописывает к нему вес, а не ищет другое блюдо. Стёр название — значит,
        // от скана ушёл, и чипс уходит вместе с ним.
        val scan = scanned.value
        if (scan != null && !text.startsWith(scan.sourceText)) scanned.value = null
    }

    /**
     * Кладёт выбранное предложение в сегодняшний день и очищает поле.
     *
     * Поле чистится сразу, не дожидаясь записи: следующее блюдо можно начинать
     * набирать немедленно, а вставка идёт своим чередом.
     *
     * @param meal куда положить. Задаётся, когда человек закрывает пропущенный
     *        приём пищи: в 16:00 добавленный обед должен остаться обедом.
     */
    fun onPick(item: ResolvedItem, meal: MealType? = null) {
        val candidate = item.candidate ?: return
        if (item.grams <= 0) return
        val picked = chosen.value
        if (picked != null && picked.item.candidate?.ref == candidate.ref) return recordChosen(picked, input.value)

        // Вес не назван — первый тап вписывает продукт в строку: «ры» → «Рыба », и можно дописать
        // граммы. Угаданная порция запишется вторым тапом. Перечень и предложения нейросети — несколько
        // блюд одной фразы, их строку не подменить одним названием: там тап записывает сразу.
        // Название уже стоит в строке целиком — вписывать нечего, тап записывает.
        val found = answer.value
        if (meal == null && item.gramsGuessed && found != null && !found.several && item.source != EntrySource.LLM &&
            !item.namedBy(input.value)
        ) {
            choose(Chosen(item.copy(sourceText = candidate.displayName), found.query, found.items, prediction = false))
            return
        }
        add(item, meal)
    }

    /** «Обычно в это время»: первый тап вписывает продукт в строку, второй записывает обычную порцию. */
    fun onChoosePrediction(candidate: FoodCandidate) {
        val grams = candidate.servingG?.takeIf { it > 0 } ?: return
        val item = ResolvedItem(
            sourceText = candidate.displayName,
            candidate = candidate,
            grams = grams,
            confidence = 1f,
            source = EntrySource.MANUAL,
            gramsGuessed = true,
        )
        choose(Chosen(item, query = "", shown = emptyList(), prediction = true))
    }

    private fun choose(pick: Chosen) {
        scanned.value = null
        answer.value = null
        // Строка — первой: её сторож снимает выбор, названия которого в строке нет.
        input.value = "${pick.item.sourceText} "
        chosen.value = pick
    }

    /** Второй тап или отправка: записать выбранное с дописанным весом, а нет его — с угаданным. */
    private fun recordChosen(pick: Chosen, line: String) {
        chosen.value = null
        val item = pick.item.withTypedGrams(line)
        val candidate = item.candidate ?: return
        if (pick.prediction) {
            input.value = ""
            onPickPrediction(candidate, grams = item.grams, portion = item.namedPortion())
        } else {
            add(item, meal = null, found = Answer(pick.query, pick.shown), query = pick.query)
        }
    }

    private fun add(item: ResolvedItem, meal: MealType?, found: Answer? = answer.value, query: String = input.value) {
        val candidate = item.candidate ?: return

        val shown = found?.items.orEmpty()
        val several = found?.several == true
        val pickedIndex = shown.indexOfFirst { it.candidate?.ref == candidate.ref }
        val proposed = item.source == EntrySource.LLM

        // Перечень (и предложения нейросети) — это несколько блюд одной фразы, а не
        // варианты одного: «борщ и кефир» записываются двумя тапами, и после первого
        // кефир обязан остаться на месте вместе со строкой.
        val rest = if (proposed || several) shown - item else emptyList()
        if (rest.isEmpty()) {
            input.value = found?.unknown.orEmpty().joinToString(", ")
            answer.value = null
        } else {
            answer.value = Answer(query, rest, several, found?.unknown.orEmpty())
        }
        if (sendAway(listOf(candidate to item.grams))) return
        val before = dayKcal()
        val today = !isPast

        viewModelScope.launch {
            val context = context()
            val target = meal ?: context.meal
            val id = diary.add(
                candidate = candidate,
                grams = item.grams,
                meal = target,
                date = context.dateEpochDay,
                source = item.source,
                now = entryTime(target),
            )
            // Выбор из предложений нейросети ранжированию не урок: она показывала
            // не выдачу поиска, и правильного места в ней у продукта не было.
            if (pickedIndex >= 0 && !proposed) {
                // В перечне соседние чипсы — другие блюда, а не отвергнутые варианты этого.
                if (several) learn(item.sourceText, listOf(item), 0, item, context)
                else learn(query, shown, pickedIndex, item, context)
            }
            reactToMeal(id, before, today)
        }
    }

    /**
     * Добавление предсказанного продукта — идеи 1, 4 и 5.
     *
     * Ранжирующая модель об этом не узнаёт намеренно: человек выбирал не из выдачи
     * поиска, и считать это исправлением ранжирования значило бы учить её на том,
     * чего она не показывала.
     *
     * @param portion вес, который человек дописал сам; `null` — записывается предложенный
     */
    fun onPickPrediction(
        candidate: FoodCandidate,
        meal: MealType? = null,
        grams: Int? = candidate.servingG,
        portion: PortionObservation? = null,
    ) {
        if (grams == null || grams <= 0) return
        if (sendAway(listOf(candidate to grams))) return
        val before = dayKcal()
        val today = !isPast

        viewModelScope.launch {
            val context = context()
            val target = meal ?: context.meal
            val id = diary.add(
                candidate = candidate,
                grams = grams,
                meal = target,
                date = context.dateEpochDay,
                source = EntrySource.MANUAL,
                now = entryTime(target),
            )
            portion?.let { personal.onPortionNamed(it, nowMillis()) }
            reactToMeal(id, before, today)
        }
    }

    /** Журнал подтверждения плюс шаг обучения ранжирования и памяти порций. */
    private suspend fun learn(
        query: String,
        shown: List<ResolvedItem>,
        pickedIndex: Int,
        item: ResolvedItem,
        context: PersonalContext,
    ) {
        personal.onConfirmed(
            ConfirmedPick(
                context = context,
                query = query,
                shown = shown.mapNotNull { suggestion ->
                    suggestion.candidate?.let { ShownCandidate(it.ref, it.exactMatch) }
                },
                pickedIndex = pickedIndex,
                portion = item.namedPortion(),
                now = nowMillis(),
            )
        )
    }

    // --- Нейросеть ------------------------------------------------------------------------

    /**
     * «Разобрать нейросетью» в реплике «не нашлось».
     *
     * Предложения встают чипсами над строкой ввода — туда же, где стоит выдача
     * поиска, — и записываются только тапом. Пока модель думала, человек мог
     * переписать строку: тогда ответ про старую фразу уже не нужен.
     */
    fun onAskAssistant(query: String) = askAssistant(query, found = null)

    /** @param found что нашёл справочник: нейросеть не разобрала — записывается оно, как без неё */
    private fun askAssistant(query: String, found: Answer?) {
        val model = assistant ?: return
        if (!assist.value.ready || assist.value.thinking != null) return
        assist.value = assist.value.copy(thinking = query)

        viewModelScope.launch {
            val items = try {
                model.propose(query).filter { it.candidate != null && it.grams > 0 }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // Модель занята, не скачана, ответила кашей — для человека всё это
                // одно: не разобрала. Падать посреди дневника из-за неё нельзя.
                Log.e(TAG, "нейросеть не разобрала «$query»", error)
                emptyList()
            }
            val state = assist.value
            assist.value = state.copy(
                thinking = null,
                failed = if (items.isEmpty()) state.failed + query else state.failed,
            )
            val current = input.value
            when {
                current.trim() != query -> Unit
                items.isNotEmpty() -> answer.value = Answer(current, items)
                found != null -> record(found)
            }
        }
    }

    /**
     * Вопрос к дневнику: «сколько белка за неделю?», «что я ел вчера?».
     *
     * Вопрос и ответ встают в ленту открытого дня как разговор этой сессии,
     * а не как записи: завтра вчерашний ответ «осталось 400 ккал» был бы неправдой.
     */
    private fun askDiary(question: String) {
        val model = assistant ?: return
        input.value = ""
        answer.value = null

        val time = formatTime(nowMillis(), zone)
        val asked = FeedItem.Question(nextReplyId(), question.trim(), time)
        val reply = FeedItem.Answer(nextReplyId(), text = "", time = time, done = false)
        val day = shownDay
        val at = nowMillis()
        sessionReplies.value += listOf(DayReply(day, asked, at), DayReply(day, reply, at))

        viewModelScope.launch {
            var text = ""
            try {
                model.answer(asked.text).collect { partial ->
                    text = partial
                    updateAnswer(reply.id) { it.copy(text = partial) }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.e(TAG, "нейросеть не ответила на «${asked.text}»", error)
            }
            val final = text.trim().ifEmpty { NO_ANSWER }
            updateAnswer(reply.id) { it.copy(text = final, time = formatTime(nowMillis(), zone), done = true) }
        }
    }

    private fun updateAnswer(id: Int, change: (FeedItem.Answer) -> FeedItem.Answer) {
        sessionReplies.value = sessionReplies.value.map { reply ->
            val item = reply.item
            if (item is FeedItem.Answer && item.id == id) reply.copy(item = change(item)) else reply
        }
    }

    // --- Вход с виджета ---------------------------------------------------------------

    private val focusAsks = Channel<Unit>(Channel.BUFFERED)

    /** Поставить курсор в строку ввода и открыть клавиатуру: человек тапнул по строке — только не здесь, а на виджете. */
    val inputFocus: Flow<Unit> = focusAsks.receiveAsFlow()

    /**
     * Пришли с виджета. Он про сегодня, поэтому открытый прошлый день и шит закрываются: еда иначе легла бы во вчера.
     * Тап по числу — просто «открыть дневник», он ничего не трогает. Недописанный новый продукт — тоже не трогаем:
     * человек мог выйти посмотреть этикетку, а набранное живёт только в этом окне.
     */
    fun onEnter(entrance: Entrance) {
        val open = overlay.value
        val writing = open is Overlay.AddProduct || open is Overlay.Scan && open.step is ScanStep.NewProduct
        if (entrance == Entrance.Diary || writing) return
        onDismissOverlay()
        onCancelShare()
        onSelectDay(today)
        when (entrance) {
            Entrance.Diary -> Unit
            Entrance.Input -> focusAsks.trySend(Unit)
            Entrance.Scan -> onOpenScan()
            is Entrance.Food -> viewModelScope.launch {
                val food = personal.known(entrance.refKey, clock.todayIn(zone).toEpochDays())
                // Виджет мог устареть, и продукта в дневнике уже нет — тогда просто строка.
                if (food == null) focusAsks.trySend(Unit) else onChoosePrediction(food)
            }
        }
    }

    // --- Скан штрих-кода --------------------------------------------------------------

    fun onOpenScan() {
        overlay.value = Overlay.Scan()
    }

    /**
     * Код распознан — дальше цепочка: свои продукты, справочник, кэш, сеть.
     *
     * Найденное показывается чипсом и ждёт тапа, а не падает в дневник само.
     * Скан опознаёт товар, но не знает, сколько его съели, и молча записать
     * целую пачку было бы хуже, чем не записать ничего.
     */
    fun onScanned(gtin: String) {
        // Окно не закрывается, пока идёт поиск: он доходит до сети и длится
        // секунды, а закрытое окно на это время показывало дневник, и промах
        // открывал уже второе окно со своей камерой — экран мигал.
        val searching = Overlay.Scan(ScanStep.Searching(gtin))
        overlay.value = searching
        scanned.value = null

        viewModelScope.launch {
            val lookup = try {
                food.byBarcode(gtin)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                // Сюда входит и отсутствие сети. Промах и сбой ведут в одну и ту же
                // форму, и различать их перед человеком незачем.
                Log.e(TAG, "поиск по коду $gtin не удался", error)
                BarcodeLookup.Miss
            }

            // Окно могли закрыть посреди поиска — тогда промах его не открывает.
            val stillWaiting = overlay.value == searching

            when (lookup) {
                // Промах ведёт прямо в карточку продукта в том же окне: код уже
                // известен, остальное человек снимет камерой или впишет сам.
                BarcodeLookup.Miss ->
                    if (stillWaiting) overlay.value = Overlay.Scan(ScanStep.NewProduct(gtin))
                // Известное название встаёт в карточку сразу: его не надо ни снимать,
                // ни вписывать. Похожего из справочника у пачки с кодом нет: её дописывают до конца.
                is BarcodeLookup.NameOnly ->
                    if (stillWaiting) overlay.value = Overlay.Scan(ScanStep.NewProduct(gtin, name = lookup.name))
                is BarcodeLookup.Found -> {
                    // Сначала чипс, потом закрыть: иначе на миг виден дневник с пустой строкой.
                    putScanned(lookup.candidate, EntrySource.BARCODE)
                    if (stillWaiting) overlay.value = Overlay.None
                }
            }
        }
    }

    /**
     * Найденный товар — чипсом, его название — в строку ввода, курсор за ним.
     *
     * Скан опознал товар, но не знает, сколько его съели, и дописать «150» к уже
     * готовой строке быстрее, чем открывать отдельный шит веса. Чипс при этом
     * остаётся и считает калории от набранного.
     */
    private suspend fun putScanned(candidate: FoodCandidate, source: EntrySource) {
        scanned.value = resolver.resolve(candidate, source)
        input.value = "${candidate.displayName} "
    }

    /** Тап по отсканированному. Ранжирующая модель об этом не узнаёт — см. [PersonalRepository.onPortionNamed]. */
    fun onPickScanned(item: ResolvedItem) {
        val candidate = item.candidate ?: return
        if (item.grams <= 0) return

        scanned.value = null
        input.value = ""
        if (sendAway(listOf(candidate to item.grams))) return
        val before = dayKcal()
        val today = !isPast
        viewModelScope.launch {
            val context = context()
            val id = diary.add(
                candidate = candidate,
                grams = item.grams,
                meal = context.meal,
                date = context.dateEpochDay,
                source = item.source,
                now = entryTime(context.meal),
            )
            item.namedPortion()?.let { personal.onPortionNamed(it, nowMillis()) }
            reactToMeal(id, before, today)
        }
    }

    /**
     * Сохранение продукта, заведённого руками поверх камеры.
     *
     * Продукт оседает локально и находится мгновенно навсегда, а копия уходит
     * в очередь отправки — чтобы следующий человек с той же пачкой заводить
     * его уже не стал. Валидация цифр осталась на экране: сюда попадает только
     * прошедшее её.
     *
     * В дневник продукт сам не падает: он показывается чипсом и ждёт тапа.
     * Экран съёмки знает, что это за товар, но не знает, сколько его съели.
     */
    fun onSaveNewProduct(gtin: String?, name: String, nutriments: Nutriments, shortName: String? = null) {
        overlay.value = Overlay.None
        onScanFinished()
        refreshOutbox()

        viewModelScope.launch {
            val candidate = try {
                food.saveOwnProduct(gtin, name, nutriments, nowMillis(), shortName)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.e(TAG, "не удалось сохранить продукт $gtin", error)
                return@launch
            }

            // Тот же путь, что и у скана по коду. Человек только что заполнил
            // карточку продукта — заставлять его после этого ещё и искать его
            // в поиске было бы издевательством.
            putScanned(candidate, EntrySource.MANUAL)
            onContributionQueued()
        }
    }

    /**
     * Название с пачки — в справочник: вдруг такой продукт там уже есть.
     *
     * Промах по коду и нечитаемая таблица — частый исход, а «Творог 5%» в справочнике
     * есть почти всегда. Поиск тот же, что у строки ввода: по словам, а не нашлось —
     * по смыслу. Найденное карточка только предлагает; сбой — значит, предлагать нечего.
     */
    suspend fun matchLabelName(query: String): FoodCandidate? =
        try {
            food.search(query, limit = 1).firstOrNull()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.e(TAG, "справочник не ответил на «$query»", error)
            null
        }

    /** Справочная клетчатка продукта с таким названием — подсказка пустому полю правки; не ответил — без неё. */
    suspend fun fiberHint(name: String): Int? =
        try {
            food.fiberHint(name)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Log.e(TAG, "справочник не подсказал клетчатку «$name»", error)
            null
        }

    /**
     * Человек взял похожий из справочника вместо того, чтобы заводить продукт.
     *
     * Ничего не сохраняется: числа у похожего справочные, а не с этой пачки, и
     * записать их под её кодом — отправить в общую базу выдумку. Дальше тот же путь,
     * что у найденного по коду: название в строке ввода, чипс ждёт веса.
     */
    fun onPickLabelMatch(candidate: FoodCandidate) {
        viewModelScope.launch {
            // Сначала чипс, потом закрыть, см. [onScanned].
            putScanned(candidate, EntrySource.VISION)
            onDismissOverlay()
        }
    }

    /**
     * «Нет штрих-кода» в сканере: снимать будут этикетку.
     *
     * У развесного, домашнего, вскрытой упаковки кода нет вовсе, а таблица
     * пищевой ценности есть. Карточка открывается в том же окне, камера не гаснет.
     *
     * Только с шага кода: прочитанный в ту же секунду код побеждает нажатие —
     * найдётся товар, карточка не нужна, а промах откроет её сам, уже с кодом.
     */
    fun onNoBarcode() {
        if (overlay.value == Overlay.Scan(ScanStep.Barcode)) {
            overlay.value = Overlay.Scan(ScanStep.NewProduct())
        }
    }

    // --- Свой продукт из ненайденного слова ---------------------------------------------

    /**
     * «Добавить» на ненайденном слове: форма без камеры, название уже вписано.
     *
     * Домашнее и развесное снимать нечем, а цифры пирога человек знает сам — камера тут
     * только мешала бы. Штрих-код снимается по кнопке в форме, см. [onScanProductCode].
     */
    fun onAddProduct(query: String) {
        overlay.value = Overlay.AddProduct(newProductFormFor(query))
    }

    fun onProductForm(form: NewProductForm) {
        val open = overlay.value as? Overlay.AddProduct ?: return
        overlay.value = open.copy(form = form)
    }

    /** Камера поверх формы — только ради кода; набранное ждёт под ней. */
    fun onScanProductCode() {
        val open = overlay.value as? Overlay.AddProduct ?: return
        overlay.value = open.copy(scanning = true)
    }

    fun onProductCode(gtin: String) {
        val open = overlay.value as? Overlay.AddProduct ?: return
        if (!open.scanning) return
        overlay.value = Overlay.AddProduct(open.form.copy(barcode = gtin))
    }

    fun onCancelProductCode() {
        val open = overlay.value as? Overlay.AddProduct ?: return
        overlay.value = open.copy(scanning = false)
    }

    /** Тот же путь, что у карточки сканера: продукт оседает локально и встаёт в строку ввода. */
    fun onSaveAddedProduct() {
        val form = (overlay.value as? Overlay.AddProduct)?.form ?: return
        val nutriments = form.nutriments?.takeIf { form.canSave } ?: return
        onSaveNewProduct(form.gtin, form.name.trim(), nutriments, form.savedShortName)
    }

    // --- Проверка распознавания этикетки ----------------------------------------------

    fun onOpenLabelDebug() {
        overlay.value = Overlay.LabelDebug
    }

    /**
     * Тестовая съёмка закончилась кнопкой «Готово».
     *
     * В дневник и в справочник отсюда не уходит ничего — смысл ровно в одном:
     * сложить разбор в лог целиком, чтобы его можно было разглядывать после,
     * не держа пачку перед камерой.
     */
    fun onLabelDebugRead(reading: LabelReading) {
        overlay.value = Overlay.None
        onScanFinished()
        refreshOutbox()

        val draft = reading.draft
        Log.i(TAG, "этикетка: ${reading.trace.route.title}, " +
            "${if (reading.confident) "сошлось" else "не сошлось"}; " +
            "ккал=${draft.kcal100} Б=${draft.prot100} Ж=${draft.fat100} У=${draft.carb100} (сотые грамма)")
        Log.i(TAG, "этикетка, строки: ${reading.trace.lines.joinToString(" | ")}")
        if (reading.trace.zeroedLabels.isNotEmpty()) {
            Log.i(TAG, "этикетка, принято за ноль: ${reading.trace.zeroedLabels.joinToString(", ")}")
        }
    }

    // --- Правка записи: вес, приём пищи, удаление -------------------------------------

    fun onEditEntry(entry: DiaryEntryEntity) {
        val pickMeal = entry.dateEpochDay != today
        val known = dishes
        if (known == null || parseFoodRef(entry.foodRef) !is FoodRef.User) {
            overlay.value = Overlay.EditEntry(entry, pickMeal)
            return
        }
        // Свой продукт может оказаться блюдом: шит открывается сразу с составом, а не дорисовывает его.
        viewModelScope.launch { overlay.value = Overlay.EditEntry(entry, pickMeal, known.dishOf(entry)) }
    }

    // --- Свои блюда -------------------------------------------------------------------

    /** Тап по цифрам пузырька: назвать его блюдом. Из одного продукта блюда не бывает. */
    fun onNameDish(entries: List<DiaryEntryEntity>) {
        if (dishes == null || entries.size < 2) return
        overlay.value = Overlay.NameDish(entries)
    }

    /**
     * Пузырёк назван: его записи становятся одной записью блюда, а блюдо — своим продуктом, который
     * находится поиском. Яйцо подтверждает одной репликой: на шаг человека — одно сообщение.
     */
    fun onSaveDish(entries: List<DiaryEntryEntity>, name: String) {
        overlay.value = Overlay.None
        val known = dishes ?: return
        viewModelScope.launch {
            known.save(name, entries, nowMillis()) ?: return@launch
            // Учит, что дальше хватит названия, — первые два раза; потом это и так видно по плашке под плёнкой.
            if (known.ids().size <= TAUGHT_DISHES) brain.dishSaved(name.trim(), clock.now())
        }
    }

    /**
     * Поправили блюдо из записи: название и вес составляющих. Шит остаётся открытым уже с ним — как
     * после правки продукта.
     */
    fun onSaveDishParts(entry: DiaryEntryEntity, name: String, grams: List<Int>) {
        val known = dishes ?: return
        viewModelScope.launch {
            val edited = known.update(entry, name, grams) ?: return@launch
            overlay.value = Overlay.EditEntry(edited, edited.dateEpochDay != today, known.dishOf(edited))
            refreshOpen(edited)
        }
    }

    /**
     * Тап по плашке блюда: оно раскрывается прямо в пузырьке — плёнка уезжает, видны продукты этой записи.
     * Тап по раскрытому собирает его обратно.
     */
    fun onDishTap(entry: DiaryEntryEntity) {
        val known = dishes ?: return
        if (openDish.value?.entryId == entry.id) {
            openDish.value = null
            return
        }
        viewModelScope.launch {
            val parts = known.partsOf(entry) ?: return@launch
            openDish.value = OpenDish(entry.id, parts)
        }
    }

    /** Тап по продукту раскрытого блюда — его вес в этой записи. */
    fun onEditPart(entry: DiaryEntryEntity, index: Int) {
        val parts = openDish.value?.takeIf { it.entryId == entry.id }?.parts ?: return
        val part = parts.getOrNull(index) ?: return
        overlay.value = Overlay.EditPart(entry, index, part, removable = parts.count { !it.removed } > 1)
    }

    /**
     * Вес продукта в раскрытом блюде сохранён — только для этой записи: рецепт блюда прежний. Ноль убирает
     * продукт: он остаётся зачёркнутым, тап вернёт его, см. [onRestorePart].
     */
    fun onSavePart(entry: DiaryEntryEntity, index: Int, grams: Int) {
        overlay.value = Overlay.None
        val known = dishes ?: return
        viewModelScope.launch {
            known.setPart(entry, index, grams)?.let { refreshOpen(it) }
            touched.value++
        }
    }

    /**
     * Тап по карточке раскрытого блюда: зачеркнуть продукт — сегодня его не было — или вернуть. Последний не
     * зачёркивается: убрать всё — это удалить запись, для этого карандаш.
     */
    fun onTogglePart(entry: DiaryEntryEntity, index: Int) {
        val known = dishes ?: return
        viewModelScope.launch {
            known.togglePart(entry, index)?.let { refreshOpen(it) }
            touched.value++
        }
    }

    /** Раскрытое блюдо поменялось — его продукты встают по новой записи. */
    private suspend fun refreshOpen(entry: DiaryEntryEntity) {
        if (openDish.value?.entryId != entry.id) return
        openDish.value = dishes?.partsOf(entry)?.let { OpenDish(entry.id, it) }
    }

    /** «Заходи» или «Не надо» Яйцу про рабочий стол: на «да» виджет ставит система, своим окном. Второй тап молчит. */
    fun onAnswerWidget(yes: Boolean) {
        viewModelScope.launch { if (brain.answerWidget(yes, clock.now()) && yes) homeWidget?.pin() }
    }

    /** «Давай» или «Не помню» про пропущенный вчерашний день: на «да» он и открывается. */
    fun onAnswerYesterday(yes: Boolean) {
        viewModelScope.launch { brain.answerYesterday(yes, clock.now())?.let(::onSelectDay) }
    }

    /** «Расскажи» или «Не надо» на предложение записывать вес. */
    fun onAnswerWeight(yes: Boolean) {
        viewModelScope.launch { brain.answerWeight(yes, clock.now()) }
    }

    /** «Расскажи» или «Не сейчас» на предложение своих блюд. */
    fun onAnswerDish(yes: Boolean) {
        viewModelScope.launch { brain.answerDish(yes, clock.now()) }
    }

    /**
     * Шит правки сохранён.
     *
     * Вес и приём пищи пишутся только если действительно изменились. Это не
     * экономия запросов: правка веса — самый чистый сигнал для памяти личных
     * порций, и записывать его на каждое закрытие шита значило бы подтверждать
     * подставленное число от имени человека.
     */
    fun onSaveEntry(entry: DiaryEntryEntity, grams: Int, meal: MealType, name: String? = null) {
        overlay.value = Overlay.None
        if (grams <= 0) return

        viewModelScope.launch {
            if (grams != entry.grams) personal.onGramsEdited(entry.id, grams, nowMillis())
            if (meal != entry.meal) diary.moveToMeal(entry.id, meal)
            // Имя в шите — короткое имя продукта: другое — у всех его записей; пустое — снова сокращённое.
            // У длинного товара без своего имени запоминается и предложенное: человек его видел и сохранил.
            if (name != null && (name.trim() != entry.feedName || entry.awaitsShortName())) diary.rename(entry.id, name, nowMillis())
            diary.entry(entry.id)?.let { refreshOpen(it) }
        }
    }

    /**
     * Человек поправил сам продукт — цифры на 100 г, а не порцию.
     *
     * Шит остаётся открытым и уже с поправленным продуктом: порцию считают по новым
     * цифрам, а следующая правка сравнивается с ними, а не с тем, что было при открытии.
     */
    fun onCorrectProduct(entry: DiaryEntryEntity, name: String, per100: Nutriments, shortName: String? = null) {
        // Короткое имя из правки продукта — как из заголовка порции: другое — у всех записей продукта, пустое — снова сокращённое.
        val renamed = shortName?.trim()?.takeIf { it != entry.shortName.orEmpty() }
        overlay.value = Overlay.EditEntry(
            entry.copy(
                displayName = name.trim().ifBlank { entry.displayName },
                shortName = if (renamed != null) renamed.ifEmpty { null } else entry.shortName,
                kcal100 = per100.kcal100,
                prot100 = per100.prot100,
                fat100 = per100.fat100,
                carb100 = per100.carb100,
                fiber100 = per100.fiber100,
            ),
            pickMeal = entry.dateEpochDay != today,
        )
        viewModelScope.launch {
            diary.correctProduct(entry, name, per100, nowMillis())
            if (renamed != null) diary.rename(entry.id, renamed, nowMillis())
            // Правка продукта с кодом легла в очередь — Яйцо предложит ею поделиться.
            refreshOutbox()
        }
    }

    /**
     * Удаление — сразу и без вопроса, но с ответом «Удалил… Вернуть».
     *
     * Снимок берётся из дня, а не из шита: шит держит запись с момента открытия,
     * а вернуть надо ровно ту, что лежала в дневнике.
     */
    fun onDeleteEntry(entry: DiaryEntryEntity) {
        overlay.value = Overlay.None
        if (openDish.value?.entryId == entry.id) openDish.value = null
        if (vanishing.value == entry.id) return
        val snapshot = shownEntries.find { it.id == entry.id } ?: entry
        vanishing.value = snapshot.id

        viewModelScope.launch {
            // Сначала продукт на глазах рассыпается и его место схлопывается, потом он уходит из дневника:
            // пузырёк не меняется рывком.
            delay(VANISH_MS.toLong())
            diary.delete(snapshot.id)
            // Метка снимается, когда лента уже без записи: снятая раньше, она на кадр вернула бы продукт его место.
            withTimeoutOrNull(VANISH_MS.toLong()) {
                data.first { loaded -> loaded?.day?.entries?.none { it.id == snapshot.id } != false }
            }
            vanishing.value = null
            val now = nowMillis()
            // Удаляют подряд — одна реплика на всё: дописывается к той, что моложе пяти минут, и встаёт в конец.
            val recent = sessionReplies.value.lastOrNull { reply ->
                val item = reply.item as? FeedItem.Deleted
                reply.day == snapshot.dateEpochDay && item != null && !item.restored && now - item.at < DELETED_MERGE_MS
            }
            val previous = recent?.item as? FeedItem.Deleted
            val item = FeedItem.Deleted(
                id = previous?.id ?: nextReplyId(),
                entries = previous?.entries.orEmpty() + snapshot,
                time = formatTime(now, zone),
                at = now,
            )
            sessionReplies.value = sessionReplies.value.filterNot { it === recent } + DayReply(day = snapshot.dateEpochDay, item = item, at = now)
        }
    }

    /**
     * Корзинка у реплики сессии — «Удалил…», «Отправлено на сервер», отвеченное предложение отправить:
     * реплика уходит из переписки. Предложение без ответа ждёт его, как вопрос персонажа, и не убирается.
     */
    fun onHideReply(item: FeedItem) {
        if (item is FeedItem.Outbox && !item.done && !item.declined) return
        sessionReplies.value = sessionReplies.value.filterNot { it.item.key == item.key }
    }

    /**
     * «Вернуть»: запись встаёт обратно той же — с прежним id, приёмом и временем.
     *
     * Реплика остаётся в переписке, а кнопка гаснет сразу, до записи в базу: второй
     * тап по ней вставил бы запись с тем же ключом ещё раз.
     */
    fun onUndoDelete(item: FeedItem.Deleted) {
        val reply = sessionReplies.value.firstOrNull { (it.item as? FeedItem.Deleted)?.id == item.id } ?: return
        val deleted = reply.item as FeedItem.Deleted
        if (deleted.restored) return
        sessionReplies.value = sessionReplies.value.map { if (it === reply) it.copy(item = deleted.copy(restored = true)) else it }

        viewModelScope.launch {
            deleted.entries.forEach { entry ->
                try {
                    diary.restore(entry)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Log.e(TAG, "не удалось вернуть запись ${entry.id}", error)
                }
            }
        }
    }

    /**
     * «Отправить» — кнопкой у строки ввода или ✓ на клавиатуре, это одно и то же.
     *
     * Вес и отсканированный товар записываются сразу. Где есть нейросеть, фраза уходит
     * ей на разбор — как сообщение в мессенджере, — и разобранное встаёт чипсами; не разобрала —
     * тем же нажатием записывается найденное.
     * Что уже стоит чипсами, принимается с первого: выдача поиска отсортирована, и человек
     * видит, что запишется, прямо над кнопкой, а другой вариант выбирает тапом. Блюда
     * из ответа нейросети записываются по одному, как и тапом.
     *
     * Поиск идёт с паузой, и в чипсах может стоять ответ на прошлую строку: «гречка 20»
     * вместо «гречка 200». Такой ответ не годится — запись ждёт поиска, см. [submitted].
     *
     * @return `true`, если что-то записано или отправлено; иначе просто прячется клавиатура
     */
    fun onSubmit(): Boolean {
        val text = input.value
        val scan = scanned.value
        val found = answer.value?.takeIf { it.query == text }
        val answered = found?.items.orEmpty().any { it.source == EntrySource.LLM }
        val canAsk = assist.value.about(text.trim()).let { it == Assist.OFFER || it == Assist.THINKING }
        return when {
            scan != null -> {
                onPickScanned(scan.withTypedGrams(text))
                true
            }
            chosen.value != null -> {
                recordChosen(chosen.value!!, text)
                true
            }
            parseWeight(text) != null -> {
                onLogWeight()
                true
            }
            peers != null && asksForPage(text) -> {
                tellPageAddress(pageAddress.value)
                true
            }
            asksForTreadmill(text) -> {
                requestTreadmill()
                true
            }
            asksForSteps(text) -> {
                onPickSteps()
                true
            }
            outbox != null && asksForSend(text) -> {
                onPickSend()
                true
            }
            assist.value.ready && isQuestion(text) -> {
                askDiary(text)
                true
            }
            // «200» — начало «200 г гречки»: блюда ещё нет, и поиск по такой строке не идёт.
            text.none(Char::isLetter) -> false
            found?.several == true -> record(found)
            // Перечень сначала ищут по справочнику: пока поиск не успел, нейросеть не зовут.
            canAsk && !answered && (found != null || listParts(text) == null) -> {
                askAssistant(text.trim(), found)
                true
            }
            found != null -> record(found)
            else -> {
                submitted = text
                true
            }
        }
    }

    /** Принять найденное: перечень — целиком, иначе то, что стоит первым чипсом. Записывать нечего — `false`. */
    private fun record(found: Answer): Boolean {
        val ready = found.items.filter { it.candidate != null && it.grams > 0 }
        val first = ready.firstOrNull() ?: return false
        if (found.several) recordAll(found, ready) else add(first, meal = null, found = found, query = found.query)
        return true
    }

    /** Весь перечень — одним приёмом и с одной реакцией: на шаг человека — одно сообщение. */
    private fun recordAll(found: Answer, items: List<ResolvedItem>) {
        input.value = found.unknown.joinToString(", ")
        answer.value = null
        if (sendAway(items.mapNotNull { item -> item.candidate?.let { it to item.grams } })) return
        val before = dayKcal()
        val today = !isPast

        viewModelScope.launch {
            val context = context()
            var last = 0L
            for (item in items) {
                val candidate = item.candidate ?: continue
                last = diary.add(
                    candidate = candidate,
                    grams = item.grams,
                    meal = context.meal,
                    date = context.dateEpochDay,
                    source = item.source,
                    now = entryTime(context.meal),
                )
                learn(item.sourceText, listOf(item), 0, item, context)
            }
            reactToMeal(last, before, today)
        }
    }

    // --- Цель и вес -------------------------------------------------------------------

    fun onOpenGoal() {
        overlay.value = Overlay.Goal
    }

    fun onDismissOverlay() {
        val closing = overlay.value
        overlay.value = Overlay.None
        // Сессия съёмки этикетки пишется на диск при закрытии окна — её пора отправлять.
        val labelShot = closing is Overlay.Scan && closing.step is ScanStep.NewProduct
        if (labelShot || closing == Overlay.LabelDebug) {
            onScanFinished()
            refreshOutbox()
        }
    }

    // --- Очередь отправки ---------------------------------------------------------------

    /**
     * Пересчитать, что ждёт отправки.
     *
     * Сессия съёмки пишется на диск в отдельном потоке уже после закрытия экрана,
     * поэтому счёт берётся с паузой — иначе пузырёк не увидел бы только что снятое.
     *
     * Пузырёк стоит, только когда слать есть что и сервер отвечает. Служебное
     * сообщение в ленте уместно, лишь когда по нему можно что-то сделать: с молчащим
     * сервером «Отправить» кончалось бы «сервер не ответил», а отправку при появлении
     * сети воркеры и так делают сами.
     *
     * И не после каждого продукта: раз в день и вечером, с [OUTBOX_EVENING_HOUR], когда за день
     * накопилось. Ответили сегодня — до завтра тишина. Сразу — только по слову, см. [onPickSend].
     */
    private fun refreshOutbox() {
        val source = outbox ?: return
        outboxRefresh?.cancel()
        outboxRefresh = viewModelScope.launch {
            delay(OUTBOX_SETTLE_MS)
            val shown = try {
                val count = source.pending()
                val due = hourNow() >= OUTBOX_EVENING_HOUR && source.answeredOn() != dayNow()
                count.takeUnless { !due || it.isEmpty || !it.exceeds(source.declined()) || !source.reachable() }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.e(TAG, "очередь отправки не посчиталась", error)
                null
            }
            // Идущую отправку не перебиваем: её итог придёт ответом в ленте.
            if (outboxSending) return@launch
            // Номер держится, пока пузырёк на месте: новый ключ — новая реплика с пружиной.
            outboxItem.value = shown?.let { FeedItem.Outbox(it, sending = false, id = outboxItem.value?.id ?: nextReplyId()) }
        }
    }

    /**
     * «отправить» в строке — предложение сразу: хоть утром, хоть второй раз за день и после «Не сейчас».
     * Так его проверяют и так отправляют, не дожидаясь вечера. Слать нечего или сервер молчит — так и отвечают.
     */
    fun onPickSend() {
        val source = outbox ?: return
        input.value = ""
        answer.value = null
        if (outboxSending || outboxItem.value != null) return
        outboxRefresh?.cancel()
        outboxRefresh = viewModelScope.launch {
            val (count, reachable) = try {
                source.pending() to source.reachable()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.e(TAG, "очередь отправки не посчиталась", error)
                OutboxCount(scans = 0, products = 0) to false
            }
            when {
                count.isEmpty && reachable -> reply("Пока отправлять нечего. Заведёшь продукт со штрих-кодом — предложу.")
                !reachable -> reply("Не дозвонился до общей базы. Попробуй чуть позже.")
                else -> outboxItem.value = FeedItem.Outbox(count, sending = false, id = nextReplyId())
            }
        }
    }

    /** Сегодня по часам — не открытый день: ответ на предложение помнится по настоящей дате. */
    private fun dayNow(): Long = clock.todayIn(zone).toEpochDays()

    /** Последний пересчёт очереди: новый отменяет прошлый, ждущий ответа сервера. */
    private var outboxRefresh: Job? = null

    /** Идёт отправка по кнопке: второй тап и пересчёт очереди её не перебивают. */
    private var outboxSending = false

    /**
     * Тап по «Отправить»: та же отправка, что у воркеров, только с ответом в ленте.
     *
     * Пузырёк уходит в переписку сессии и остаётся там с погасшей кнопкой, ответ
     * встаёт под ним. Ключ тот же, так что на месте ничего не мигает.
     */
    fun onSendOutbox() {
        val source = outbox ?: return
        val current = outboxItem.value ?: return
        if (outboxSending) return
        outboxSending = true
        rememberOutboxAnswer(source)
        val sending = current.copy(sending = true)
        outboxItem.value = null
        sessionReplies.value += DayReply(today, sending, nowMillis())

        viewModelScope.launch {
            val result = try {
                source.send()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.e(TAG, "отправка не удалась", error)
                OutboxResult.Unreachable
            }
            sessionReplies.value = sessionReplies.value.map { reply ->
                if (reply.item == sending) reply.copy(item = sending.copy(sending = false, done = true)) else reply
            }
            reply(
                when {
                    // Фоновая отправка могла успеть раньше кнопки — это не ошибка.
                    result is OutboxResult.Sent && result.scans + result.products == 0 ->
                        "А они уже отправились, пока мы говорили."
                    result is OutboxResult.Sent ->
                        outboxThanks(result.scans, result.products)
                    source.retriesInBackground -> "Не дозвонился до общей базы. Отправлю сам, когда ответит."
                    else -> "Не дозвонился до общей базы. Спрошу ещё раз позже."
                }
            )
            outboxSending = false
            refreshOutbox()
        }
    }

    /**
     * «Не сейчас»: пузырёк остаётся в переписке с отмеченным ответом, а отказ запоминается —
     * те же продукты Яйцо больше не предлагает, спросит, когда появится новый.
     */
    fun onDeclineOutbox() {
        val source = outbox ?: return
        val current = outboxItem.value ?: return
        if (outboxSending) return
        outboxItem.value = null
        sessionReplies.value += DayReply(today, current.copy(declined = true), nowMillis())
        rememberOutboxAnswer(source)
        viewModelScope.launch {
            try {
                source.decline(current.count)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.e(TAG, "отказ от отправки не запомнился", error)
            }
        }
    }

    /** Ответили — до завтра Яйцо про отправку молчит. */
    private fun rememberOutboxAnswer(source: DiaryOutbox) {
        val day = dayNow()
        viewModelScope.launch {
            try {
                source.answered(day)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Log.e(TAG, "день ответа про отправку не запомнился", error)
            }
        }
    }

    /** Ответ про отправку — разговор о сегодняшнем, в сегодняшней переписке. */
    private fun reply(text: String) {
        val now = nowMillis()
        sessionReplies.value += DayReply(
            day = today,
            item = FeedItem.Reply(
                id = nextReplyId(),
                text = text,
                time = formatTime(now, zone),
            ),
            at = now,
        )
    }

    // --- Телефон рядом: предложение записи -----------------------------------------------

    /** Предложение соседа в переписке — с кнопками ответа, как вопрос персонажа. */
    private fun PeerOfferEntity.toFeedItem(): FeedItem.Offer {
        val local = Instant.fromEpochMilliseconds(createdAt).toLocalDateTime(zone)
        return FeedItem.Offer(
            id = id,
            fromName = fromName,
            food = displayName,
            grams = grams,
            time = formatTime(createdAt, zone),
            minute = local.hour * 60 + local.minute,
            at = createdAt,
            choice = choice,
        )
    }

    /**
     * Ответ на предложение соседа.
     *
     * Сначала ответ, потом запись: пока `answer` не сказал, что строка и правда
     * ждала, писать нечего. Ноль — ответ уже дан, и второй тап не должен положить
     * вторую запись.
     */
    fun onAnswerOffer(id: Long, yes: Boolean) {
        val dao = peerOffers ?: return
        val before = dayKcal()
        val today = !isPast
        viewModelScope.launch {
            val offer = dao.findById(id) ?: return@launch
            if (dao.answer(id, if (yes) Choice.YES else Choice.NO) == 0) return@launch
            replyToSenders()
            if (!yes) return@launch

            // Приём пищи — по своим часам: завтрак соседа и завтрак человека
            // приходятся на разное время, а поправить его можно и после.
            val meal = context().meal
            val now = entryTime(meal)
            // Своё блюдо соседа — блюдом и у человека; ссылку на продукт соседа не кладём: на этом телефоне она о другой еде.
            val parts = dishes?.let { offerParts(offer) }
            val dish = parts?.let { dishes?.adopt(offer.displayName, it, now) }
            val entryId = diary.addSnapshot(
                displayName = offer.displayName,
                nutriments = Nutriments(
                    kcal100 = offer.kcal100,
                    prot100 = offer.prot100,
                    fat100 = offer.fat100,
                    carb100 = offer.carb100,
                    fiber100 = offer.fiber100,
                ),
                grams = offer.grams,
                meal = meal,
                date = shownDate.toEpochDays(),
                source = EntrySource.SHARED,
                now = now,
                foodRef = dish?.let { FoodRef.User(it).serialize() },
            )
            if (parts != null) dishes?.fit(entryId, parts)
            reactToMeal(entryId, before, today, received = true)
        }
    }

    private val offerReplies = peers?.let { near -> peerOffers?.let { OfferReplies(it, near, clock) } }

    /** Сказать отправителям, записали их еду или нет. Новый ответ начинает поиск заново и забирает прошлые с собой. */
    private fun replyToSenders() {
        val replies = offerReplies ?: return
        replying?.cancel()
        replying = viewModelScope.launch { replies.deliver() }
    }

    private var replying: Job? = null

    // --- Страница дневника в браузере ------------------------------------------------------

    /** Просьба браузера в переписке — с кнопками ответа, как вопрос персонажа. */
    private fun WebClientEntity.toFeedItem(): FeedItem.Browser {
        val local = Instant.fromEpochMilliseconds(createdAt).toLocalDateTime(zone)
        return FeedItem.Browser(
            id = id,
            label = label,
            code = code,
            time = formatTime(createdAt, zone),
            minute = local.hour * 60 + local.minute,
            at = createdAt,
            choice = choice,
        )
    }

    /**
     * Пустить браузер или нет. Ответ — один раз: второй тап базе отвечать уже не на что,
     * и проверка — в запросе, а не только в погасших кнопках.
     */
    fun onAnswerBrowser(id: Long, yes: Boolean) {
        val dao = browsers?.requests ?: return
        viewModelScope.launch { dao.answer(id, if (yes) Choice.YES else Choice.NO) }
    }

    /** Корзинка у отвеченной просьбы браузера: из переписки, а доступ браузера — каким был. */
    fun onHideBrowser(id: Long) {
        val dao = browsers?.requests ?: return
        viewModelScope.launch { dao.hide(id, clock.now().toEpochMilliseconds()) }
    }

    /** Корзинка у отправленной еды: из переписки она уходит, у получателя остаётся. */
    fun onHideSent(id: Long) {
        val dao = sentOffers ?: return
        viewModelScope.launch { dao.hide(id, clock.now().toEpochMilliseconds()) }
    }

    /** Корзинка у отвеченного предложения соседа. */
    fun onHideOffer(id: Long) {
        val dao = peerOffers ?: return
        viewModelScope.launch { dao.hide(id, clock.now().toEpochMilliseconds()) }
    }

    /**
     * Человек спросил адрес страницы — Зёрнышко называет его в ленте. Адреса нет —
     * телефон не в Wi-Fi, и Зёрнышко говорит, что сделать, а не «не нашлось».
     */
    /** Тап по чипсу-команде над строкой: адрес страницы, шаги, дорожка. */
    fun onCommand(row: ComposerRow) {
        when (row) {
            ComposerRow.Page -> onPickPage()
            ComposerRow.Steps -> onPickSteps()
            is ComposerRow.Treadmill -> onPickTreadmill()
            ComposerRow.Send -> onPickSend()
            else -> Unit
        }
    }

    /** Тап по чипсу «шаги» — то же, что слово и ✓: телефон спросит разрешение на шагомер. */
    fun onPickSteps() {
        input.value = ""
        answer.value = null
        stepsAsks.trySend(Unit)
    }

    /** Тап по чипсу «дорожка» — то же, что слово и ✓: системный выбор дорожки. */
    fun onPickTreadmill() {
        if (treadmill == null) return
        requestTreadmill()
    }

    private fun requestTreadmill() {
        input.value = ""
        answer.value = null
        askTreadmill()
    }

    /** Тап по чипсу страницы — то же, что «адрес» и ✓: Зёрнышко называет адрес. */
    fun onPickPage() {
        if (peers != null) tellPageAddress(pageAddress.value)
    }

    private fun tellPageAddress(address: String?) {
        input.value = ""
        answer.value = null
        // Без домашней сети адрес бесполезен — страница не откроется: сперва окно разрешения, адрес — после.
        if (address != null && !refreshNetwork()) {
            askNetwork(NetworkFor.PAGE)
            return
        }
        viewModelScope.launch {
            if (address != null) brain.answerWebAddress(address, clock.now()) else brain.answerNoWifi(clock.now())
        }
    }

    /** Зачем просили домашнюю сеть: после окна разрешения продолжается это. */
    private enum class NetworkFor { PAGE, PEERS, SHARE_HOW }

    private var networkFor: NetworkFor? = null

    /**
     * Просьбы показать окно разрешения на домашнюю сеть: на адрес страницы, «да» на её предложение,
     * «поделиться» и «Расскажи» про него. Окно — дело платформы, поэтому событием; ответ — [onLocalNetworkResult].
     */
    private val localNetworkAsks = Channel<Unit>(Channel.BUFFERED)
    val localNetworkRequests: Flow<Unit> = localNetworkAsks.receiveAsFlow()

    private fun askNetwork(purpose: NetworkFor) {
        networkFor = purpose
        localNetworkAsks.trySend(Unit)
    }

    /** Перечитать, можно ли в домашнюю сеть. Разрешили — соседей начинают искать (см. [NearbyPeers.networkAllowed]). */
    private fun refreshNetwork(): Boolean = peers?.networkAllowed() ?: true

    /**
     * «Расскажи» или «Не сейчас» про «поделиться». Разрешения искать тех, кто рядом, ещё нет — сначала его окно:
     * без него и этот телефон никому не виден. Рассказывают в любом случае: ссылка работает и так.
     */
    fun onAnswerShare(yes: Boolean) {
        viewModelScope.launch {
            if (!brain.answerShare(yes, clock.now()) || !yes) return@launch
            if (refreshNetwork()) brain.tellShareHow(clock.now()) else askNetwork(NetworkFor.SHARE_HOW)
        }
    }

    /**
     * Окно разрешения на домашнюю сеть закрыто. Разрешили — продолжается то, ради чего спрашивали
     * (адрес страницы называет Зёрнышко); отказали — страницы не будет, и Зёрнышко говорит, где включить,
     * а «поделиться» продолжается: ссылке разрешение не нужно. Android второй раз окна не показывает,
     * поэтому путь в настройки — в каждой реплике.
     */
    fun onLocalNetworkResult(granted: Boolean) {
        val purpose = networkFor ?: return
        networkFor = null
        val allowed = refreshNetwork() || granted
        viewModelScope.launch {
            when (purpose) {
                NetworkFor.PAGE -> {
                    val address = pageAddress.value
                    when {
                        !allowed -> brain.answerNoLocalNetwork(clock.now())
                        address != null -> brain.answerWebAddress(address, clock.now())
                        else -> brain.answerNoWifi(clock.now())
                    }
                }
                NetworkFor.PEERS -> {
                    sharing.value = true
                    if (!allowed) brain.answerNoNearby(clock.now())
                }
                NetworkFor.SHARE_HOW -> brain.tellShareHow(clock.now())
            }
        }
    }

    /**
     * «Поделиться» в конце ряда подсказок: ряд становится «кому», и только теперь ищут соседей.
     * Без разрешения на домашнюю сеть сначала спрашивают его: ответ откроет ряд сам.
     */
    fun onShare() {
        if (peers == null) return
        if (!refreshNetwork()) {
            askNetwork(NetworkFor.PEERS)
            return
        }
        sharing.value = true
    }

    /** Передумал: ряд снова с едой, поиск гаснет. */
    fun onCancelShare() {
        sharing.value = false
    }

    /**
     * Выбрал соседа: набранное уходит ему вместо ✓, себе не записывается — отправить не значит съесть.
     * Отправлять было нечего — не уходит ничего.
     */
    fun onShareTo(id: String) {
        val person = shareShown?.people?.find { it.id == id } ?: return
        shareTo(ShareTarget.Person(person))
    }

    /** «ссылкой» в ряду «кому»: набранное уходит через системное «Поделиться» — тем, кто не рядом. */
    fun onShareByLink() {
        shareTo(ShareTarget.Link)
    }

    private fun shareTo(target: ShareTarget) {
        sharing.value = false
        sendingTo.value = target
        if (!onSubmit()) sendingTo.value = null
    }

    /**
     * Еда уходит выбранному вместо записи себе — вся фраза разом.
     *
     * @return `true` — ушла, записывать себе нечего; `false` — никого не выбрали
     */
    private fun sendAway(foods: List<Pair<FoodCandidate, Int>>): Boolean {
        val target = sendingTo.value ?: return false
        val dao = sentOffers ?: return false
        // Снимается сразу: следующая еда снова пишется себе, хоть отправка ещё идёт.
        sendingTo.value = null
        viewModelScope.launch {
            val packets = foods.map { (food, grams) ->
                OfferPacket(
                    from = brain.profileNow().name.orEmpty(),
                    food = food.displayName,
                    grams = grams,
                    nutriments = food.nutriments,
                    parts = dishes?.partsFor(food.ref, grams),
                )
            }
            val person = (target as? ShareTarget.Person)?.person
            val now = clock.now()
            val sent = packets.map { it.toSent(newKey(), person?.name, now.toEpochMilliseconds(), today) }
            if (person == null) {
                brain.markShared(now)
                sent.forEach { dao.insert(it) }
                shareTextOut.send(packets.joinToString("\n\n") { "${it.food}, ${it.grams} г\n${offerLink(it)}" })
            } else {
                // Отметка — раньше карточки: иначе она на миг встала бы словами «не дошло».
                sendingNow.update { it + sent.map(SentOfferEntity::replyKey) }
                sent.map { it.copy(id = dao.insert(it)) }.forEach { deliver(it, person) }
            }
        }
        return true
    }

    /** Номер отправки: по нему возвращается ответ. Случайный — чужую не назовёшь наугад. */
    private fun newKey(): String = Random.nextLong().toULong().toString(16) + Random.nextLong().toULong().toString(16)

    /** @param person кому; `null` — найти по имени: «Ещё раз» нажимают, когда прошлый поиск уже забыт */
    private suspend fun deliver(offer: SentOfferEntity, person: NearbyPerson?) {
        sendingNow.update { it + offer.replyKey }
        try {
            val near = peers ?: return
            val to = person ?: withTimeoutOrNull(AGAIN_LOOK) {
                near.look().mapNotNull { around -> around.find { it.name == offer.toName } }.first()
            } ?: return
            if (near.send(to.id, offer.toPacket(from = brain.profileNow().name.orEmpty()))) {
                sentOffers?.markDelivered(offer.id)
                brain.markShared(clock.now())
            }
        } finally {
            sendingNow.update { it - offer.replyKey }
        }
    }

    /** «Ещё раз» у недошедшей еды. Та же отправка, с тем же номером: дошла в прошлый раз — второй не будет. */
    fun onSendAgain(id: Long) {
        viewModelScope.launch {
            val offer = sentOffers?.findById(id) ?: return@launch
            if (offer.delivered || offer.toName == null || offer.replyKey in sendingNow.value) return@launch
            deliver(offer, person = null)
        }
    }

    private fun SentOfferEntity.toFeedItem(sending: Boolean, isToday: Boolean): FeedItem.Sent {
        val local = Instant.fromEpochMilliseconds(createdAt).toLocalDateTime(zone)
        return FeedItem.Sent(
            id = id,
            text = sentFood(displayName, grams, toName),
            state = sentState(this, sending, isToday),
            time = formatTime(createdAt, zone),
            minute = local.hour * 60 + local.minute,
            at = createdAt,
        )
    }

    private val shareTextOut = Channel<String>(Channel.BUFFERED)

    /** Текст для системного «Поделиться»: еда ссылкой. Показывает платформа — см. [ShareText]. */
    val shareTexts: Flow<String> = shareTextOut.receiveAsFlow()

    /**
     * Открыли ссылку с едой: предложение встаёт в сегодняшнюю ленту, как от соседа, и ждёт ответа.
     * Та же ссылка второй раз — второго предложения нет: ссылку в чате открывают и повторно.
     */
    fun onOpenLink(url: String) {
        val packet = parseOfferLink(url) ?: return
        val dao = peerOffers ?: return
        viewModelScope.launch {
            // Telegram открывает ссылку двумя запусками разом: проверка и запись — под одним замком.
            openingLink.withLock {
                val day = clock.todayIn(zone).toEpochDays()
                if (dao.countSame(day, packet.from, packet.food, packet.grams) > 0) return@withLock
                dao.insert(packet.toOffer(now = clock.now().toEpochMilliseconds(), day = day))
            }
        }
    }

    private val openingLink = Mutex()

    /**
     * Об этом приёме сегодня уже писали первыми — из шторки: «Обед был?» вслед за ним не звучит, а варианты еды
     * встают под то сообщение.
     */
    private fun askedAbout(gap: MealGap, said: List<MascotMessageEntity>): MascotMessageEntity? = said.lastOrNull {
        it.topic == Topic.MISSED_MEAL.name && it.hiddenAt == null &&
            Instant.fromEpochMilliseconds(it.createdAt).toLocalDateTime(zone).hour >= gap.typicalHour
    }

    // --- Персонажи: имя и разрешение писать ---------------------------------------------

    /** Сообщение персонажа в переписке: вопрос — с кнопками ответа, остальное — словами. */
    /** @param address адрес страницы сейчас: делятся живым адресом, а не тем, что был в тексте */
    private fun MascotMessageEntity.toFeedItem(address: String?): FeedItem.Message {
        val local = Instant.fromEpochMilliseconds(createdAt).toLocalDateTime(zone)
        val minute = local.hour * 60 + local.minute
        val time = formatTime(createdAt, zone)
        val asked = question
        return if (asked != null) {
            FeedItem.Ask(id, asked, text, time, minute, at = createdAt, choice = choice)
        } else {
            FeedItem.Said(
                id,
                mascot,
                text,
                time,
                minute,
                at = createdAt,
                share = address?.takeIf { topic == Topic.WEB_ADDRESS.name },
                hidable = topic != Topic.WEB_ADDRESS.name,
            )
        }
    }

    /**
     * Просьбы спросить разрешение у телефона.
     *
     * Событием, а не колбэком в конструктор: спрашивает экран, а экранная модель
     * переживает его пересоздание и держать его не должна. Ответ — [onNotificationsResult].
     */
    private val notificationAsks = Channel<Unit>(Channel.BUFFERED)
    val notificationRequests: Flow<Unit> = notificationAsks.receiveAsFlow()

    fun onAskName() {
        overlay.value = Overlay.Name
    }

    /** Имя названо, или `null` — «Не скажу». Второй раз не спрашивают ни в том, ни в другом случае. */
    fun onAnswerName(name: String?) {
        if (overlay.value == Overlay.Name) overlay.value = Overlay.None
        viewModelScope.launch { brain.answerName(name?.let(::cleanName), clock.now()) }
    }

    /**
     * «Пишите» или «Не надо». На «Пишите» сначала спрашивается телефон — один раз:
     * на отвеченный вопрос второй ответ не принимается, и повторный тап ничего не запускает.
     */
    fun onAnswerWrite(allow: Boolean) {
        viewModelScope.launch {
            if (brain.answerWrite(allow, clock.now()) && allow) notificationAsks.send(Unit)
        }
    }

    fun onNotificationsResult(granted: Boolean) {
        viewModelScope.launch { brain.notificationsResult(granted, clock.now()) }
    }

    /**
     * Просьбы подключить беговую дорожку: «+ дорожка» в шите шагов и слово «дорожка». Выбирает её
     * телефон — системным окном, — поэтому событием, как разрешение на уведомления. Ответ — [onTreadmillResult].
     */
    private val treadmillAsks = Channel<Unit>(Channel.BUFFERED)
    val treadmillRequests: Flow<Unit> = treadmillAsks.receiveAsFlow()

    /** Какая дорожка была выбрана, когда попросили выбрать: другая после выбора — значит, дорожку сменили. */
    private var treadmillBefore: String? = null

    /** Строка дорожки в шите шагов: телефон умеет дорожки. */
    val treadmillAvailable: Boolean get() = treadmill != null

    /** Имя выбранной дорожки; `null` — не выбрана. */
    val treadmillChosen: StateFlow<String?> = treadmill?.chosen ?: MutableStateFlow(null)

    /** Выбрать дорожку системным окном; прежнюю платформа забудет, когда выберут новую. */
    private fun askTreadmill() {
        treadmillBefore = treadmill?.chosen?.value
        treadmillAsks.trySend(Unit)
    }

    /**
     * «+ дорожка» или «Сменить дорожку» в шите шагов: шит закрывается, дальше системное окно, а ответ
     * Зёрнышка — в ленте. Прежняя дорожка забывается, когда выберут новую.
     */
    fun onChooseTreadmill() {
        if (treadmill == null) return
        overlay.value = Overlay.None
        askTreadmill()
    }

    /** «Забыть»: дорожка больше не подключается, Зёрнышко называет её. Уже забытую второй раз не забывают. */
    fun onForgetTreadmill() {
        val pairing = treadmill ?: return
        val name = pairing.chosen.value ?: return
        overlay.value = Overlay.None
        pairing.forget()
        viewModelScope.launch { brain.answerTreadmillForgot(name, clock.now()) }
    }

    /** Просьбы дать читать шагомер телефона: на «Считай» Зёрнышку и на слово «шаги». Ответ — [onStepsResult]. */
    private val stepsAsks = Channel<Unit>(Channel.BUFFERED)
    val stepsRequests: Flow<Unit> = stepsAsks.receiveAsFlow()

    /** Пользуются ли страницей: браузер пущен — или сегодня уже просился. */
    private suspend fun webUsed(): Boolean = browsers?.requests?.used(today) ?: false

    /** «Да» на предложение дневника с компьютера — инструкция с адресом; второй тап ничего не запускает. */
    fun onAnswerWeb(yes: Boolean) {
        val address = pageAddress.value
        val network = refreshNetwork()
        viewModelScope.launch {
            // Без домашней сети — сперва окно разрешения, адрес назовут после него.
            if (brain.answerWeb(yes, address, clock.now(), network) && yes && address != null && !network) askNetwork(NetworkFor.PAGE)
        }
    }

    fun onAnswerRepeat(yes: Boolean) {
        val before = dayKcal()
        val today = !isPast
        viewModelScope.launch {
            val repeat = brain.answerRepeat(yes, clock.now()) ?: return@launch
            val last = diary.repeatYesterday(repeat.meal, repeat.day, nowMillis()) ?: return@launch
            reactToMeal(last, before, today)
        }
    }

    /** «Считай» или «Не надо» про шаги телефона; повторный тап ничего не запускает. */
    fun onAnswerSteps(yes: Boolean) {
        viewModelScope.launch {
            if (brain.answerSteps(yes, clock.now()) && yes) stepsAsks.send(Unit)
        }
    }

    /** Телефон дал читать шаги — или нет. */
    fun onStepsResult(granted: Boolean) {
        // Разрешили — шагомер перечитывается сразу, а не со следующим ежеминутным опросом.
        if (granted) stepsGranted.update { it + 1 }
        viewModelScope.launch { brain.stepsResult(granted, clock.now()) }
    }

    /** Корзинка у сообщения персонажа: из переписки — в приложении и на странице, — но не из памяти. */
    fun onHideMessage(id: Long) {
        viewModelScope.launch { brain.hide(id, clock.now()) }
    }

    /** Телефон выбрал дорожку и получил Bluetooth — или нет. Выбранную Зёрнышко называет по имени. */
    fun onTreadmillResult(connected: Boolean) {
        val chosen = if (connected) treadmill?.chosen?.value ?: TREADMILL_UNNAMED else null
        val before = treadmillBefore
        treadmillBefore = null
        viewModelScope.launch { brain.treadmillResult(chosen, clock.now(), before) }
    }

    /** Пол из помощника цели: с ним персонажи говорят «ты ел» и «ты ела» правильно. */
    fun onSex(sex: Sex) {
        viewModelScope.launch { brain.setSex(sex) }
    }

    /** Рост из помощника цели — запоминается вместе с сохранённой целью, как пол. */
    fun onHeight(heightCm: Int) {
        viewModelScope.launch { brain.setHeight(heightCm) }
    }

    /** Тап по плашке шагов: шит с целью шагов и ростом — с тем, что уже задано. */
    fun onOpenSteps() {
        viewModelScope.launch {
            val profile = brain.profileNow()
            overlay.value = Overlay.Steps(goal = profile.stepsGoalOrDefault, heightCm = profile.heightCm, treadmill = treadmillSeen.first())
        }
    }

    /** @param heightCm рост; `null` — не назвали, остаётся прежний */
    fun onSetSteps(goal: Int, heightCm: Int?) {
        overlay.value = Overlay.None
        viewModelScope.launch { brain.setSteps(goal, heightCm) }
    }

    /** @param fiber своя цель клетчатки, граммы; `null` — считать по калориям */
    fun onSetGoal(kcal: Int, prot: Int, fat: Int, carb: Int, fiber: Int?) {
        overlay.value = Overlay.None
        viewModelScope.launch {
            // Цель версионируется датой, а не перезаписывается: смена цели сегодня
            // не должна задним числом переписать прогресс прошлых дней.
            diary.setGoal(DailyGoalEntity(today, kcal, prot, fat, carb, fiber))
        }
    }

    /**
     * Вес из строки ввода — единственная точка ввода веса на экране.
     *
     * Отдельного диалога больше нет, и это не упрощение ради упрощения: поле,
     * в котором человек и так пишет «овсянка 200», прекрасно принимает «вес 82,4»,
     * а кнопка в шапке существовала только затем, чтобы открыть форму с одним полем.
     */
    fun onLogWeight() {
        val grams = parseWeight(input.value) ?: return
        input.value = ""
        answer.value = null

        // Вес пишется в открытый день: «вчера утром было 82,4» — обычное дело.
        val day = shownDay
        viewModelScope.launch {
            val now = nowMillis()
            personal.logWeight(day, grams, now)
            sessionReplies.value += DayReply(
                day = day,
                item = FeedItem.WeightLogged(
                    id = nextReplyId(),
                    grams = grams,
                    time = formatTime(now, zone),
                ),
                at = now,
            )
            recompute(shownEntries)
        }
    }

    /**
     * Ответ на «Обед был?» — тап по чипсу: еда ложится в тот приём, о котором спрашивали.
     *
     * Вопрос не пропадает: остаётся в переписке с отмеченным выбором и погасшими чипсами.
     * Повторный тап по отвеченному ничего не записывает.
     */
    fun onPickGap(item: FeedItem.Gap, candidate: FoodCandidate) {
        val day = today
        val answered = sessionReplies.value.any { reply ->
            reply.day == day && (reply.item as? FeedItem.Gap)?.gap?.meal == item.gap.meal
        }
        if (item.picked != null || answered) return
        sessionReplies.value += DayReply(day, item.copy(picked = candidate), nowMillis())
        onPickPrediction(candidate, item.gap.meal)
    }

    /** Вариант добора целиком — в дневник. Из отказанной подсказки — ничего: её кнопки погасли. */
    fun onPickPlan(item: FeedItem.Remaining, option: PlanOption) {
        if (item.declined) return
        option.items.forEach { onPickPrediction(it) }
    }

    /**
     * «Не предлагай» подсказке остатка: месяц она молчит. Пузырёк не пропадает — лента переписка, —
     * ответ остаётся в нём, а убирает его только корзинка. Повторный тап ничего не делает.
     */
    fun onDeclinePlan(item: FeedItem.Remaining) {
        val day = today
        if (item.declined || sessionReplies.value.any { it.day == day && it.item is FeedItem.Remaining }) return
        sessionReplies.value += DayReply(day, item.copy(declined = true), nowMillis())
        say(Speech(speakerOf(item) ?: Mascot.GRAIN, "Понял, месяц не подсказываю."))
        viewModelScope.launch {
            personal.declinePlan(day)
            recompute(shownEntries)
        }
    }

    fun onDismissMealGap(meal: MealType) {
        viewModelScope.launch {
            personal.dismissMealGap(today, meal)
            recompute(shownEntries)
        }
    }

    /**
     * Контекст моделей: открытый день, приём и час.
     *
     * У прошлого дня час — не «сейчас», а время выбранного приёма: подсказки
     * к вчерашнему ужину должны быть ужинными, а не утренними.
     */
    private fun context(prevRefKey: String? = null): PersonalContext {
        val meal = mealForNow()
        return PersonalContext(
            dateEpochDay = shownDay,
            hourOfDay = if (isPast) PAST_MEAL_HOURS.getValue(meal) else hourNow(),
            meal = meal,
            prevRefKey = prevRefKey,
        )
    }

    /** Когда записана еда: сегодня — сейчас, в прошлом дне — время его приёма. */
    private fun entryTime(meal: MealType): Long =
        if (isPast) pastEntryTime(shownDate, meal, shownEntries, zone) else nowMillis()

    /**
     * Приём пищи по времени суток и по тому, что уже записано.
     *
     * Правило целиком живёт в [mealForHour]. Сегодня приём в ленте не подписан — пузырьки собраны
     * по паузам, — но им живут подсказки, «как вчера» и напоминания.
     */
    private fun mealForNow(): MealType =
        if (isPast) {
            // У прошлого дня нет «сейчас»: приём выбирает человек, а по умолчанию —
            // первый незаписанный, за ним в прошлый день обычно и возвращаются.
            pickedMeal.value ?: defaultPastMeal(shownEntries)
        } else {
            mealForHour(
                hour = hourNow(),
                lastEntry = shownEntries.lastOrNull(),
                nowMillis = nowMillis(),
            )
        }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 250L
        const val OUTBOX_SETTLE_MS = 3_000L

        /** С этого часа Яйцо предлагает отправить накопленное за день. */
        const val OUTBOX_EVENING_HOUR = 19
        const val TAG = "DiaryViewModel"

        /** Модель промолчала или упала — ответ всё равно должен быть, иначе многоточие висит вечно. */
        const val NO_ANSWER = "Не получилось ответить: нейросеть занята или ещё скачивается. Спроси через минуту."
    }
}

/**
 * Вес, дописанный к названию — отсканированному или выбранному первым тапом.
 *
 * Число в конце строки — не догадка: его набрал человек, поэтому оно помечается
 * как названное им, и память порций его запомнит. Не дописал — вес подставлен
 * нами, запоминать нечего.
 *
 * Процент в конце («Творог 5%») весом не считается: единицы там нет, а само
 * число часть названия.
 */
private fun ResolvedItem.withTypedGrams(input: String): ResolvedItem {
    val grams = gramsTypedAfter(sourceText, input) ?: return this
    return copy(grams = grams, gramsGuessed = false, portionUnit = Units.PORTION, portionCount = 1.0)
}

/**
 * Вес единицы, названный человеком. Вес, который подставили мы сами, наблюдением
 * не является: запомнив его, модель выучила бы собственную догадку.
 */
private fun ResolvedItem.namedPortion(): PortionObservation? {
    val ref = candidate?.ref ?: return null
    val unit = portionUnit?.takeUnless { gramsGuessed } ?: return null
    return PortionObservation(ref, unit, gramsPerUnit)
}

/**
 * «сколько я съел вчера?» — вопрос к дневнику, а не блюдо.
 *
 * Признак один — знак вопроса в конце. Угадывать вопрос по словам «сколько»
 * и «что» нельзя: «что-то сладкое» — тоже еда.
 */
internal fun isQuestion(text: String): Boolean = text.trim().let { it.length > 1 && it.endsWith('?') }

/** Последний съеденный продукт — вход модели переходов. */
private fun List<DiaryEntryEntity>.lastRefKey(): String? =
    lastOrNull()?.foodRef?.let(::parseFoodRef)?.serialize()

/**
 * «вес 82,4», «вес 82.4», «82.4 кг» — взвешивание, а не еда.
 *
 * Разбирается до поиска, потому что иначе «82.4 кг» уходит в резолвер как блюдо
 * весом 82 килограмма. Границы обязательны: без них опечатка в весе пишет
 * в историю величину, которую фильтр Калмана будет расхлёбывать неделю.
 *
 * @return вес в граммах или `null`, если это не вес
 */
internal fun parseWeight(text: String): Int? {
    val match = WEIGHT_PATTERN.matchEntire(text.trim()) ?: return null
    val number = match.groupValues.drop(1).firstOrNull(String::isNotEmpty) ?: return null
    val kg = number.replace(',', '.').toDoubleOrNull() ?: return null
    val grams = (kg * 1000).roundToInt()
    return grams.takeIf { it in MIN_WEIGHT_G..MAX_WEIGHT_G }
}

private val WEIGHT_PATTERN = Regex(
    """(?:вес\s+(\d{1,3}(?:[.,]\d{1,2})?)|(\d{1,3}(?:[.,]\d{1,2})?)\s*кг)""",
    RegexOption.IGNORE_CASE,
)

/** Ниже — не человек, выше — не человек. Обе границы существуют только против опечаток. */
private const val MIN_WEIGHT_G = 20_000
private const val MAX_WEIGHT_G = 400_000


/** Имя выбранной дорожки, если платформа его не знает: оно встаёт в реплику Зёрнышка. */
private const val TREADMILL_UNNAMED = "дорожку"

/** В строке стоит ровно название подсказки: такую не вписывают в строку, а записывают — и её граммы видны на чипсе. */
internal fun ResolvedItem.namedBy(line: String): Boolean =
    candidate?.displayName?.let { lineIsName(it, line) } == true
