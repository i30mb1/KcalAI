package n7.kcalai.smoke

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Приложение само говорит системе, когда дневник прочитан и нарисован.
 *
 * Без этого время запуска считается до первого кадра, а он у нас пустой: экран не рисует
 * ничего, пока не ответила база. Цифра выходит красивая и ни о чём.
 */
@RunWith(AndroidJUnit4::class)
class StartupReportedTest {

    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    @Test
    fun readyDiaryIsReported() {
        device.wakeUp()
        device.executeShellCommand("am force-stop $APP")
        device.executeShellCommand("logcat -c")
        device.executeShellCommand("am start -W -n $APP/n7.kcalai.MainActivity")
        val until = SystemClock.uptimeMillis() + READY_MS
        while (SystemClock.uptimeMillis() < until && !reported()) SystemClock.sleep(POLL_MS)
        assertTrue("запуск прошёл, а о готовой ленте система не узнала", reported())
    }

    private fun reported(): Boolean =
        "Fully drawn $APP/" in device.executeShellCommand("logcat -d -s ActivityTaskManager:I")

    private companion object {
        const val APP = "n7.kcalai.minified"
        const val READY_MS = 20_000L
        const val POLL_MS = 200L
    }
}
