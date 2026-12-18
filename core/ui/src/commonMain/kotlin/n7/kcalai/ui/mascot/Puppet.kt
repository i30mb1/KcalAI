package n7.kcalai.ui.mascot

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatorMutex
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import n7.kcalai.model.Mascot

/** Что персонаж умеет сделать. Каждое — конечное: сыграл и вернулся в покой. */
enum class MascotAct {
    /** Желейная тряска от тычка. */
    SHAKE,

    /** Прыжок с приседанием и растяжкой. */
    HOP,

    /** Кивок: «записал». */
    NOD,

    /** Фирменный трюк: Яйцо крутит сальто, Масло скользит, Зёрнышко делает кульбит с искрами. */
    TRICK,

    /** Голова кружится. */
    DIZZY,

    /** Зевок с потягиванием. */
    YAWN,

    /** Вздрогнул и подскочил: разбудили. */
    STARTLE,

    /** Два прыжка и искры. */
    CELEBRATE,

    /** Отвернулся и дуется. */
    SULK,
}

/**
 * Как тело стоит относительно покоя: в покое всё по нулям.
 *
 * @param turn 0 — лицом к человеку, −2 — спиной
 */
private class BodyPose(
    val tilt: Float = 0f,
    val squash: Float = 0f,
    val hop: Float = 0f,
    val slide: Float = 0f,
    val spin: Float = 0f,
    val turn: Float = 0f,
) {
    val atRest: Boolean
        get() = listOf(tilt / 90, squash, hop, slide, spin / 90, turn).all { abs(it) < 0.005f }
}

/** Остаток прерванного движения: поза, в которой застали, и сколько от неё ещё не ушло. */
private class Leftover(val pose: BodyPose) {
    var share by mutableFloatStateOf(1f)
}

/** Переход от лица к лицу. */
private class Morph(val from: FaceShape, val to: FaceShape) {
    var progress by mutableFloatStateOf(0f)
    val shape: FaceShape get() = if (progress == 1f) to else from.mix(to, progress)
}

/**
 * Кукла одного персонажа: всё, что в нём сейчас движется.
 *
 * Состояние вынесено из рисунка, чтобы им управляла сцена: она знает, где палец,
 * что записали и не пора ли спать. Рисунок только читает значения и перерисовывается —
 * без перекомпоновки экрана.
 *
 * Действия идут по одному: новое прерывает прошлое и начинается сразу, а то, что
 * прерванное не доиграло, плавно уходит само — см. [live]. Дыхание, взмахи, взгляд
 * и моргание живут отдельно и с действиями не спорят.
 */
@Stable
class MascotPuppet internal constructor(val mascot: Mascot) {

    internal val shake = Animatable(1f)
    internal val breath = Animatable(0f)
    internal val wave = Animatable(0f)
    internal val hop = Animatable(0f)
    internal val squash = Animatable(0f)
    internal val spin = Animatable(0f)
    internal val slide = Animatable(0f)
    internal val turn = Animatable(1f)
    internal val wobble = Animatable(1f)

    /** Куда тянется за рукой, пока гладят: −1 — влево, 1 — вправо. */
    private val lean = Animatable(0f)

    internal val blinking = Animatable(0f)
    internal val gaze = Animatable(Offset.Zero, Offset.VectorConverter)
    internal val emoteProgress = Animatable(1f)

    private val expression = MutableStateFlow(MascotFace.CALM)

    /** Какое у него сейчас лицо. На рисунке оно к этому лицу ещё перетекает — см. [faceShape]. */
    var face: MascotFace
        get() = expression.value
        private set(value) {
            expression.value = value
        }

    private var morph by mutableStateOf(faceShape(mascot.art.face, MascotFace.CALM).let { Morph(it, it) })

    private val interrupted = MutableStateFlow(Leftover(BodyPose()))
    private var leftover by mutableStateOf(interrupted.value)

    /** Где рука, которая гладит; `null` — убрали. */
    private val hand = MutableStateFlow<Float?>(null)
    private val purrs = MutableStateFlow(0)

    /** Гладят ли его прямо сейчас. Руку убрали — уже нет, хотя доволен он ещё миг. */
    var petted = false
        private set

    /** Что вылетает из персонажа. */
    var emote: Emote? by mutableStateOf(null)
        private set

    /** К какому лицу персонаж возвращается после действия: спит он или бодрствует. */
    private var rest: MascotFace by mutableStateOf(MascotFace.CALM)

    val asleep: Boolean get() = rest == MascotFace.ASLEEP

    private val acting = MutatorMutex()

    // --- Что на рисунке: движение действия и остаток прерванного ----------------------------

    /** Тряска — затухающая синусоида по прогрессу 0→1, головокружение — медленнее и шире. */
    private val shaken: Float
        get() = sin(shake.value * PI * SHAKE_SWINGS).toFloat() * SHAKE_DEGREES * (1f - shake.value)
    private val wobbled: Float
        get() = sin(wobble.value * PI * WOBBLE_SWINGS).toFloat() * WOBBLE_DEGREES * (1f - wobble.value)

    internal val tilted: Float
        get() = shaken + wobbled + lean.value * LEAN_DEGREES + leftover.pose.tilt * leftover.share
    internal val squashed: Float
        get() = abs(shaken) / 120f + squash.value + leftover.pose.squash * leftover.share
    internal val hopped: Float get() = hop.value + leftover.pose.hop * leftover.share
    internal val slid: Float get() = slide.value + lean.value * LEAN_SLIDE + leftover.pose.slide * leftover.share
    internal val spun: Float get() = spin.value + leftover.pose.spin * leftover.share
    internal val turned: Float get() = turn.value + leftover.pose.turn * leftover.share

    internal fun faceShape(): FaceShape = morph.shape

    /**
     * Плавность: лицо перетекает к новому, остаток прерванного движения уходит.
     *
     * Крутится, пока персонаж на экране, но кадров просит, только когда есть что
     * доводить: в покое оба ждут.
     */
    internal suspend fun live(): Unit = coroutineScope {
        launch {
            var last = MascotFace.CALM
            expression.collectLatest { next ->
                val to = faceShape(mascot.art.face, next)
                val ms = morphMs(last, next)
                last = next
                if (morph.shape.distanceTo(to) == 0f && morph.shape.blush == to.blush) return@collectLatest
                val started = Morph(morph.shape, to)
                morph = started
                animate(0f, 1f, animationSpec = tween(ms, easing = FastOutSlowInEasing)) { value, _ -> started.progress = value }
            }
        }
        launch {
            interrupted.collectLatest { rest ->
                if (rest.pose.atRest) return@collectLatest
                animate(1f, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = 260f)) { value, _ -> rest.share = value }
            }
        }
    }

    /** Засыпает и довольно открывает глаза медленно, остальное — живо. */
    private fun morphMs(from: MascotFace, to: MascotFace): Int = when {
        to == MascotFace.ASLEEP -> 420
        from == MascotFace.BLISS && to == MascotFace.CALM -> 340
        else -> 130
    }

    suspend fun play(act: MascotAct) = acting.mutate {
        try {
            perform(act)
        } finally {
            withContext(NonCancellable) { settle() }
        }
    }

    /**
     * Его держат пальцем: лицо [face], пока не отпустят, а у испуганного — капля у виска.
     *
     * Длится сколько угодно, но кадров не стоит: ничего не анимирует, просто держит
     * лицо. Отпустили — сцена отменяет держание или запускает следующее действие.
     */
    suspend fun hold(face: MascotFace): Nothing = acting.mutate {
        try {
            this.face = face
            emote = if (face == MascotFace.WORRIED) Emote.DROP else null
            emoteProgress.snapTo(0f)
            awaitCancellation()
        } finally {
            withContext(NonCancellable) { settle() }
        }
    }

    /** Рука на нём, вот здесь: −1 — у левого края, 1 — у правого. */
    fun stroke(at: Float) {
        hand.value = at.coerceIn(-1f, 1f)
    }

    /** Руку убрали. */
    fun letGo() {
        hand.value = null
    }

    /** Ещё одно сердечко: гладят и гладят. */
    fun purr() {
        purrs.value++
    }

    /**
     * Гладят: жмурится, краснеет и тянется за рукой, пока её не уберут, — и ещё миг после.
     *
     * Масло при этом подтаивает, остальные вытягиваются навстречу. Как и [hold],
     * длится сколько угодно, но на неподвижную руку кадров не тратит.
     */
    suspend fun pet() = acting.mutate {
        try {
            petted = true
            face = MascotFace.BLISS
            coroutineScope {
                val hearts = launch { purrs.collectLatest { withEmote(Emote.HEART, HEART_MS) {} } }
                val nuzzling = launch {
                    launch { squash.animateTo(if (mascot == Mascot.BUTTER) 0.18f else -0.05f, tween(400)) }
                    hand.filterNotNull().collectLatest { lean.animateTo(it, spring(dampingRatio = 0.7f, stiffness = 120f)) }
                }
                hand.first { it == null }
                petted = false
                nuzzling.cancelAndJoin()
                launch { lean.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 120f)) }
                launch { squash.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 200f)) }
                delay(HEART_MS.toLong())
                hearts.cancel()
            }
        } finally {
            petted = false
            withContext(NonCancellable) { settle() }
        }
    }

    /** Засыпает: глаза закрыты, «з-з-з» уплывают и замирают лесенкой. */
    suspend fun sleep() = acting.mutate {
        withContext(NonCancellable) { settle() }
        rest = MascotFace.ASLEEP
        face = MascotFace.ASLEEP
        emote = Emote.ZZZ
        emoteProgress.snapTo(0f)
        emoteProgress.animateTo(1f, tween(SLEEP_DRIFT_MS, easing = LinearEasing))
    }

    /** Просыпается. [startled] — разбудили касанием: вздрагивает. */
    suspend fun wake(startled: Boolean) {
        rest = MascotFace.CALM
        if (startled) {
            play(MascotAct.STARTLE)
        } else {
            acting.mutate { withContext(NonCancellable) { settle() } }
        }
    }

    /** Моргнуть. Закрытые и дугой глаза не моргают. */
    suspend fun blink() {
        if (face !in OPEN_EYED) return
        blinking.animateTo(1f, tween(BLINK_CLOSE_MS))
        blinking.animateTo(0f, tween(BLINK_OPEN_MS))
    }

    /** Посмотреть: [target] — направление, компоненты −1…1; ноль — прямо на человека. */
    suspend fun lookAt(target: Offset) {
        val length = hypot(target.x, target.y)
        val aim = if (length > 1f) target / length else target
        gaze.animateTo(aim, spring(dampingRatio = 0.85f, stiffness = 260f))
    }

    suspend fun breathe(times: Int) = breath.swing(times, mascot.art.breathMs)

    suspend fun wave(times: Int) = wave.swing(times, WAVE_MS)

    /** Стоит ли он неподвижно. Для тестов: после любого действия — да. */
    internal fun isStill(): Boolean =
        shake.value == 1f && hop.value == 0f && squash.value == 0f && spin.value == 0f &&
            slide.value == 0f && turn.value == 1f && wobble.value == 1f && lean.value == 0f

    private suspend fun perform(act: MascotAct) {
        when (act) {
            MascotAct.SHAKE -> {
                if (!asleep) face = MascotFace.HAPPY
                shake.snapTo(0f)
                shake.animateTo(1f, tween(SHAKE_MS, easing = LinearEasing))
            }
            MascotAct.HOP -> {
                face = MascotFace.HAPPY
                jump(1f)
            }
            MascotAct.NOD -> repeat(2) {
                squash.animateTo(0.09f, tween(120))
                squash.animateTo(0f, tween(140))
            }
            MascotAct.TRICK -> trick()
            MascotAct.DIZZY -> withEmote(Emote.STARS, DIZZY_MS) {
                face = MascotFace.DIZZY
                wobble.snapTo(0f)
                wobble.animateTo(1f, tween(DIZZY_MS, easing = LinearEasing))
            }
            MascotAct.YAWN -> {
                face = MascotFace.YAWN
                squash.animateTo(-0.09f, tween(450))
                delay(350)
                squash.animateTo(0f, tween(450))
            }
            MascotAct.STARTLE -> {
                face = MascotFace.SURPRISED
                squash.snapTo(-0.06f)
                hop.animateTo(0.35f, tween(120, easing = FastOutSlowInEasing))
                hop.animateTo(0f, tween(140, easing = FastOutLinearInEasing))
                squash.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 500f))
                delay(250)
            }
            MascotAct.CELEBRATE -> withEmote(Emote.SPARKLES, 1_200) {
                face = MascotFace.HAPPY
                jump(1f)
                jump(0.7f)
            }
            MascotAct.SULK -> {
                face = MascotFace.GRUMPY
                turn.animateTo(-1f, tween(220))
                delay(1_500)
                turn.animateTo(1f, tween(220))
            }
        }
    }

    /** Трюк у каждого свой: так их и различают, не глядя на цвет. */
    private suspend fun trick() {
        when (mascot) {
            Mascot.EGG -> {
                face = MascotFace.HAPPY
                coroutineScope {
                    launch { spin.animateTo(360f, tween(560, easing = FastOutSlowInEasing)) }
                    jump(1.2f)
                }
            }
            Mascot.BUTTER -> {
                face = MascotFace.BLISS
                slide.animateTo(-1f, tween(260))
                coroutineScope {
                    launch { spin.animateTo(-8f, tween(300)) }
                    slide.animateTo(1f, tween(380))
                }
                coroutineScope {
                    launch { spin.animateTo(0f, tween(240)) }
                    slide.animateTo(0f, tween(240))
                }
            }
            Mascot.GRAIN -> withEmote(Emote.SPARKLES, 900) {
                face = MascotFace.HAPPY
                coroutineScope {
                    launch { spin.animateTo(-360f, tween(560, easing = FastOutSlowInEasing)) }
                    jump(1.4f)
                }
            }
        }
    }

    /** Присел, взлетел вытянувшись, упал и пружинит. */
    private suspend fun jump(height: Float) {
        squash.animateTo(0.12f, tween(90))
        coroutineScope {
            launch {
                squash.animateTo(-0.1f, tween(120))
                squash.animateTo(0f, tween(160))
            }
            hop.animateTo(height, tween(220, easing = FastOutSlowInEasing))
        }
        hop.animateTo(0f, tween(200, easing = FastOutLinearInEasing))
        squash.snapTo(0.14f)
        squash.animateTo(0f, spring(dampingRatio = 0.35f, stiffness = 400f))
    }

    private suspend fun withEmote(kind: Emote, durationMs: Int, body: suspend () -> Unit) = coroutineScope {
        emote = kind
        emoteProgress.snapTo(0f)
        launch { emoteProgress.animateTo(1f, tween(durationMs, easing = LinearEasing)) }
        body()
    }

    /**
     * Покой: тело на месте, лицо — к своему обычному, спящий снова спит.
     *
     * Где застали, там на рисунке и останется: поза уходит в остаток, а его доводит [live].
     */
    private suspend fun settle() {
        leftover = Leftover(BodyPose(tilted, squashed, hopped, slid, shortWay(spun), turned - 1f))
        interrupted.value = leftover
        shake.snapTo(1f)
        hop.snapTo(0f)
        squash.snapTo(0f)
        spin.snapTo(0f)
        slide.snapTo(0f)
        turn.snapTo(1f)
        wobble.snapTo(1f)
        lean.snapTo(0f)
        face = rest
        emote = if (asleep) Emote.ZZZ else null
        emoteProgress.snapTo(1f)
    }

    /** Полный оборот — это уже на ногах, а докручиваться ближе туда, куда ближе. */
    private fun shortWay(degrees: Float): Float = degrees.mod(360f).let { if (it > 180f) it - 360f else it }

    private companion object {
        const val SHAKE_SWINGS = 5
        const val SHAKE_DEGREES = 11f
        const val WOBBLE_SWINGS = 4
        const val WOBBLE_DEGREES = 14f

        /** Насколько наклоняется и сдвигается к руке. */
        const val LEAN_DEGREES = 7f
        const val LEAN_SLIDE = 0.15f
        const val HEART_MS = 900
        const val SHAKE_MS = 620
        const val DIZZY_MS = 1_600
        const val WAVE_MS = 550
        const val SLEEP_DRIFT_MS = 2_600
        const val BLINK_CLOSE_MS = 70
        const val BLINK_OPEN_MS = 100

        /** Лица с открытыми глазами-точками: только они и моргают. */
        val OPEN_EYED = setOf(MascotFace.CALM, MascotFace.SURPRISED, MascotFace.WORRIED, MascotFace.GRUMPY)
    }
}

@Composable
fun rememberMascotPuppet(mascot: Mascot): MascotPuppet = remember(mascot) { MascotPuppet(mascot) }

/** Туда и обратно [times] раз — и в покой. */
private suspend fun Animatable<Float, *>.swing(times: Int, halfMs: Int) {
    repeat(times) {
        animateTo(1f, tween(halfMs, easing = FastOutSlowInEasing))
        animateTo(0f, tween(halfMs, easing = FastOutSlowInEasing))
    }
}
