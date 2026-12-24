# Политика конфиденциальности приложения «Дорогой дневник»

Действует с 23 декабря 2026 года. Приложение: «Дорогой дневник» (раньше — Kcal AI, `n7.kcalai`) для Android и iOS.

## Коротко

Регистрации нет. Дневник питания, цели, вес и переписка с персонажами хранятся только на телефоне. Заведённый вами продукт уходит в общую базу, только если вы согласитесь на предложение Яйца. Если вы сами предложите еду телефону рядом, одна запись уйдёт напрямую на него, по вашей Wi-Fi сети, минуя наши серверы. Мы не продаём данные, не показываем рекламу и не передаём ваш дневник никому.

На Android 16 и новее системный ассистент телефона (например, Gemini) может прочитать записи дневника за один день: еду, граммы и калории. Это происходит, только когда вы сами его об этом просите. Android даёт такой доступ лишь встроенным ассистентам, обычным приложениям его не дают. Записать что-то в дневник или прочитать остальное ассистент не может. С полученным ответом он поступает по своей политике конфиденциальности.

## Что хранится на устройстве

- записи дневника: продукты, граммы, время, калории и БЖУ;
- дневная цель, вес тела, заведённые вами продукты;
- прогулки по беговой дорожке: время, расстояние, шаги, скорость и калории;
- история выбора в подсказках: по ней приложение учится предлагать ваши обычные продукты и порции. Обучение идёт на телефоне;
- имя, если вы назвали его персонажам, и пол, если вы указали его в помощнике цели: по ним персонажи обращаются к вам и правильно склоняют слова;
- сообщения персонажей и отметка, что вы их видели: по ним персонажи не повторяются и пишут реже, если вы не отвечаете;
- кадры последних пяти съёмок этикеток вместе с распознанным текстом. Они нужны, чтобы разбирать ошибки распознавания, лежат во внутренней памяти приложения, никуда не отправляются и не попадают в резервную копию.

Если на телефоне включено резервное копирование Android, система может сохранить дневник, цели, продукты и переписку с персонажами в вашем аккаунте Google по своим правилам. Кадры этикеток в копию не входят.

Всё это удаляется вместе с приложением или кнопкой «Очистить данные» в настройках Android.

## Камера

Камера нужна для сканирования штрих-кодов и таблиц пищевой ценности. Изображение обрабатывается на телефоне, в интернет кадры не уходят. Без разрешения на камеру приложение работает, а штрих-код можно ввести цифрами.

## Уведомления

Яйцо, Масло и Зёрнышко пишут первыми, только если вы разрешили это в ленте («Пишите») и в настройках телефона. Сообщения собираются на телефоне по вашему дневнику — для этого ничего не отправляется в интернет. Отказаться можно ответом «Не надо» в ленте или в настройках уведомлений Android.

## Датчик движения

Пока дневник открыт на экране, приложение слушает акселерометр, чтобы заметить, что телефон тряхнули, — тогда у персонажей кружится голова. Показания не сохраняются и никуда не отправляются.

## Шаги

Если вы ответите «Считай» на вопрос Зёрнышка про шаги и разрешите «Физическую активность», приложение включает запись шагов телефона через Recording API сервисов Google Play. Шаги считает датчик телефона, хранятся они на самом телефоне (не дольше десяти дней), без входа в аккаунт Google; приложение читает из этой записи **только число шагов**. Шаги показываются в приложении и на вашей странице дневника в браузере и складываются с шагами беговой дорожки в одну дневную цель; за время прогулки по дорожке шаги телефона не считаются, чтобы не посчитать их дважды. Health Connect приложение не использует.

Шаги не отправляются на наш сервер или третьим лицам, не продаются, не используются для рекламы и ни для чего, кроме показа ваших шагов вам. Отключить подсчёт можно в любой момент, отозвав разрешение «Физическая активность» в настройках Android, — приложение продолжит работать, шаги будут считаться только по беговой дорожке.

## Беговая дорожка (Bluetooth)

Если вы подключите беговую дорожку — в окошке шагов или словом «дорожка», — приложение один раз попросит выбрать её в системном окне Android и разрешить подключение к устройствам рядом (Bluetooth). Дальше система сама сообщает приложению, что выбранная дорожка включилась рядом, и приложение подключается только к ней — других устройств оно не ищет, местоположение не нужно. С дорожки читаются скорость, пройденное расстояние, время и калории по стандарту фитнес-оборудования (FTMS); из них приложение считает шаги и сохраняет прогулки на телефоне. Эти данные никуда не отправляются, кроме вашей страницы дневника в браузере. Отказаться можно, отозвав разрешение «Устройства поблизости» в настройках Android, — приложение перестанет подключаться к дорожке.

## Что уходит в интернет

- **Open Food Facts.** Если штрих-кода нет в справочнике на телефоне, приложение запрашивает его в открытой базе Open Food Facts (world.openfoodfacts.org). Отправляется только номер штрих-кода. Как любой веб-сервер, Open Food Facts видит IP-адрес запроса; его политика — https://world.openfoodfacts.org/privacy.
- **ВкусВилл.** Одновременно с Open Food Facts номер штрих-кода запрашивается в каталоге ВкусВилла (mcp.vkusvill.ru): его ответ нужен, если в Open Food Facts нет калорийности товара. Отправляется только номер штрих-кода. Как любой веб-сервер, ВкусВилл видит IP-адрес запроса.
- **Google ML Kit.** Сканер штрих-кодов построен на ML Kit от Google, как и нейросеть Gemini Nano, которая на поддерживающих её телефонах разбирает непонятые фразы, отвечает на вопросы о дневнике и помогает прочитать этикетку. Распознавание и нейросеть работают на телефоне: ваши фразы, вопросы, дневник и кадры с камеры в интернет не уходят. Но ML Kit отправляет в Google технические сведения: модель устройства и версию Android, версию приложения, идентификатор установки (не привязан к человеку), время работы и коды ошибок. Google использует их для диагностики и не передаёт третьим лицам. Подробнее: https://developers.google.com/ml-kit/android-data-disclosure.

- **Сервер «Дорогого дневника».** Если штрих-кода нет в справочнике на телефоне, его номер сначала запрашивается у нашего сервера: там лежат продукты, которых нет в Open Food Facts. С этого же сервера приложение скачивает обновления справочника. Когда вы заводите продукт со штрих-кодом, Яйцо предлагает отправить его в общую базу, чтобы его находили и другие. Только если вы согласитесь, на сервер уходят штрих-код, название, калорийность, белки, жиры, углеводы и порция продукта. Ни дневник, ни имя, ни кадры с камеры на сервер не отправляются, и продукт не связан с вами или вашим устройством. Соединение шифруется (HTTPS). Сервер видит IP-адрес запроса и не хранит его вместе с продуктом. Присланные продукты разработчик проверяет и публикует, чтобы приложение находило их по штрих-коду у всех.

- **Телефон рядом.** Вы можете предложить еду человеку, который рядом с вами: его телефон приложение ищет в той же Wi-Fi сети (через Bonjour/mDNS — так же находятся принтеры и колонки). Пока эта возможность включена и дневник открыт на экране, ваш телефон объявляет в этой сети ваше имя — его видят все устройства сети. Когда вы отправляете предложение, на телефон рядом уходит название еды, граммы и её калорийность с БЖУ — напрямую, по вашей сети, **минуя наши серверы**; мы этого не видим и не храним. Ваш дневник при этом не отправляется: уходит только то, что вы набрали для другого человека. Получатель увидит предложение в своей ленте и сам решит, записывать его или нет — без его подтверждения в его дневник не попадает ничего. Так же и к вам: присланное соседом ждёт вашего тапа. Если общей сети нет, телефоны находят друг друга по Bluetooth: пока дневник открыт, ваш телефон объявляет по Bluetooth службу приложения и по запросу отдаёт ваше имя, а еда уходит напрямую на телефон рядом тем же набором данных. Bluetooth приложение просит один раз — вместе с доступом к сети, когда вы делитесь едой или соглашаетесь на рассказ Зёрнышка о том, как это сделать; ищет оно только телефоны с этим приложением и не определяет местоположение. Без разрешения обмен идёт только через общую сеть.

- **Еда ссылкой.** Еду можно отправить и тому, кто не рядом: «ссылкой» открывает системное окно «Поделиться», и вы сами выбираете, куда уйдёт сообщение — мессенджер, почта или другое приложение. В сообщении название еды, граммы и ссылка на i30mb1.github.io; в самой ссылке, после знака #, — ваше имя, название еды, граммы, калорийность с БЖУ и, если это ваше блюдо, его состав. Часть адреса после # браузер на сайт не отправляет: наш сайт и наши серверы этих данных не получают. Их видит тот, кому вы отправили сообщение, и приложение, через которое оно ушло, — по его правилам. Открытая ссылка ставит предложение в ленту получателя, и записать еду он решает сам. Себе отправленное не записывается.

- **Разрешение на локальную сеть (Android 17 и новее).** С Android 17 приложению нужно разрешение «Устройства поблизости» (доступ к локальной сети), чтобы отвечать телефону рядом и браузеру со страницей дневника. Приложение просит его только тогда, когда эти функции нужны вам: когда вы делитесь едой или соглашаетесь на вопрос Зёрнышка об этом, на «да» про дневник с компьютера или когда вы просите адрес страницы. Пока разрешения нет, телефон не объявляет себя в сети и не ищет соседей. Разрешение используется только для обмена внутри вашей сети, описанного выше, — ничего не уходит на наши серверы. Отозвать его можно в настройках Android: приложение продолжит работать, без соседей и страницы в браузере.

- **Дневник в браузере.** Пока дневник открыт на экране и телефон в Wi-Fi, телефон сам отдаёт страницу дневника по адресу в вашей домашней сети — его называет Зёрнышко. Открыть её может браузер в той же сети, но увидеть дневник — только тот, кого вы пустили: браузер показывает код, Яйцо спрашивает в ленте, пускать ли его, с тем же кодом, и без вашего согласия браузер не видит и не может записать ничего. Пущенному браузеру телефон отдаёт записи за любой день, итоги недели, цели, шаги, прогулки и рост и принимает от него новые записи и правки — напрямую, по вашей сети, **минуя наши серверы**; мы этого не видим и не храним. Соединение внутри сети не шифруется, поэтому пускайте только свои устройства. Пущенный браузер телефон помнит, пока на странице не нажмут «Выйти»; просьба остаётся в ленте вместе с ответом. Страница работает, пока дневник открыт на телефоне (экран при этом не гаснет), и ещё выбранное в её настройках время после того, как телефон убрали, — по умолчанию пять минут; дольше телефон сам приложение не держит. Всё, из чего собрана страница, — в том числе бумажный мир прогулки, — отдаёт сам телефон: страница не обращается ни к каким сторонним серверам и работает без интернета. Настройки вида прогулки браузер хранит у себя.

Больше приложение ничего не отправляет. Аналитики, рекламы и трекеров нет.

## На iPhone и iPad

Всё сказанное выше верно и для iOS, а отличается вот что:

- **Камера.** Штрих-код и этикетку читают средства самой iOS (Vision), кадры не сохраняются. Google ML Kit в версии для iOS нет, и в Google приложение ничего не отправляет.
- **Нейросеть.** Непонятые фразы и вопросы о дневнике разбирает модель Apple Intelligence на самом устройстве, если она включена. Фразы и дневник в интернет не уходят.
- **Шаги** приложение берёт у датчика движения iOS (Core Motion) после вашего «Считай» и системного разрешения «Движение и фитнес». Читается только число шагов; «Здоровье» (HealthKit) приложение не использует.
- **Резервная копия.** Если включена копия iCloud или копия на компьютере, система может сохранить в ней дневник, цели, продукты и переписку с персонажами по правилам Apple.
- **Разрешения** (камера, уведомления, движение, Bluetooth, локальная сеть) отзываются в «Настройках» iOS, в разделе приложения. Все данные удаляются вместе с приложением.

## Дети

Приложение не предназначено для детей младше 13 лет и не собирает о них данные.

## Изменения

Новая редакция появится на этой странице с новой датой вверху.

## Связь

Вопросы и запросы — в разделе Issues репозитория проекта: https://github.com/i30mb1/KcalAI/issues.

---

# “Дорогой дневник” (Dear Diary) Privacy Policy (English)

Effective December 23, 2026. App: “Дорогой дневник” (formerly Kcal AI, `n7.kcalai`) for Android and iOS.

There is no sign-up. Your food diary, goals and body weight are stored only on your device. A custom food goes to the shared database only if you accept the Egg's offer to send it. We do not sell data, show ads, or share your diary with anyone.

On Android 16 and later, the phone's system assistant (such as Gemini) can read the diary entries for a single day (foods, grams and calories), and only when you ask it to. Android grants this access only to built-in assistants, never to ordinary apps. The assistant cannot add anything to the diary or read anything else. What it does with the answer is governed by its own privacy policy.

**Stored on the device:** diary entries, daily goal, body weight, custom foods, and your suggestion choices (used for on-device personalization). The frames from your last five nutrition-label scans and their recognized text are also kept for diagnosing recognition errors. They stay in the app's internal storage, are never uploaded, and are excluded from backups. If Android backup is enabled, the system may back up your diary, goals and custom foods to your Google account. Uninstalling the app or clearing its data deletes everything.

**Camera:** used to scan barcodes and nutrition labels. Images are processed on the device and never uploaded. The app works without camera permission; you can type a barcode instead.

**Steps:** if you agree to the Grain's question about steps and grant the "Physical activity" permission, the app turns on the on-device step recording of Google Play services (Recording API). Steps are counted by the phone's sensor and kept on the phone (for up to ten days), without signing in to a Google account; the app reads **only the step count**. Steps are shown in the app and on your diary page in the browser and are added to treadmill steps toward one daily goal. The app does not use Health Connect. Steps are not sent to our server or to third parties, not sold, not used for advertising, and used for nothing but showing your steps to you. You can stop it at any time by revoking the "Physical activity" permission in Android settings; the app keeps working.

**Treadmill (Bluetooth):** if you connect a treadmill — in the steps window or by typing “дорожка” — you pick it once in the Android system dialog and allow connecting to nearby devices. The app then connects only to that treadmill when the system reports it nearby; it does not scan for other devices and does not need location. It reads speed, distance, time and calories (FTMS standard), computes steps and stores walks on the device. This data is not sent anywhere except your own diary page in the browser.

**Phone nearby and diary in the browser:** offers to a phone nearby and the diary page for a browser go directly over your Wi-Fi network, bypassing our servers; a browser sees nothing until you let it in from the feed. A browser you let in can see entries for any day, weekly totals, goals, steps, walks and height, and can add and edit entries. The page, including the paper walking world, is served entirely by the phone and contacts no third-party servers. If there is no shared network, phones find each other over Bluetooth: while the diary is open, your phone advertises the app's service over Bluetooth and shares your name on request, and the food goes directly to the phone nearby. The app asks for Bluetooth once, together with network access, when you share food or agree to the Grain's question about it; it only looks for phones running this app and does not determine location.

**Food by link:** "by link" opens the system share sheet and you choose where the message goes. It contains the food name, grams and a link to i30mb1.github.io; the link carries, after the # sign, your name, the food, grams, calories and macros, and the recipe if it is your own dish. Browsers never send the part after # to the site, so our site and servers do not receive it. The recipient and the app the message went through see it under that app's rules. Opening the link puts an offer in the recipient's feed, and they decide whether to log it. Sent food is not logged for you.

**Local network permission (Android 17+):** the app asks for the "Nearby devices" local network permission only when you want these features — sharing food or agreeing to the Grain's question about it, saying "yes" to the diary in the browser, or asking for the page address. Without it the phone neither announces itself on the network nor looks for neighbours. It is used only for the in-network exchange described above; nothing goes to our servers. You can revoke it in Android settings.

**Network:**

- *Open Food Facts.* When a barcode is not in the on-device database, only the barcode number is sent to Open Food Facts (world.openfoodfacts.org), which, like any web server, sees the request's IP address.
- *VkusVill.* At the same time as Open Food Facts, only the barcode number is sent to the VkusVill catalogue (mcp.vkusvill.ru), whose answer is used when Open Food Facts has no nutrition values for the product. Like any web server, VkusVill sees the request's IP address.
- *Google ML Kit.* The barcode scanner uses Google ML Kit, and so does Gemini Nano, the on-device model that, on phones that support it, parses phrases the search did not understand, answers questions about the diary and helps read nutrition labels. Scanning and the model run on the device: your phrases, questions, diary and camera frames do not leave it. But ML Kit sends Google device and app information, a per-installation identifier not tied to a person, performance metrics and error codes for diagnostics and analytics. This data is not shared with third parties. See https://developers.google.com/ml-kit/android-data-disclosure.

- *Our server.* When a barcode is not in the on-device database, its number is first looked up on our server, which holds products missing from Open Food Facts; the app also downloads database updates from it. When you add a food with a barcode, the Egg offers to send it to the shared database so others can find it. Only if you agree does the app upload the barcode, name, calories, protein, fat, carbs and serving size. Your diary, name and camera frames are never sent, and the product is not linked to you or your device. The connection is encrypted (HTTPS). The server sees the request's IP address and does not store it with the product. The developer reviews submitted products and publishes them so the app can find them by barcode for everyone.

Nothing else leaves the device. No analytics, ads or trackers.

**On iPhone and iPad** everything above applies, with these differences. Barcodes and labels are read by iOS itself (Vision) and frames are not saved; there is no Google ML Kit in the iOS app and it sends nothing to Google. Phrases the search did not understand and questions about the diary are handled on the device by Apple Intelligence, if it is turned on. Steps come from Core Motion after you answer "Count" and grant "Motion & Fitness"; only the step count is read, and HealthKit is not used. If iCloud or computer backup is enabled, the system may back up your diary, goals, foods and messages under Apple's rules. Permissions (camera, notifications, motion, Bluetooth, local network) can be revoked in iOS Settings; deleting the app deletes all its data.

**Children:** the app is not directed at children under 13.

**Contact:** https://github.com/i30mb1/KcalAI/issues
