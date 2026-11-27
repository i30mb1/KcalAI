package n7.kcalai.model

import kotlin.math.exp

/**
 * Наклон телефона для блика на плёнке блюда: x и y от −1 до 1, ноль — как телефон держат обычно.
 */
data class Tilt(val x: Float, val y: Float) {
    companion object {
        val FLAT = Tilt(0f, 0f)
    }
}

/**
 * Наклон из силы тяжести — общий для платформ: они дают только показания датчика (м/с², оси как на Android).
 *
 * Ноль — не «лежит ровно», а то, как телефон держат сейчас: держат его по-разному, и блик стоял бы
 * у края. Поэтому «ровно» медленно подтягивается за рукой ([settleMs]), а наклон считается от него и
 * сглажен ([followMs]): повернул телефон — блик проехал, держишь — через пару секунд он снова в середине.
 *
 * @param range сколько м/с² по оси — наклон до края (≈ 3,5 — это градусов двадцать)
 */
class TiltFilter(
    private val range: Float = 3.5f,
    private val followMs: Float = 70f,
    private val settleMs: Float = 1_200f,
) {
    private var baseX = 0f
    private var baseY = 0f
    private var x = 0f
    private var y = 0f
    private var lastMs: Long? = null

    fun onSample(gx: Float, gy: Float, atMs: Long): Tilt {
        val previous = lastMs
        lastMs = atMs
        if (previous == null) {
            baseX = gx
            baseY = gy
            return Tilt.FLAT
        }
        val dt = (atMs - previous).coerceAtLeast(0).toFloat()
        val settle = 1f - exp(-dt / settleMs)
        val follow = 1f - exp(-dt / followMs)
        baseX += (gx - baseX) * settle
        baseY += (gy - baseY) * settle
        x += (gx - baseX - x) * follow
        y += (gy - baseY - y) * follow
        return Tilt((x / range).coerceIn(-1f, 1f), (y / range).coerceIn(-1f, 1f))
    }
}
