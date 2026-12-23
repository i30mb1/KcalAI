package n7.kcalai.ios

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import n7.kcalai.feature.diary.LocalTilt
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.window.ComposeUIViewController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch
import n7.kcalai.assistant.AppleModelBridge
import n7.kcalai.feature.diary.DiaryRoute
import n7.kcalai.feature.diary.LocalScreenAwake
import n7.kcalai.feature.diary.LocalShareText
import n7.kcalai.feature.diary.ScreenAwake
import n7.kcalai.feature.diary.ShareText
import n7.kcalai.ui.KcalTheme
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.UserNotifications.UNNotificationDefaultActionIdentifier

/**
 * Приложение целиком: граф, экранная модель, фоновая работа и шторка.
 *
 * Живёт в Kotlin, а не в Swift: там всё это пришлось бы пересказывать заново
 * и следить, чтобы оно не разошлось с Android. Наружу торчит контроллер
 * и функции для `UIApplicationDelegate`.
 */
object KcalApp {

    private val container by lazy { AppContainer() }

    private val background by lazy { BackgroundWork(container) }

    /** Живёт весь процесс: персонажи ждут очереди дольше, чем открыт экран. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Сборка — общая с Android. Съёмок этикеток на iOS нет, и фоном ничего не уходит. */
    private val diary by lazy { container.diaryViewModel(assistant = container.assistant) }

    /**
     * Зовётся из `didFinishLaunching` — до его возврата: обработчики фоновых
     * задач система требует зарегистрировать именно там.
     *
     * @param model нейросеть Apple. `null` — на этом устройстве её нет,
     *        и экран живёт без неё. Передаётся здесь, до сборки экранной модели:
     *        дневник спрашивает про модель один раз.
     */
    fun onLaunch(model: AppleModelBridge?) {
        model?.let(container::useAppleModel)
        background.register()
        background.schedule()
        // «Приложение новое» — тот же общий код, что зовёт старт на Android.
        scope.launch { container.mascotRoutines.onLaunch() }
        // Нейросеть здесь системная, и рассказа «докачалось» нет — о вопросах дневнику говорят отдельно, один раз.
        container.assistant?.let { known -> scope.launch { if (known.ready()) container.mascotRoutines.tellAskDiary() } }
        // Итоги прогулок по дорожке — так же, как на Android.
        scope.launch { container.mascotRoutines.tellWalks() }
        scope.launch { container.mascotRoutines.announceTreadmill(container.treadmillFeed.live, treadmill.chosen) }
        // Знакомая беговая дорожка — iOS подключится к ней сама, когда её включат.
        treadmill.resume()
    }

    /** Беговая дорожка у iPhone — одна на процесс, в графе: её имя видит общий код. */
    private val treadmill get() = container.treadmill

    /**
     * Открыли ссылку с едой — Universal Link из оболочки. Предложение встанет в ленту; разбирает и проверяет
     * общий код, тот же, что на Android.
     */
    fun onOpenLink(url: String) = diary.onOpenLink(url)

    /** Человек открыл приложение: написанное теперь стоит в ленте, шторку пора освободить. */
    fun onForeground() {
        container.notifier.cancelAll()
        // Шаги предлагают на глазах у человека — тот же общий код, что на Android.
        scope.launch { container.mascotRoutines.offerSteps(container.iosSteps.available) }
    }

    /**
     * Нажатие в шторке — из `UNUserNotificationCenterDelegate` оболочки.
     *
     * «Записать» пишет еду, не открывая приложение, как на Android; тап по самому
     * сообщению открывает дневник, и персонаж знает, что его прочитали.
     *
     * @param done обязательно вызвать: иначе iOS считает обработку зависшей
     */
    fun onNotificationResponse(action: String, info: Map<Any?, *>, done: () -> Unit) {
        val extras = info.entries.mapNotNull { (key, value) -> (key as? String)?.let { it to value.toString() } }.toMap()
        when (action) {
            MascotNotifier.ACTION_LOG -> scope.launch {
                try {
                    container.mascotRoutines.logFromShade(extras)
                } finally {
                    done()
                }
            }
            UNNotificationDefaultActionIdentifier -> {
                extras[MascotNotifier.MESSAGE_ID]?.toLongOrNull()?.let(diary::onOpenedFromMessage)
                done()
            }
            else -> done()
        }
    }

    /**
     * Наклон — для блика на плёнке блюда; датчик слушается, только пока такая плашка на экране.
     *
     * Один поток на процесс, как на Android: холодный [phoneTilt] поднимал бы свой
     * `CMMotionManager` на 60 Гц в главной очереди на каждую видимую плашку блюда.
     */
    private val tilt = phoneTilt().shareIn(scope, SharingStarted.WhileSubscribed(5_000))

    fun viewController(): UIViewController = ComposeUIViewController {
        KcalTheme {
            // Тряску ловим, только пока дневник на экране: в кармане она — не игра.
            LaunchedEffect(Unit) {
                phoneShakes().collect { diary.onPhoneShaken() }
            }
            // «Пишите» в ответ Зёрнышку: спрашиваем систему, ответ уходит обратно в дневник.
            LaunchedEffect(Unit) {
                diary.notificationRequests.collect {
                    diary.onNotificationsResult(container.notifier.requestPermission())
                }
            }
            // «Считай» Зёрнышку или «шаги»: системный вопрос «Движение и фитнес», ответ — обратно в дневник.
            LaunchedEffect(Unit) {
                diary.stepsRequests.collect { diary.onStepsResult(container.iosSteps.request()) }
            }
            // Домашняя сеть: отдельного разрешения в коде у iOS нет — она спрашивает сама при первом обращении
            // (NSLocalNetworkUsageDescription), поэтому «можно». Bluetooth для соседа без общей сети — окном iOS, один раз.
            LaunchedEffect(Unit) {
                diary.localNetworkRequests.collect {
                    container.bleLink.request()
                    diary.onLocalNetworkResult(true)
                }
            }
            // «Подключить» Зёрнышку или «дорожка»: ищем дорожку рядом, итог — обратно в дневник.
            LaunchedEffect(Unit) {
                diary.treadmillRequests.collect { diary.onTreadmillResult(treadmill.choose()) }
            }
            // Браузер на связи со страницей дневника — таймер простоя не гасит экран.
            CompositionLocalProvider(
                LocalScreenAwake provides ScreenAwake { on -> UIApplication.sharedApplication.idleTimerDisabled = on },
                // Адрес страницы дневника — себе в мессенджер, через лист «Поделиться».
                LocalShareText provides ShareText(::shareText),
                LocalTilt provides tilt,
            ) {
                DiaryRoute(viewModel = diary)
            }
        }
    }
}

/**
 * Лист «Поделиться» поверх того, что сейчас на экране.
 *
 * На iPad это всплывающее окно, и без точки привязки UIKit роняет приложение. Привязка — середина экрана,
 * без стрелки: просят поделиться из разных мест, и окно посередине одинаково понятно отовсюду.
 */
@OptIn(ExperimentalForeignApi::class)
private fun shareText(text: String) {
    var top = UIApplication.sharedApplication.keyWindow?.rootViewController ?: return
    while (true) top = top.presentedViewController ?: break
    val host = top
    val sheet = UIActivityViewController(activityItems = listOf(text), applicationActivities = null)
    sheet.popoverPresentationController?.let { popover ->
        popover.sourceView = host.view
        popover.sourceRect = host.view.bounds.useContents { CGRectMake(size.width / 2, size.height / 2, 0.0, 0.0) }
        popover.permittedArrowDirections = 0uL
    }
    host.presentViewController(sheet, animated = true, completion = null)
}
