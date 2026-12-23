package n7.kcalai.feature.diary

import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.mascot.MascotEvent
import n7.kcalai.mascot.MascotQuestion
import n7.kcalai.feature.scanner.LabelDebugDialog
import n7.kcalai.feature.scanner.ScanStep
import n7.kcalai.feature.scanner.ScannerDialog
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.MealType
import n7.kcalai.personal.PlanOption
import n7.kcalai.resolver.ResolvedItem
import n7.kcalai.ui.Crumbling
import n7.kcalai.ui.KcalTheme
import n7.kcalai.ui.physicalKeyboardConnected
import n7.kcalai.ui.popIn

/**
 * @param labelDebug долгое нажатие на камеру открывает отладку разбора этикетки,
 *        а над камерой стоит счётчик кадров. Только в отладочной сборке: человеку
 *        из магазина приложений экран с моноширинными строками разбора, кнопка
 *        «В лог» и «кадр 48 · 542 мс» ни к чему, а долгое нажатие на кнопку —
 *        обычный способ узнать, что она делает.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun DiaryRoute(viewModel: DiaryViewModel, labelDebug: Boolean = false) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Рост из профиля: помощник цели подставляет его сам.
    val height by viewModel.heightCm.collectAsStateWithLifecycle()
    // Выбранная беговая дорожка — по имени в шите шагов.
    val treadmillChosen by viewModel.treadmillChosen.collectAsStateWithLifecycle()
    // Блюда — плашками под плёнкой; с раскрываемого плёнка снимается на глазах.
    val dishes by viewModel.dishIds.collectAsStateWithLifecycle()
    val opened by viewModel.opened.collectAsStateWithLifecycle()

    // Еда ссылкой — через системное «Поделиться»: окно показывает платформа.
    val shareText = LocalShareText.current
    LaunchedEffect(Unit) { viewModel.shareTexts.collect(shareText::share) }

    // Экран мог пролежать в фоне через полночь — дата пересматривается на каждом возврате.
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }

    // Из прошлого дня «назад» ведёт к сегодня, а не прочь из приложения:
    // открыть вчера и выйти одним жестом — не то, чего человек ждёт.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = state.pastMeal != null,
        onBackCompleted = { viewModel.onSelectDay(state.today.toEpochDays()) },
    )

    // Открыт шит — дневник за ним уходит в расфокус: внимание на шите, а не на ленте под затемнением.
    // Гаснет, как только шит поехал вниз: закрытие он сообщает, лишь доехав.
    var sheetLeaving by remember { mutableStateOf(false) }
    val onSheetLeaving = remember { { leaving: Boolean -> sheetLeaving = leaving } }
    val behindSheet = if (state.overlay != Overlay.None && !sheetLeaving) SHEET_BLUR else 0.dp

    // Раскладка — от ширины окна: раскрытый складной или планшет получают сводку панелью слева
    // и переписку читаемой ширины справа, см. [diaryLayout].
    Box(Modifier.fillMaxSize().blur(behindSheet).background(KcalTheme.colors.bg), contentAlignment = Alignment.TopCenter) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        DiaryScreen(
            state = state,
            layout = diaryLayout(maxWidth),
            onSelectDay = viewModel::onSelectDay,
            onPickMeal = viewModel::onPickMeal,
            onInputChange = viewModel::onInputChange,
            onPick = { item -> viewModel.onPick(item) },
            onPickScanned = viewModel::onPickScanned,
            onPickCandidate = { candidate -> viewModel.onChoosePrediction(candidate) },
            onPickGap = viewModel::onPickGap,
            onPickPlan = viewModel::onPickPlan,
            onDeclinePlan = viewModel::onDeclinePlan,
            onDismissGap = viewModel::onDismissMealGap,
            onSendOutbox = viewModel::onSendOutbox,
            onDeclineOutbox = viewModel::onDeclineOutbox,
            onAskAssistant = viewModel::onAskAssistant,
            onAddProduct = viewModel::onAddProduct,
            onEditEntry = viewModel::onEditEntry,
            onNameDish = viewModel::onNameDish,
            dishes = dishes,
            opened = opened,
            onDishTap = viewModel::onDishTap,
            onEditPart = viewModel::onEditPart,
            onTogglePart = viewModel::onTogglePart,
            onUndoDelete = viewModel::onUndoDelete,
            onHideReply = viewModel::onHideReply,
            onLogWeight = viewModel::onLogWeight,
            onCommand = viewModel::onCommand,
            onSubmit = viewModel::onSubmit,
            onOpenGoal = viewModel::onOpenGoal,
            onOpenSteps = viewModel::onOpenSteps,
            onFiberTap = viewModel::onFiberTapped,
            onOpenScan = viewModel::onOpenScan,
            inputFocus = viewModel.inputFocus,
            onOpenLabelDebug = if (labelDebug) viewModel::onOpenLabelDebug else null,
            onMascotEvent = viewModel::onMascotEvent,
            onAnswerAsk = { question, yes ->
                when (question) {
                    MascotQuestion.NAME -> if (yes) viewModel.onAskName() else viewModel.onAnswerName(null)
                    MascotQuestion.WRITE -> viewModel.onAnswerWrite(yes)
                    MascotQuestion.STEPS -> viewModel.onAnswerSteps(yes)
                    MascotQuestion.REPEAT -> viewModel.onAnswerRepeat(yes)
                    MascotQuestion.WEB -> viewModel.onAnswerWeb(yes)
                    MascotQuestion.SHARE -> viewModel.onAnswerShare(yes)
                    MascotQuestion.YESTERDAY -> viewModel.onAnswerYesterday(yes)
                    MascotQuestion.WEIGHT -> viewModel.onAnswerWeight(yes)
                    MascotQuestion.DISH -> viewModel.onAnswerDish(yes)
                    MascotQuestion.WIDGET, MascotQuestion.WIDGET_TRIO -> viewModel.onAnswerWidget(yes)
                }
            },
            onAnswerOffer = viewModel::onAnswerOffer,
            onAnswerBrowser = viewModel::onAnswerBrowser,
            onShare = viewModel::onShare,
            onCancelShare = viewModel::onCancelShare,
            onShareTo = viewModel::onShareTo,
            onShareByLink = viewModel::onShareByLink,
            onHideMessage = viewModel::onHideMessage,
            onHideOffer = viewModel::onHideOffer,
            onHideSent = viewModel::onHideSent,
            onSendAgain = viewModel::onSendAgain,
            onHideBrowser = viewModel::onHideBrowser,
        )
    }
    }

    // Пущенный браузер на связи — экрану гаснуть нельзя: страница живёт, пока открыт дневник.
    val screen = LocalScreenAwake.current
    DisposableEffect(state.keepScreenOn) {
        screen.keep(state.keepScreenOn)
        onDispose { screen.keep(false) }
    }

    CompositionLocalProvider(LocalSheetLeaving provides onSheetLeaving) {
        when (val overlay = state.overlay) {
            Overlay.None -> Unit

            // Цель правится всегда с сегодня, даже если открыт прошлый день:
            // переписать задним числом прошлую цель нельзя по замыслу.
            is Overlay.Goal -> GoalSheet(
                goal = state.todayGoal,
                tdee = state.tdee,
                lastWeightGrams = state.lastWeightGrams,
                onConfirm = viewModel::onSetGoal,
                onDismiss = viewModel::onDismissOverlay,
                onSex = viewModel::onSex,
                heightCm = height,
                onHeight = viewModel::onHeight,
            )

            is Overlay.EditEntry -> EntrySheet(
                entry = overlay.entry,
                pickMeal = overlay.pickMeal,
                dish = overlay.dish,
                onSaveDish = { name, grams -> viewModel.onSaveDishParts(overlay.entry, name, grams) },
                onSave = { grams, meal, name -> viewModel.onSaveEntry(overlay.entry, grams, meal, name) },
                onSaveProduct = { name, per100, shortName -> viewModel.onCorrectProduct(overlay.entry, name, per100, shortName) },
                onDelete = { viewModel.onDeleteEntry(overlay.entry) },
                onDismiss = viewModel::onDismissOverlay,
                fiberHint = viewModel::fiberHint,
            )

            // Одно окно на все шаги — от кода до карточки: оно не закрывается между
            // ними, и камера не перезапускается. Шаг меняет экранная модель.
            is Overlay.Scan -> ScannerDialog(
                step = overlay.step,
                onScanned = viewModel::onScanned,
                onNoBarcode = viewModel::onNoBarcode,
                onSave = viewModel::onSaveNewProduct,
                findByName = viewModel::matchLabelName,
                onPickMatch = viewModel::onPickLabelMatch,
                onDismiss = viewModel::onDismissOverlay,
                // Счётчик кадров — инструмент разработчика, как и отладка разбора.
                frameStats = labelDebug,
            )

            // Свой продукт из ненайденного слова. Камера — только ради штрих-кода и только
            // по кнопке: пойманный код встаёт в форму, «Нет штрих-кода» возвращает к ней.
            is Overlay.AddProduct -> if (overlay.scanning) {
                ScannerDialog(
                    step = ScanStep.Barcode,
                    onScanned = viewModel::onProductCode,
                    onNoBarcode = viewModel::onCancelProductCode,
                    onSave = { _, _, _, _ -> },
                    findByName = { null },
                    onPickMatch = {},
                    onDismiss = viewModel::onCancelProductCode,
                )
            } else {
                NewProductSheet(
                    form = overlay.form,
                    onChange = viewModel::onProductForm,
                    onScanCode = viewModel::onScanProductCode,
                    onSave = viewModel::onSaveAddedProduct,
                    onDismiss = viewModel::onDismissOverlay,
                    fiberHint = viewModel::fiberHint,
                )
            }

            Overlay.LabelDebug -> LabelDebugDialog(
                onRead = viewModel::onLabelDebugRead,
                onDismiss = viewModel::onDismissOverlay,
            )

            is Overlay.EditPart -> PartSheet(
                entry = overlay.entry,
                part = overlay.part,
                removable = overlay.removable,
                onSave = { grams -> viewModel.onSavePart(overlay.entry, overlay.index, grams) },
                onDismiss = viewModel::onDismissOverlay,
            )

            is Overlay.NameDish -> NameDishSheet(
                entries = overlay.entries,
                onSave = { name -> viewModel.onSaveDish(overlay.entries, name) },
                onDismiss = viewModel::onDismissOverlay,
            )

            Overlay.Name -> NameSheet(
                onConfirm = viewModel::onAnswerName,
                onDismiss = viewModel::onDismissOverlay,
            )

            is Overlay.Steps -> StepsSheet(
                goal = overlay.goal,
                heightCm = overlay.heightCm,
                treadmill = overlay.treadmill,
                onConfirm = viewModel::onSetSteps,
                onDismiss = viewModel::onDismissOverlay,
                pairing = if (viewModel.treadmillAvailable) {
                    TreadmillActions(
                        chosen = treadmillChosen,
                        onChoose = viewModel::onChooseTreadmill,
                        onForget = viewModel::onForgetTreadmill,
                    )
                } else {
                    null
                },
                now = viewModel.stepsNow,
            )
        }
    }
}

/**
 * Главный экран: лента-диалог.
 *
 * Три зоны, и только средняя прокручивается. Шапка сверху отвечает на «сколько
 * мне ещё можно», лента посередине — «что у меня сегодня было», композер внизу
 * добавляет еду. Прошлый вариант складывал всё это в один скроллящийся список,
 * и остаток до цели уезжал за край ровно тогда, когда человек смотрел на записи.
 */
@Composable
fun DiaryScreen(
    state: DiaryUiState,
    onSelectDay: (Long) -> Unit,
    onPickMeal: (MealType) -> Unit,
    onInputChange: (String) -> Unit,
    onPick: (ResolvedItem) -> Unit,
    onPickScanned: (ResolvedItem) -> Unit,
    onPickCandidate: (FoodCandidate) -> Unit,
    /** Ответ на «Обед был?»: еда ложится в тот приём, о котором спрашивали. */
    onPickGap: (FeedItem.Gap, FoodCandidate) -> Unit,
    onPickPlan: (FeedItem.Remaining, PlanOption) -> Unit,
    /** «Не предлагай» подсказке остатка: месяц она молчит. */
    onDeclinePlan: (FeedItem.Remaining) -> Unit,
    onDismissGap: (MealType) -> Unit,
    onSendOutbox: () -> Unit,
    onDeclineOutbox: () -> Unit,
    /** «Разобрать» в реплике «не нашлось»: фразу разбирает нейросеть. */
    onAskAssistant: (String) -> Unit,
    /** «Добавить» в реплике «не нашлось»: форма своего продукта с этим названием. */
    onAddProduct: (String) -> Unit,
    onEditEntry: (DiaryEntryEntity) -> Unit,
    /** Тап по цифрам пузырька: назвать его своим блюдом. */
    onNameDish: (List<DiaryEntryEntity>) -> Unit,
    /** Свои продукты, которые блюда: их плашки под плёнкой. */
    dishes: Set<Long>,
    /** Блюдо, раскрытое прямо в пузырьке. */
    opened: OpenDish?,
    /** Тап по плашке блюда: раскрыть его в пузырьке или собрать обратно. */
    onDishTap: (DiaryEntryEntity) -> Unit,
    /** Долгое нажатие на карточку раскрытого блюда: вес продукта в этой записи. */
    onEditPart: (DiaryEntryEntity, Int) -> Unit,
    /** Тап по карточке раскрытого блюда: зачеркнуть продукт или вернуть. */
    onTogglePart: (DiaryEntryEntity, Int) -> Unit,
    onUndoDelete: (FeedItem.Deleted) -> Unit,
    /** Корзинка у реплики сессии: «Удалил…», «Отправлено на сервер», отвеченное предложение отправить. */
    onHideReply: (FeedItem) -> Unit,
    onLogWeight: () -> Unit,
    /** Тап по чипсу «адрес»: страницу дневника называет Зёрнышко. */
    onCommand: (ComposerRow) -> Unit,
    onSubmit: () -> Boolean,
    onOpenGoal: () -> Unit,
    /** Тап по плашке шагов в ленте: цель шагов и рост. */
    onOpenSteps: () -> Unit,
    /** Тап по клетчатке в шапке: о ней рассказывает Зёрнышко. */
    onFiberTap: () -> Unit,
    onOpenScan: () -> Unit,
    /** Просьбы поставить курсор в строку — тап по строке виджета. */
    inputFocus: Flow<Unit> = emptyFlow(),
    onOpenLabelDebug: (() -> Unit)?,
    /** Ответ на вопрос персонажа: `true` — «Сказать» / «Пишите», `false` — «Не скажу» / «Не надо». */
    onAnswerAsk: (MascotQuestion, Boolean) -> Unit,
    onAnswerOffer: (Long, Boolean) -> Unit,
    onAnswerBrowser: (Long, Boolean) -> Unit,
    /** «Поделиться» в конце ряда подсказок, «кому» после него и выбранный сосед. */
    onShare: () -> Unit = {},
    onCancelShare: () -> Unit = {},
    onShareTo: (String) -> Unit = {},
    onShareByLink: () -> Unit = {},
    /** Корзинка у сообщения персонажа. */
    onHideMessage: (Long) -> Unit = {},
    onHideOffer: (Long) -> Unit = {},
    onHideSent: (Long) -> Unit = {},
    onSendAgain: (Long) -> Unit = {},
    onHideBrowser: (Long) -> Unit = {},
    /** С персонажем что-то сделали: ткнули, взяли в руку, погладили, разбудили. */
    onMascotEvent: (MascotEvent) -> Unit,
    /** Одна колонка или сводка панелью слева — по ширине окна. */
    layout: DiaryLayout = DiaryLayout(),
) {
    // База ещё не ответила. Шапка с нулями и сводка «цель не задана» были бы
    // неправдой, а через долю секунды их сменили бы настоящие цифры — и записи
    // дня выпрыгнули бы с анимацией, положенной только новым.
    if (!state.loaded) {
        Box(Modifier.fillMaxSize().background(KcalTheme.colors.bg))
        return
    }

    // У каждого дня своя переписка — и своя прокрутка: вчерашняя лента
    // открывается у своего конца, а не там, где остановилась сегодняшняя. Сразу у конца:
    // открытая сверху и доведённая следом, она прыгала на глазах при переключении дня.
    // Дни листаются страницами, поэтому прокрутка и переписка помнятся по дням: соседняя страница
    // не пустеет, пока новый день ещё в пути из базы.
    val listStates = remember { HashMap<Long, LazyListState>() }
    val known = remember { HashMap<Long, List<FeedItem>>() }
    fun listOf(day: Long, feed: List<FeedItem>) = listStates.getOrPut(day) { LazyListState(feed.lastIndex.coerceAtLeast(0)) }
    val shownDay = state.date.toEpochDays()
    val listState = listOf(shownDay, state.feed)

    /*
     * Шапка сжимается ровно тогда, когда лента сдвинулась с начала: любой порог
     * в точках означал бы состояние «уже скроллю, а шапка ещё целая».
     *
     * А вот раскрывается она не по положению ленты, а по жесту — тянуть вниз,
     * когда выше уже ничего нет. Вывести оба состояния из одного
     * `canScrollBackward` нельзя: высота шапки сама меняет высоту ленты. Стоило
     * реплике не влезть на пару строк, как лента сдвигалась, шапка сжималась,
     * лента получала её место и целиком помещалась — смещение сбрасывалось
     * в ноль, шапка раскрывалась, реплика снова не влезала. Экран прыгал,
     * пока анимации гонялись друг за другом. Жест человека в эту петлю
     * не входит: высота шапки на него не влияет.
     */
    val fold = remember { HeaderFold() }
    // В панели сводке сворачиваться незачем: ленте она не мешает и остаётся на виду целиком.
    val collapsed = !layout.wide && fold.collapsed
    // Лента начинается за панелью и полем; без панели — от края.
    val feedStart = layout.side + layout.pane
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LaunchedEffect(listState) {
        snapshotFlow { listState.canScrollBackward }
            .filter { it }
            .collect { fold.leftStart() }
    }

    // Высота шапки в обоих видах: раскрываясь, она отнимает у ленты разницу.
    // Пока идёт анимация, высота промежуточная, крайние значения — два вида.
    var openHeight by remember { mutableIntStateOf(0) }
    var closedHeight by remember { mutableIntStateOf(0) }

    // Клавиатура сворачивает шапку сразу, не дожидаясь, пока лента сдвинется:
    // человек сел писать, и треть экрана под сводкой ему сейчас нужна меньше
    // всего. Раньше шапка уходила только когда набранное вытесняло ленту
    // за край — то есть от случая к случаю.
    //
    // Ушла клавиатура — шапка возвращается, если лента и под ней помещается
    // целиком. Раньше она оставалась свёрнутой до жеста «потянуть вниз»,
    // о котором никто не знает: утром, с одной репликой в ленте, человек
    // видел пустой экран без плиток и недели. Петли, от которой предостерегает
    // комментарий выше, тут нет: раскрытие — разовый ответ на уход клавиатуры,
    // и только когда места хватает с запасом.
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(ime, density) {
        snapshotFlow { ime.getBottom(density) > 0 }
            .collect { shown ->
                if (shown) {
                    fold.keyboard(shown = true)
                } else if (fold.collapsed) {
                    // Кадр, чтобы лента приняла высоту без клавиатуры.
                    withFrameNanos { }
                    val growth = headerGrowth(openHeight, closedHeight)
                    fold.keyboard(shown = false, fits = headerFits(listState.spareHeight(), growth))
                }
            }
    }
    /*
     * Тем же жестом уходит и клавиатура: раскрыть шапку человек тянется, чтобы
     * посмотреть на остаток и макросы, а не чтобы продолжить печатать. Оставить
     * клавиатуру значило бы отдать ей половину экрана ровно под тем, на что
     * человек сейчас смотрит, и заставить убирать её вторым жестом.
     *
     * Снимается фокус, а не просто скрывается IME: поле осталось бы активным,
     * и повторный тап по нему клавиатуру уже не вернул бы — фокус на месте,
     * событию взяться негде.
     */
    val focus = LocalFocusManager.current
    val expandOnPull = remember(focus, fold) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                // Не потраченная лентой прокрутка вниз — значит, она уже наверху.
                if (available.y > 0f && fold.pulled()) focus.clearFocus()
                // Палец листает ленту дальше — раскрытая жестом шапка уходит. Инерция и пружина — не палец.
                if (consumed.y < 0f && source == NestedScrollSource.UserInput) fold.scrolledOn()
                return Offset.Zero
            }
        }
    }

    // Персонажи — один слой поверх всего экрана: плитки, реплики и чипс только
    // сообщают, где у них место, а кто где стоит, решает [mascotPlaces].
    val anchors = remember { MascotAnchors() }
    // Расстановка через derivedStateOf: прокрутка двигает места каждый кадр, а кто
    // где стоит, меняется редко — экран перекомпонуется только тогда.
    val feed by rememberUpdatedState(state.feed)
    // Подсказки «обычно» — только пока строка ввода в фокусе; персонаж стоит на том ряде, что виден.
    var composerFocused by remember { mutableStateOf(false) }
    // Свайп назад, пока пишут, — снять курсор: уходят клавиатура и подсказки над строкой, а не приложение.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = composerFocused,
        onBackCompleted = { focus.clearFocus() },
    )
    // Клавиатуру убрала сама система (первый «назад» часто забирает она) — курсор уходит вместе с ней,
    // а с ним подсказки: иначе их не закрыть, а следующий «назад» закрыл бы приложение.
    val imeInsets = WindowInsets.ime
    val screenDensity = LocalDensity.current
    // Курсор снимается, пока клавиатура ещё уезжает, и ряд подсказок складывается вместе с ней — одним движением.
    var keyboardShown by remember { mutableStateOf(false) }
    LaunchedEffect(focus, imeInsets, screenDensity) {
        watchKeyboard(
            heights = snapshotFlow { imeInsets.getBottom(screenDensity) },
            physical = ::physicalKeyboardConnected,
            onShown = { keyboardShown = it },
            onDismissed = { if (composerFocused) focus.clearFocus() },
        )
    }
    val row = visibleRow(state.composer, composerFocused, state.input.isBlank())
    val owner by rememberUpdatedState(chipOwner(row))
    // Шиты со своими персонажами: на главном экране их на это время нет.
    val offstage by rememberUpdatedState(state.overlay is Overlay.Goal || state.overlay is Overlay.AddProduct || state.overlay is Overlay.Steps ||
        state.overlay is Overlay.NameDish || state.overlay is Overlay.EditEntry)
    val places by remember(anchors) {
        derivedStateOf {
            mascotPlaces(feed, shownAnchors(anchors.rects, anchors.coverBottom, anchors.floorTop), owner, offstage)
        }
    }
    // Палец на экране — для взглядов персонажей; касаний наблюдатель не забирает.
    val pointer = remember { StagePointer() }
    Box(Modifier.fillMaxSize().observeTouches(pointer)) {
    CompositionLocalProvider(LocalMascotAnchors provides anchors) {
    // Высоты шапки и строки ввода — отступы ленты: лента идёт под обеими,
    // и в покое реплики стоят там же, где стояли между непрозрачными полосами.
    var headerHeight by remember { mutableIntStateOf(0) }
    var composerHeight by remember { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().background(KcalTheme.colors.bg)) {
        // У каждого дня своя переписка: его записи не «приходят» в неё, они в ней были.
        // Дни листаются пальцем, как страницы.
        DayPager(date = shownDay, today = state.today.toEpochDays(), onSelectDay = onSelectDay) { day ->
            val current = day == shownDay
            val feed = if (current) state.feed else state.around[day] ?: known[day]
            if (feed != null) {
                SideEffect { known[day] = feed }
                // Персонажи стоят только у реплик открытого дня: соседние страницы мест им не дают.
                CompositionLocalProvider(LocalMascotAnchors provides anchors.takeIf { current }) {
                Feed(
                    feed = feed,
                    listState = listOf(day, feed),
                    topInset = if (layout.wide) statusTop else with(density) { headerHeight.toDp() },
                    bottomInset = with(density) { composerHeight.toDp() },
                    startInset = feedStart,
                    endInset = layout.side,
                    onEditEntry = onEditEntry,
                    onNameDish = onNameDish,
                    dishes = dishes,
                    opened = opened,
                    onDishTap = onDishTap,
                    onEditPart = onEditPart,
                    onTogglePart = onTogglePart,
                    onUndoDelete = onUndoDelete,
                    onHideReply = onHideReply,
                    onPickGap = onPickGap,
                    onDismissGap = onDismissGap,
                    onSendOutbox = onSendOutbox,
                    onDeclineOutbox = onDeclineOutbox,
                    onAskAssistant = onAskAssistant,
                    onAddProduct = onAddProduct,
                    onPickPlan = onPickPlan,
                    onDeclinePlan = onDeclinePlan,
                    onOpenGoal = onOpenGoal,
                    onOpenSteps = onOpenSteps,
                    onAnswerAsk = onAnswerAsk,
                    onAnswerOffer = onAnswerOffer,
                    onAnswerBrowser = onAnswerBrowser,
                    vanishing = state.vanishing,
                    onHideMessage = onHideMessage,
                    onHideOffer = onHideOffer,
                    onHideSent = onHideSent,
                    onSendAgain = onSendAgain,
                    onHideBrowser = onHideBrowser,
                    modifier = Modifier.fillMaxSize().then(if (current) Modifier.nestedScroll(expandOnPull) else Modifier),
                )
                }
            }
        }

        // Шапки над лентой в широком окне нет — строку состояния от реплик отделяет полоска того же стекла.
        if (layout.wide) {
            Box(Modifier.align(Alignment.TopEnd).padding(start = feedStart).fillMaxWidth().height(statusTop).meshGlass())
        }

        Header(
            date = state.date,
            today = state.today,
            onSelectDay = onSelectDay,
            totals = state.totals,
            fiber = state.fiber,
            fiberGoal = fiberGoal(state.goal),
            goal = state.goal,
            week = state.week,
            weekSteps = state.weekSteps,
            stepsGoal = state.stepsGoal,
            collapsed = collapsed,
            emptyHomes = emptyHomes(places),
            onOpenGoal = onOpenGoal,
            onFiberTap = onFiberTap,
            pane = layout.wide,
            startInset = if (layout.wide) layout.side else 0.dp,
            modifier = Modifier
                .then(if (layout.wide) Modifier.width(feedStart).fillMaxHeight() else Modifier)
                .onSizeChanged { size ->
                    // Панель во всё окно — не высота шапки: окно сузили, и шапка с такой «высотой»
                    // считала, что раскрыться ей негде, и оставалась свёрнутой.
                    if (layout.wide) return@onSizeChanged
                    headerHeight = size.height
                    if (collapsed) {
                        closedHeight = if (closedHeight == 0) size.height else minOf(closedHeight, size.height)
                    } else {
                        openHeight = maxOf(openHeight, size.height)
                    }
                }
                // Панель ленту не закрывает: над репликами только строка состояния.
                .onGloballyPositioned {
                    anchors.coverBottom = if (layout.wide) with(density) { statusTop.toPx() } else it.boundsInRoot().bottom
                },
        )

        Composer(
            input = state.input,
            row = row,
            action = state.action,
            pastMeal = state.pastMeal,
            // С внешней клавиатурой экранной нет, а подсказки всё равно сменяются: место под них держит курсор.
            typing = keyboardShown || composerFocused,
            canShare = state.canShare,
            share = state.share,
            onShare = onShare,
            onCancelShare = onCancelShare,
            onShareTo = onShareTo,
            onShareByLink = onShareByLink,
            onPickMeal = onPickMeal,
            onInputChange = onInputChange,
            onPick = onPick,
            onPickScanned = onPickScanned,
            onPickCandidate = onPickCandidate,
            onLogWeight = onLogWeight,
            onCommand = onCommand,
            onSubmit = onSubmit,
            onOpenScan = onOpenScan,
            inputFocus = inputFocus,
            onOpenLabelDebug = onOpenLabelDebug,
            onFocusChange = { composerFocused = it },
            endInset = layout.side,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = feedStart)
                .onSizeChanged { composerHeight = it.height }
                .onGloballyPositioned { anchors.floorTop = it.boundsInRoot().top },
        )
    }
    }
        MascotStage(
            places = places,
            anchors = anchors,
            pointer = pointer,
            input = state.input,
            speech = state.speech,
            cue = state.cue,
            night = state.night,
            onEvent = onMascotEvent,
        )
    }
}

/**
 * Раскрыть ли шапку, когда ушла клавиатура.
 *
 * @param spare свободное место под последней репликой, когда лента вся
 *        на экране; `null` — лента не помещается и со свёрнутой шапкой
 * @param growth на сколько шапка вырастет, раскрывшись; `null` — неизвестно, см. [headerGrowth]
 */
internal fun headerFits(spare: Int?, growth: Int?): Boolean = spare != null && growth != null && spare >= growth

/** Прирост шапки. Раскрытой её ещё не видели — окно открыли широким и сузили — обещать, что поместится, нельзя. */
internal fun headerGrowth(open: Int, closed: Int): Int? = if (open == 0) null else (open - closed).coerceAtLeast(0)

/** Свободное место под последней репликой, если лента вся на экране; иначе `null`. */
private fun LazyListState.spareHeight(): Int? {
    if (canScrollBackward || canScrollForward) return null
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return info.viewportEndOffset - info.viewportStartOffset
    return info.viewportEndOffset - info.afterContentPadding - (last.offset + last.size)
}

/**
 * Лента реплик.
 *
 * Вся логика «что и в каком порядке» осталась в [DiaryViewModel]: здесь только
 * соответствие «тип реплики — пузырёк». Поэтому новая модель персонализации
 * добавляется одной строкой в этом `when`, а не очередным баннером в шапке.
 */
/**
 * Плавно доехать до самого низа: ровно на столько, сколько не видно. Прокрутка «к элементу» на коротком
 * остатке проскакивала дальше и отскакивала назад.
 */
private suspend fun LazyListState.glideToEnd() {
    // Кадр, чтобы новое успело разместиться.
    withFrameNanos { }
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull()
    if (last == null || last.index < info.totalItemsCount - 1) {
        animateScrollToItem((info.totalItemsCount - 1).coerceAtLeast(0))
        return
    }
    val hidden = last.offset + last.size + info.afterContentPadding - info.viewportEndOffset
    if (hidden > 0) animateScrollBy(hidden.toFloat(), tween(GLIDE_MS, easing = FastOutSlowInEasing))
}

private const val GLIDE_MS = 260

@Composable
private fun Feed(
    feed: List<FeedItem>,
    listState: LazyListState,
    /** Высота шапки над лентой: лента идёт под ней, и первая реплика начинается ниже. */
    topInset: Dp,
    /** Высота строки ввода под лентой: последняя реплика стоит над ней. */
    bottomInset: Dp,
    /** Что слева и справа от переписки в широком окне: панель сводки и поля. */
    startInset: Dp,
    endInset: Dp,
    onEditEntry: (DiaryEntryEntity) -> Unit,
    /** Тап по цифрам пузырька: назвать его своим блюдом. */
    onNameDish: (List<DiaryEntryEntity>) -> Unit,
    /** Свои продукты, которые блюда: их плашки под плёнкой. */
    dishes: Set<Long>,
    /** Блюдо, раскрытое прямо в пузырьке. */
    opened: OpenDish?,
    /** Тап по плашке блюда: раскрыть его в пузырьке или собрать обратно. */
    onDishTap: (DiaryEntryEntity) -> Unit,
    /** Долгое нажатие на карточку раскрытого блюда: вес продукта в этой записи. */
    onEditPart: (DiaryEntryEntity, Int) -> Unit,
    /** Тап по карточке раскрытого блюда: зачеркнуть продукт или вернуть. */
    onTogglePart: (DiaryEntryEntity, Int) -> Unit,
    onUndoDelete: (FeedItem.Deleted) -> Unit,
    /** Корзинка у реплики сессии: «Удалил…», «Отправлено на сервер», отвеченное предложение отправить. */
    onHideReply: (FeedItem) -> Unit,
    onPickGap: (FeedItem.Gap, FoodCandidate) -> Unit,
    onDismissGap: (MealType) -> Unit,
    onSendOutbox: () -> Unit,
    onDeclineOutbox: () -> Unit,
    /** «Разобрать» в реплике «не нашлось»: фразу разбирает нейросеть. */
    onAskAssistant: (String) -> Unit,
    onAddProduct: (String) -> Unit,
    onPickPlan: (FeedItem.Remaining, PlanOption) -> Unit,
    /** «Не предлагай» подсказке остатка: месяц она молчит. */
    onDeclinePlan: (FeedItem.Remaining) -> Unit,
    onOpenGoal: () -> Unit,
    onOpenSteps: () -> Unit,
    onAnswerAsk: (MascotQuestion, Boolean) -> Unit,
    onAnswerOffer: (Long, Boolean) -> Unit,
    onAnswerBrowser: (Long, Boolean) -> Unit,
    onHideMessage: (Long) -> Unit = {},
    onHideOffer: (Long) -> Unit = {},
    onHideSent: (Long) -> Unit = {},
    onSendAgain: (Long) -> Unit = {},
    onHideBrowser: (Long) -> Unit = {},
    /** Запись, что сейчас рассыпается перед удалением. */
    vanishing: Long? = null,
    modifier: Modifier = Modifier,
) {
    /*
     * Лента прилипает к низу — но только пока человек сам не отмотал её вверх.
     *
     * Раньше низ навязывался на каждое изменение размера ленты, и это ломалось
     * ровно там, где человек читает записи. Реплика «ничего не нашлось» входит
     * в ленту и уходит из неё по мере набора текста, так что на каждой второй
     * букве лента дёргалась вниз, обрывая начатую прокрутку. Со стороны это
     * и выглядит как «подлагивает и возвращает обратно»: тянешь вверх, а список
     * отматывается назад, потому что в этот момент пришло новое состояние.
     *
     * Прокрутка человека сильнее: отмотал вверх — лента остаётся там, куда он её
     * поставил, сколько бы реплик ни пришло. Вернулся к низу — прилипание
     * включается обратно. Признак того и другого один: после того как жест
     * кончился, доскролливать вперёд некуда.
     */
    var stick by remember { mutableStateOf(true) }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }
            // Первое значение — не жест человека, а состояние покоя при запуске.
            .drop(1)
            .filter { scrolling -> !scrolling }
            .collect { stick = !listState.canScrollForward }
    }

    // Новая реплика всегда внизу — как в любом диалоге. Без этого добавленный
    // продукт оказывается за нижним краем, и человек не видит, что его записали.
    //
    // Первый заход — без анимации: прокручивать ленту дня на глазах у человека,
    // который только что открыл экран, незачем, он этих записей ещё не видел.
    //
    // Записал — лента подъезжает к записанному, даже если её отматывали или блюдо легло в старый пузырёк.
    // Всё одним эффектом: две прокрутки разом давали проскок и отскок.
    var landed by remember { mutableStateOf(false) }
    val newest = newestEntry(feed)
    var seenEntry by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(feed.size, feed.lastOrNull()?.key, newest?.id) {
        if (feed.isEmpty()) return@LaunchedEffect
        val previous = seenEntry
        seenEntry = newest?.id ?: previous
        val recorded = newest != null && previous != null && newest.id > previous
        if (!landed) {
            listState.scrollToItem(feed.lastIndex)
            landed = true
            return@LaunchedEffect
        }
        // Дописанное в старый пузырёк (не в последний) — к нему самому, а не в низ.
        val older = recorded && feed.drop(newest.index + 1).any { it is FeedItem.Meal }
        when {
            older -> {
                // Раньше прокрутки, а не после: строка подсказок в это время складывается и звала бы ленту вниз.
                stick = false
                listState.animateScrollToItem(newest.index)
                stick = false
            }
            recorded || stick -> {
                listState.glideToEnd()
                // Пока ехала, строка ввода могла подрасти.
                if (listState.canScrollForward) listState.scrollToItem(feed.lastIndex)
                stick = true
            }
        }
    }

    /*
     * Клавиатура укорачивает ленту, а не накрывает её.
     *
     * Композер несёт `imePadding()`, поэтому при открытии клавиатуры он вырастает,
     * а с ним на столько же растёт отступ ленты снизу. Само по себе это ленту
     * не двигает: `LazyColumn` держится за верхний край, и всё, что было внизу,
     * уезжает под композер — последняя реплика пропадает ровно в тот момент,
     * когда человек садится писать следующую.
     *
     * Поэтому низ доводится вручную, и на каждый шаг анимации клавиатуры, а не
     * на факт её появления: она выезжает за три десятка кадров, и одного рывка
     * в начале не хватило бы — лента снова отстала бы к концу выезда. Прокрутка
     * здесь мгновенная: анимировать поверх анимации клавиатуры значит получить
     * две, живущие каждая своей жизнью.
     *
     * Так же ленту укорачивают поворот планшета и окно, которое тянут за угол, — смотрим на её
     * размер и нижний отступ, а не только на клавиатуру.
     */
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val items by rememberUpdatedState(feed)
    LaunchedEffect(listState, ime, density) {
        snapshotFlow { Triple(ime.getBottom(density), listState.layoutInfo.viewportSize, listState.layoutInfo.afterContentPadding) }
            .collect {
                // Ленту уже везут — палец или подъезд к записи: перебить их нельзя, а палец сам бы оборвал
                // и нас, причём навсегда. Где лента остановится, решат они.
                if (stick && !listState.isScrollInProgress && items.isNotEmpty()) listState.scrollToItem(items.lastIndex)
            }
    }

    /*
     * Какие реплики появляются с пружиной: только те, что пришли в ленту после
     * первого захода. Записи дня, выскакивающие все разом при открытии, — каша.
     *
     * «Пришла в ленту» и «попала на экран» — разное: LazyColumn компонует
     * элемент заново всякий раз, когда его домотали, и реплика прыгала бы при
     * каждой прокрутке к ней. Поэтому запоминаются ключи, а не композиции:
     * ключ, который уже был в ленте, не анимируется, ушедший из ленты —
     * забывается и при возвращении сыграет снова.
     */
    val seen = remember { HashSet<String>() }
    SideEffect { seen.retainAll(feed.mapTo(HashSet()) { it.key }) }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        state = listState,
        contentPadding = PaddingValues(start = startInset + 16.dp, end = endInset + 16.dp, top = topInset + 8.dp, bottom = bottomInset + 6.dp),
    ) {
        items(feed.size, key = { index -> feed[index].key }) { index ->
            val item = feed[index]
            val fresh = remember { seen.add(item.key) && landed }

            // Обёртка нужна ради animateItem: пузырьки о своём месте в списке
            // не знают и знать не должны.
            //
            // Исчезновение не анимируется намеренно. Уходящий элемент остаётся
            // скомпонованным на время затухания и рисует СТАРЫЕ данные; если он
            // при этом оказался за нижним краем — а «ничего не нашлось» стоит
            // ровно там, — анимация не доигрывается, и реплика с прошлым запросом
            // висит на экране. Пропадать реплика обязана сразу.
            //
            // Реплика вырастает из своего «хвоста»: исходящая — справа снизу,
            // ответ — слева снизу, как в любом мессенджере.
            val origin = when (item) {
                is FeedItem.DaySeparator, is FeedItem.Steps -> TransformOrigin.Center
                is FeedItem.Meal, is FeedItem.Question -> TransformOrigin(1f, 1f)
                else -> TransformOrigin(0f, 1f)
            }
            // Зазор сверху — по соседу: реплики одной стороны подряд стоят тесно,
            // смена собеседника — просторнее, как в мессенджере. См. gapBefore.
            // Сдвиг соседей не анимируется своей пружиной: пузырёк меняет размер плавно сам, и соседи
            // идут за ним кадр в кадр. Со своей пружиной они догоняли каждый кадр роста и раскачивались.
            Box(
                Modifier
                    .animateItem(fadeOutSpec = null, placementSpec = null)
                    .padding(top = gapBefore(feed.getOrNull(index - 1), item))
                    .popIn(origin = origin, lift = 12.dp, enabled = fresh)
            ) {
                when (item) {
                    is FeedItem.DaySeparator -> DaySeparator(item.label)

                    is FeedItem.EmptyDay -> EmptyDayBubble(item)

                    is FeedItem.Meal -> MealBubble(item, onEditEntry, onNameDish, vanishing, dishes, opened, onDishTap, onEditPart, onTogglePart)

                    is FeedItem.Summary -> SummaryBubble(item, onSetGoal = onOpenGoal)

                    is FeedItem.Gap -> GapBubble(
                        item = item,
                        onPick = { candidate -> onPickGap(item, candidate) },
                        onDismiss = { onDismissGap(item.gap.meal) },
                    )

                    is FeedItem.Remaining -> Crumbling(onHide = { onHideReply(item) }.takeIf { item.declined }) { hide ->
                        RemainingBubble(item, onPick = { option -> onPickPlan(item, option) }, onDecline = { onDeclinePlan(item) }, onHide = hide)
                    }

                    is FeedItem.Over -> OverBubble(item)

                    is FeedItem.Steps -> StepsPill(item, onOpenSteps)

                    is FeedItem.NotFound -> NotFoundBubble(
                        item = item,
                        onAsk = { onAskAssistant(item.query) },
                        onAdd = { onAddProduct(item.query) },
                    )

                    is FeedItem.WeightLogged -> WeightBubble(item)
                    is FeedItem.Reply -> Crumbling(onHide = { onHideReply(item) }) { hide -> ReplyBubble(item, onHide = hide) }
                    is FeedItem.Question -> QuestionBubble(item)
                    is FeedItem.Answer -> AnswerBubble(item)
                    is FeedItem.Deleted -> DeletedBubble(item, onUndo = { onUndoDelete(item) }, onHide = { onHideReply(item) })
                    // Отвеченное предложение отправить — уже просто переписка; ждущее ответа — нет.
                    is FeedItem.Outbox -> Crumbling(onHide = { onHideReply(item) }.takeIf { item.done || item.declined }) { hide ->
                        OutboxBubble(item, onSendOutbox, onDeclineOutbox, onHide = hide)
                    }
                    // Корзинка рассыпает сообщение на крошки, и только потом оно уходит из переписки.
                    is FeedItem.Said -> Crumbling(onHide = { onHideMessage(item.id) }) { hide -> SaidBubble(item, onHide = hide.takeIf { item.hidable }) }
                    // Отвеченный вопрос — уже просто переписка: его можно убрать; ждущий ответа — нет.
                    is FeedItem.Ask -> Crumbling(onHide = { onHideMessage(item.id) }.takeIf { item.choice != null }) { hide ->
                        AskBubble(
                            item = item,
                            onYes = { onAnswerAsk(item.question, true) },
                            onNo = { onAnswerAsk(item.question, false) },
                            onHide = hide,
                        )
                    }
                    is FeedItem.Offer -> Crumbling(onHide = { onHideOffer(item.id) }.takeIf { item.choice != null }) { hide ->
                        OfferBubble(
                            item = item,
                            onYes = { onAnswerOffer(item.id, true) },
                            onNo = { onAnswerOffer(item.id, false) },
                            onHide = hide,
                        )
                    }
                    is FeedItem.Sent -> Crumbling(onHide = { onHideSent(item.id) }) { hide ->
                        SentBubble(item, onAgain = { onSendAgain(item.id) }, onHide = hide)
                    }
                    // Отвеченная просьба браузера — уже просто переписка: корзинка убирает её, доступ не трогая.
                    is FeedItem.Browser -> Crumbling(onHide = { onHideBrowser(item.id) }.takeIf { item.choice != null }) { hide ->
                        BrowserBubble(
                            item = item,
                            onYes = { onAnswerBrowser(item.id, true) },
                            onNo = { onAnswerBrowser(item.id, false) },
                            onHide = hide,
                        )
                    }
                }
            }
        }
    }
}

private val SHEET_BLUR = 12.dp
