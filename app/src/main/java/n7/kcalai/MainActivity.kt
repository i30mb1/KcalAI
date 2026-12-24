package n7.kcalai

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.SharingStarted
import n7.kcalai.shake.phoneTilt
import n7.kcalai.feature.diary.LocalTilt
import n7.kcalai.walk.RecordedSteps
import n7.kcalai.nearby.LOCAL_NETWORK_PERMISSION
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothAdapter
import android.annotation.SuppressLint
import n7.kcalai.walk.TreadmillGatt
import androidx.activity.result.IntentSenderRequest
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.ReportDrawnAfter
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.launch
import n7.kcalai.feature.diary.DiaryRoute
import n7.kcalai.feature.diary.LocalScreenAwake
import n7.kcalai.feature.diary.LocalShareText
import n7.kcalai.feature.diary.ScreenAwake
import n7.kcalai.feature.diary.ShareText
import n7.kcalai.feature.diary.DiaryViewModel
import n7.kcalai.feature.diary.parseEntrance
import n7.kcalai.feature.scanner.LocalLabelVision
import androidx.compose.runtime.CompositionLocalProvider
import n7.kcalai.notify.MascotNotifier
import n7.kcalai.shake.phoneShakes
import n7.kcalai.ui.KcalTheme
import n7.kcalai.widget.DiaryWidget
import n7.kcalai.work.ContributionWorker
import n7.kcalai.work.ScanUploadWorker

class MainActivity : ComponentActivity() {

    private val container get() = (application as KcalApp).container

    /**
     * Экранная модель — у активности, а не внутри экрана: по её просьбе активность
     * спрашивает у телефона разрешение на уведомления и отдаёт ей ответ.
     */
    private val diary: DiaryViewModel by viewModels {
        viewModelFactory {
            initializer {
                // Сборка — общая с iOS. Своё здесь только WorkManager: у разработчика он шлёт
                // сам, когда появится сеть; у людей отправить предлагает Яйцо.
                container.diaryViewModel(
                    assistant = container.assistant,
                    onContributionQueued = { if (container.silentUploads) ContributionWorker.enqueue(applicationContext) },
                    onScanFinished = { if (container.silentUploads) ScanUploadWorker.enqueue(applicationContext) },
                )
            }
        }
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        diary.onNotificationsResult(granted)
    }

    private val treadmill get() = container.treadmillCompanion

    /** Выбор дорожки идёт — ответ Зёрнышку даётся один раз, даже если система сообщит о нём дважды. */
    private var choosingTreadmill = false

    private val treadmillChooser = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        treadmill.onChooserResult(result.resultCode == RESULT_OK, result.data)?.let(::treadmillReady)
    }

    private val askBluetooth = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) bluetoothOn() else treadmillReady(false)
    }

    private val turnOnBluetooth = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (bluetoothEnabled()) chooseTreadmill() else treadmillReady(false)
    }

    /** «Физическая активность» — для записи шагов телефона: разрешили — запись включается. */
    private val askActivity = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) lifecycleScope.launch { container.recordedSteps.start() }
        diary.onStepsResult(granted)
    }

    /** Домашняя сеть (Android 17): страница дневника и обмен едой с соседом. Ответ — в дневник. */
    /** Домашняя сеть и Bluetooth для соседей — одним окном «Устройства поблизости»: в ответ — можно ли хоть одним путём. */
    private val askLocalNetwork = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        diary.onLocalNetworkResult(results.values.any { it } || container.bleLink.allowed())
    }

    private fun requestNearby() {
        val ble = container.bleLink.permissionsToAsk()
        if (ble.isNotEmpty()) container.bleLink.markAsked()
        askLocalNetwork.launch((listOf(LOCAL_NETWORK_PERMISSION) + ble).toTypedArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                diary.notificationRequests.collect { requestNotifications() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                diary.treadmillRequests.collect { requestTreadmill() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                diary.stepsRequests.collect { requestSteps() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                diary.localNetworkRequests.collect { requestNearby() }
            }
        }
        lifecycleScope.launch {
            // Шаги предлагают на глазах у человека, пока дневник на экране.
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                container.mascotRoutines.offerSteps(container.recordedSteps.available)
            }
        }
        lifecycleScope.launch {
            // Тряску ловим, только пока дневник на экране: в кармане она — не игра.
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                phoneShakes(this@MainActivity).collect { diary.onPhoneShaken() }
            }
        }
        // При пересоздании активности тот же intent приходит снова — это не новый тап.
        if (savedInstanceState == null) opened(intent)

        // Наклон — для блика на плёнке блюда; датчик слушается, только пока такая плашка на экране,
        // и один на все плашки: без общего потока каждая заводила бы свой.
        val tilt = phoneTilt(this).shareIn(lifecycleScope, SharingStarted.WhileSubscribed())
        setContent {
            // Запуск закончен, когда дневник прочитан: первый кадр пустой, и мерить по нему нечего.
            ReportDrawnAfter { diary.state.first { it.loaded } }
            KcalTheme {
                // Нейросеть читает этикетку, когда камера застряла, — если она есть на телефоне.
                CompositionLocalProvider(
                    LocalLabelVision provides container.labelVision,
                    // Браузер на связи со страницей дневника — окно не даёт экрану гаснуть.
                    LocalScreenAwake provides screenAwake,
                    // Адрес страницы дневника — себе в мессенджер, через системное окно выбора.
                    LocalShareText provides shareText,
                    LocalTilt provides tilt,
                ) {
                    // Отладка разбора этикетки — инструмент разработчика.
                    DiaryRoute(labelDebug = BuildConfig.DEBUG, viewModel = diary)
                }
            }
        }
    }

    private val screenAwake = ScreenAwake { on ->
        if (on) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private val shareText = ShareText { text ->
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, null))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opened(intent)
    }

    private fun opened(intent: Intent) {
        openedFromNotification(intent)
        // Еда ссылкой: предложение встанет в ленту. Разбирает и проверяет общий код.
        intent.dataString?.let(diary::onOpenLink)
        // С виджета. Из «недавних» приходит тот же intent, но человек уже ничего не нажимал.
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            parseEntrance(intent.getStringExtra(DiaryWidget.EXTRA_ENTRANCE))?.let(diary::onEnter)
        }
    }

    override fun onResume() {
        super.onResume()
        // Всё, что писали персонажи, теперь стоит в ленте: шторку пора освободить.
        MascotNotifier(this).cancelAll()
    }

    /** Открыто тапом по сообщению персонажа — пусть он знает, что его прочитали. */
    private fun openedFromNotification(intent: Intent) {
        val messageId = intent.getLongExtra(MascotNotifier.EXTRA_MESSAGE_ID, 0)
        if (messageId > 0) diary.onOpenedFromMessage(messageId)
        intent.removeExtra(MascotNotifier.EXTRA_MESSAGE_ID)
    }

    /** «Считай» Зёрнышку или слово «шаги»: спросить «Физическую активность». Нет шагомера — шагов не будет. */
    private fun requestSteps() {
        val recorded = container.recordedSteps
        if (recorded.available && !recorded.permitted) askActivity.launch(RecordedSteps.PERMISSION) else diary.onStepsResult(recorded.available)
    }

    /**
     * «Подключить» Зёрнышку или слово «дорожка»: разрешение на Bluetooth, включить его, если выключен, —
     * и системный выбор дорожки. Каждый шаг спрашивает система, приложение только ведёт по ним.
     */
    private fun requestTreadmill() {
        if (!treadmill.supported) return diary.onTreadmillResult(false)
        choosingTreadmill = true
        if (TreadmillGatt.allowed(this)) bluetoothOn() else askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }

    @SuppressLint("MissingPermission")
    private fun bluetoothOn() {
        if (bluetoothEnabled()) chooseTreadmill() else turnOnBluetooth.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    }

    private fun bluetoothEnabled(): Boolean = getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true

    private fun chooseTreadmill() = treadmill.choose(
        onChooser = { sender -> treadmillChooser.launch(IntentSenderRequest.Builder(sender).build()) },
        onChosen = ::treadmillReady,
    )


    private fun treadmillReady(ready: Boolean) {
        if (!choosingTreadmill) return
        choosingTreadmill = false
        if (ready) container.startTreadmill()
        diary.onTreadmillResult(ready)
    }

    /**
     * На Android 13 и новее уведомления — разрешение, и его спрашивает система.
     * Ниже спрашивать нечего: есть только выключатель в настройках, и ответ — его положение.
     */
    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            diary.onNotificationsResult(NotificationManagerCompat.from(this).areNotificationsEnabled())
        }
    }
}
