package n7.kcalai.feature.diary

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import java.io.File
import java.time.Duration
import kotlin.test.Test
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import n7.kcalai.database.Choice
import n7.kcalai.database.DailyGoalEntity
import n7.kcalai.database.DiaryEntryEntity
import n7.kcalai.model.DishPart
import n7.kcalai.model.EntrySource
import n7.kcalai.model.FiberTotal
import n7.kcalai.model.FoodCandidate
import n7.kcalai.model.FoodRef
import n7.kcalai.model.Mascot
import n7.kcalai.model.MealType
import n7.kcalai.model.NutrimentTotals
import n7.kcalai.model.Nutriments
import n7.kcalai.model.Tilt
import n7.kcalai.model.forGrams
import n7.kcalai.model.serialize
import n7.kcalai.personal.DayPlan
import n7.kcalai.personal.FoodHistory
import n7.kcalai.personal.PersonalContext
import n7.kcalai.personal.RemainingDayPlanner
import n7.kcalai.repositories.DaySummary
import n7.kcalai.resolver.ResolvedItem
import n7.kcalai.ui.KcalTheme
import n7.kcalai.ui.mascot.MascotFigure
import n7.kcalai.ui.mascot.MascotPose
import org.junit.Assume.assumeTrue
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer

/** Настоящий экран дневника с выдуманным днём — для картинок магазинов. Чужого дневника в них нет. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "w411dp-h700dp-notnight-xxxhdpi")
class StoreScreens {

    private val day = LocalDate(2026, 10, 15)
    private var id = 0L
    private var folder = ""

    private class Food(val name: String, val kcal: Int, val p: Int, val f: Int, val c: Int, val fiber: Int)

    // Названия и числа — из справочника (seed.db): человек, набрав то же, увидит то же.
    private val oats = Food("Овсяная каша на молоке", 105, 330, 410, 1420, 130)
    private val banana = Food("Банан", 95, 150, 50, 2150, 260)
    private val buckwheat = Food("Гречка отварная", 110, 410, 110, 2130, 270)
    private val milkBuckwheat = Food("Гречка на молоке", 118, 450, 350, 1750, 160)
    private val chicken = Food("Куриная грудка отварная", 150, 2950, 350, 0, 0)
    private val salad = Food("Огурцы с помидорами", 48, 120, 300, 360, 90)
    private val curd = Food("Творог 5%", 121, 1720, 500, 180, 0)
    private val fatCurd = Food("Творог 9%", 159, 1670, 900, 200, 0)
    private val yogurt = Food("Йогурт питьевой фруктовый", 70, 280, 150, 1200, 0)
    private val apple = Food("Яблоко", 50, 30, 20, 1180, 240)
    private val borscht = Food("Борщ", 50, 160, 280, 500, 120)
    private val leanBorscht = Food("Борщ постный", 40, 110, 190, 470, 130)
    private val pilaf = Food("Плов с курицей", 180, 800, 600, 2300, 80)

    private fun Food.nutriments() = Nutriments(kcal100 = kcal, prot100 = p, fat100 = f, carb100 = c)
    private fun Food.candidate(grams: Int) = FoodCandidate(FoodRef.Barcode(name), name, nutriments(), servingG = grams)
    private fun Food.item(grams: Int, source: EntrySource = EntrySource.TEXT) = ResolvedItem(name, candidate(grams), grams, 1f, source)
    private fun Food.entry(meal: MealType, grams: Int) = DiaryEntryEntity(
        ++id, day.toEpochDays(), meal, name, grams, kcal, p, f, c, EntrySource.TEXT, null, 0, fiber,
    )

    private fun total(entries: List<DiaryEntryEntity>) = entries
        .map { Nutriments(it.kcal100, it.prot100, it.fat100, it.carb100).forGrams(it.grams) }
        .fold(NutrimentTotals.ZERO) { a, b -> NutrimentTotals(a.kcal + b.kcal, a.protCg + b.protCg, a.fatCg + b.fatCg, a.carbCg + b.carbCg) }

    private fun fiber(entries: List<DiaryEntryEntity>) = FiberTotal(entries.sumOf { it.fiber100!! * it.grams / 100 }, 0)

    private fun meal(meal: MealType, time: String, active: Boolean, vararg foods: Pair<Food, Int>): FeedItem.Meal {
        val entries = foods.map { it.first.entry(meal, it.second) }
        return FeedItem.Meal("meal-$meal", meal, entries, total(entries), time, active, fiber(entries), timed = true)
    }

    private val breakfast = meal(MealType.BREAKFAST, "08:40", false, oats to 250, banana to 120)
    private val lunch = meal(MealType.LUNCH, "13:15", false, buckwheat to 200, chicken to 150, salad to 150)

    private fun state(feed: List<FeedItem>, input: String = "", composer: ComposerRow = ComposerRow.None, share: ShareRow? = null): DiaryUiState {
        val eaten = feed.filterIsInstance<FeedItem.Meal>().flatMap { it.entries }
        val goal = DailyGoalEntity(day.toEpochDays() - 30, 2000, 120, 65, 230)
        val week = listOf(1890, 1980, 1760, 1950, 1990, 1830)
        return DiaryUiState(
            input = input,
            feed = feed,
            composer = composer,
            action = composerAction(input),
            totals = total(eaten),
            fiber = fiber(eaten),
            week = week.mapIndexed { i, kcal -> DaySummary(day.toEpochDays() - 6 + i, kcal, goalKcal = 2000) } +
                DaySummary(day.toEpochDays(), total(eaten).kcal, goalKcal = 2000),
            date = day,
            goal = goal,
            todayGoal = goal,
            canShare = composer.hasFood(),
            share = share,
            loaded = true,
        )
    }

    private fun shot(name: String, full: DiaryUiState, dark: Boolean = false, dishes: Set<Long> = emptySet(), opened: OpenDish? = null) {
        // Как в жизни: экран открылся раньше, чем ответила база.
        var state by mutableStateOf(full.copy(loaded = false))
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(FRAME)
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        controller.get().setTheme(android.R.style.Theme_Material_Light_NoActionBar)
        val activity = controller.setup().get()
        activity.setContentView(ComposeView(activity).apply {
            setContent {
                KcalTheme(darkTheme = dark) {
                    // Телефон чуть повёрнут: блик на плёнке блюда — посередине названия.
                    CompositionLocalProvider(LocalTilt provides flowOf(TILT)) { BoxWithConstraints { DiaryScreen(
                        layout = diaryLayout(maxWidth), state = state, onSelectDay = {}, onPickMeal = {}, onInputChange = {}, onPick = {}, onPickScanned = {},
                        onPickCandidate = {}, onPickGap = { _, _ -> }, onPickPlan = { _, _ -> }, onDeclinePlan = {}, onDismissGap = {},
                        onSendOutbox = {}, onDeclineOutbox = {}, onAskAssistant = {}, onAddProduct = {}, onEditEntry = {}, onNameDish = {},
                        dishes = dishes, opened = opened.takeIf { state == full }, onDishTap = {}, onEditPart = { _, _ -> }, onTogglePart = { _, _ -> },
                        onUndoDelete = {}, onHideReply = {}, onLogWeight = {}, onCommand = {}, onSubmit = { true }, onOpenGoal = {},
                        onOpenSteps = {}, onFiberTap = {}, onOpenScan = {}, onOpenLabelDebug = null, onAnswerAsk = { _, _ -> },
                        onAnswerOffer = { _, _ -> }, onAnswerBrowser = { _, _ -> }, onMascotEvent = {},
                    ) } }
                }
            }
        })
        val window = activity.window.decorView
        frames(activity, 5)
        state = full.copy(input = "", composer = ComposerRow.None)
        frames(activity, 40)
        state = full
        frames(activity, 80)
        // Два кадра: на одном кто-нибудь моргнёт.
        save(name, picture(window))
        frames(activity, 14)
        save("$name-2", picture(window))
    }

    private fun picture(view: View) = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }

    private fun frames(activity: ComponentActivity, count: Int) {
        // Раскладке хватает точки: рисовать каждый кадр целиком долго.
        val dot = Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
        repeat(count) {
            Snapshot.sendApplyNotifications()
            shadowOf(Looper.getMainLooper()).idleFor(FRAME)
            activity.window.decorView.draw(dot)
        }
    }

    private fun save(name: String, picture: Bitmap) =
        File("build/store/$folder").apply { mkdirs() }.resolve("$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private fun write() = shot("write", state(
        listOf(breakfast, said(Mascot.BUTTER, "Солнце, обед сегодня был?", "16:05")),
        "тарелка борща",
        ComposerRow.Results(listOf(borscht.item(300), leanBorscht.item(300))),
    ))

    /** Та же строка после галочки: борщ в дневнике, калории рядом. */
    private fun wrote() = shot("wrote", state(listOf(
        breakfast,
        said(Mascot.BUTTER, "Солнце, обед сегодня был?", "16:05"),
        meal(MealType.LUNCH, "16:06", false, borscht to 300),
    )))

    private fun day() = shot("day", state(listOf(breakfast, lunch)))

    private fun scan() = shot("scan", state(listOf(breakfast, lunch, lowProtein(breakfast, lunch)), "", ComposerRow.Scanned(curd.item(180, EntrySource.BARCODE))))

    private fun planned() = shot("plan", state(evening()))

    private fun evening(): List<FeedItem> {
        val meals = listOf(breakfast, lunch, meal(MealType.SNACK, "17:10", false, fatCurd to 180, yogurt to 250))
        return meals + FeedItem.Remaining(plan(meals), "на ужин")
    }

    /** Реплика Яйца из ленты: сколько белка не хватает по этому дню. */
    private fun lowProtein(vararg meals: FeedItem.Meal): FeedItem.Said {
        val left = (12000 - total(meals.flatMap { it.entries }).protCg) / 100
        return said(Mascot.EGG, "По белку недобор: $left г. Исправим?", "18:40")
    }

    /** Свой телефон: гречка ушла Ане. */
    private fun sender() = shot("sender", state(listOf(
        breakfast,
        lunch,
        FeedItem.Sent(2, "Гречка отварная, 200 г → Аня", SentState.WAITING, "13:16", 796),
    )))

    /** Телефон Ани: та же гречка ждёт галочки. */
    private fun receiver() = shot("receiver", state(listOf(
        meal(MealType.BREAKFAST, "09:10", false, curd to 180, apple to 150),
        FeedItem.Offer(1, "Саша", "Гречка отварная", 200, "13:16", 796),
    )))

    private fun steps() = shot("steps", state(listOf(breakfast, lunch, FeedItem.Steps(6240, 8000))).let { day ->
        day.copy(weekSteps = day.week.map { it.dateEpochDay }.zip(listOf(7100, 5200, 9300, 8200, 6400, 9100, 6240)).toMap(), stepsGoal = 8000)
    })

    private val parts = listOf(buckwheat to 200, chicken to 150, salad to 150)
    private val champion = run {
        fun per100(of: (Food) -> Int) = parts.sumOf { (food, g) -> of(food) * g } / parts.sumOf { it.second }
        Food("Обед чемпиона", per100 { it.kcal }, per100 { it.p }, per100 { it.f }, per100 { it.c }, per100 { it.fiber })
    }

    /** Своё блюдо зовут по названию. */
    private fun called() = shot("called", state(listOf(breakfast), "обед чемпиона", ComposerRow.Results(listOf(champion.item(500)))))

    /** Своё блюдо: три продукта под одним названием, раскрыто. */
    private fun dish() {
        val grams = parts.sumOf { it.second }
        val lunch = champion
        val entry = lunch.entry(MealType.LUNCH, grams).copy(foodRef = FoodRef.User(DISH).serialize())
        val bubble = FeedItem.Meal("meal-dish", MealType.LUNCH, listOf(entry), total(listOf(entry)), "13:15", false, fiber(listOf(entry)), timed = true)
        shot(
            "dish",
            state(listOf(breakfast, bubble)),
            dishes = setOf(DISH),
            opened = OpenDish(entry.id, parts.map { (food, g) -> DishPart(food.name, g, food.nutriments()) }),
        )
    }

    private fun talk() {
        val lunch = meal(MealType.LUNCH, "16:20", false, pilaf to 300)
        shot("talk", state(listOf(breakfast, said(Mascot.BUTTER, "Солнце, обед сегодня был?", "16:05"), lunch, lowProtein(breakfast, lunch))))
    }

    private fun dark() = shot("dark", state(evening()), dark = true)

    private fun said(mascot: Mascot, text: String, time: String) = FeedItem.Said(++id, mascot, text, time, minute = 0)

    /** Персонаж крупно, на прозрачном: он выходит за рамку телефона. */
    private fun figure(mascot: Mascot, pose: MascotPose) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val view = ComposeView(activity).apply { setContent { Box(Modifier.padding(40.dp)) { MascotFigure(mascot, pose, Modifier.size(300.dp, 250.dp)) } } }
        activity.setContentView(view)
        frames(activity, 20)
        save("${mascot.name}-$pose".lowercase(), picture(view))
    }

    /** Подсказку считает сам планировщик — по двум неделям привычных ужинов. */
    private fun plan(today: List<FeedItem.Meal>): DayPlan {
        val usual = listOf(chicken to 200, buckwheat to 200, milkBuckwheat to 250, curd to 200, pilaf to 300, banana to 120)
        val history = FoodHistory.from((1..14).flatMap { ago ->
            usual.map { (food, g) -> food.entry(MealType.DINNER, g).copy(dateEpochDay = day.toEpochDays() - ago, foodRef = food.candidate(g).ref.serialize()) }
        }, day.toEpochDays(), TimeZone.UTC)
        val eaten = total(today.flatMap { it.entries })
        return checkNotNull(RemainingDayPlanner.plan(history, 2000 - eaten.kcal, 12000 - eaten.protCg, emptySet(), PersonalContext(day.toEpochDays(), 19, MealType.DINNER), limit = 2))
    }

    /** Одним тестом: кадры Compose идут только в первом окне за запуск, во втором тесте экран замер бы. */
    @Test
    fun `кадры для магазинов`() {
        // Не проверка, а рисование: в обычном прогоне пропускается.
        // STORE_SHOTS=1 — всё, STORE_SHOTS=ipad,figures — только названное.
        val only = System.getenv("STORE_SHOTS")
        assumeTrue(only != null)
        fun wanted(what: String) = only == "1" || what in only.split(',')
        for ((size, window) in listOf("google" to "w411dp-h700dp", "apple" to "w440dp-h880dp", "ipad" to "w1376dp-h1000dp")) {
            if (!wanted(size)) continue
            // iPad лежит, и точек вдвое меньше: столько же, сколько у настоящего.
            val density = if (size == "ipad") "xhdpi" else "xxxhdpi"
            RuntimeEnvironment.setQualifiers("$window-notnight-$density")
            folder = size
            listOf(::write, ::wrote, ::day, ::scan, ::sender, ::receiver, ::steps, ::called, ::dish, ::talk).forEach { it() }
            // Подсказка на ужин длинная: этим двум окно выше.
            if (size != "ipad") RuntimeEnvironment.setQualifiers("${window.substringBefore("-")}-h880dp-notnight-xxxhdpi")
            listOf(::planned, ::dark).forEach { it() }
        }
        if (!wanted("figures")) return
        RuntimeEnvironment.setQualifiers("w411dp-h700dp-notnight-xxxhdpi")
        folder = "figures"
        for (mascot in Mascot.entries) for (pose in MascotPose.entries) figure(mascot, pose)
    }

    private companion object {
        val FRAME: Duration = Duration.ofMillis(16)
        val TILT = Tilt(0.25f, 0f)
        const val DISH = 1L
    }
}
