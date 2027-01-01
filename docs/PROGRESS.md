# 01.01.2027 — полноэкранные редакторы, каталог и PDF

База `arcanum/landscape-layout-v2` — `0f30e61c6628dc101754bd80ca7f9e8004ad9c1c`, Arcanum 1.1.21 (44). Предыдущая рабочая среда после остановки сброшена, невнесённые в Git правки первого блока восстановлены из выполнявшихся изменений.

Убран отдельный Stop, обычное касание каталога и повторный свайп останавливают предпросмотр. Уход с карточки, сворачивание и ограничение длительности по-прежнему освобождают проигрыватель. Сердце и красный значок располагаются в общей строке карточки. Между названием тайм-кода и действиями добавлено 10 dp.

**Проверки.** `git diff --check` и UI-001 пройдены. Холодный Compose-прогон после восстановления среды завершился успешно (13 сценариев, включая жесты, границы карточки, редактор метки, смену защиты и реальный массовый выбор категории). Проверка на телефоне не выполнялась.

**Смена способа доступа.** Новый режим открывается непрозрачным экраном Activity с одним набором insets системных панелей и IME. Экран проверки текущего способа использует общую политику снимков. Переключатель «Разрешить скриншоты и запись экрана» одинаково действует на видимых экранах и окнах, включая блокировку. Сохранённый параметр и его безопасное значение по умолчанию не мигрируют. Скрытие недавних применяется в фоне. UI-001, проверка диффа и пять целевых проверок защиты на локальном стенде пройдены. Добавлен отдельный тест фактического маршрута MainActivity через переключатель и PIN.

**Полноразмерные редакторы.** «Добавить материалы» использует непрозрачный fullscreen host во всех разделах каталога. Решение применено к выбору аватара, редакторам и выбору страниц PDF, умным коллекциям, правилам и расширенным назначениям. Полноэкранный host убирает искусственные 76 dp и учитывает фактические системные панели, жестовые зоны и IME. Короткие подтверждения и предупреждения сохраняют компактный host. Статические проверки и тест геометрии оболочки PDF в альбомном окне пройдены. Остальные маршруты полноэкранных редакторов по отдельности не проверялись.

**Назначение.** Массовый и одиночный выбор категории используют постраничный список на всю доступную высоту и закреплённые действия. Расширенные назначения тегов, людей и коллекций используют тот же полноразмерный host. Добавлен сценарий через выделение карточки, поиск категории и сохранение результата.

**Объединение.** Выбор цели открыт на весь экран. Исходная и основная запись видны над поиском, строки показывают аватар или значок, число материалов, радиовыбор и красную обводку, где она задана каталогом. Действие закреплено внизу и доступно только после свежего расчёта и подтверждения. Существующие транзакции, идентификаторы, имена и правила переноса не менялись. UI-001 и проверка диффа пройдены, Сценарий через каталог тегов подтвердил перенос связей в выбранную запись и сохранение обычного статуса цели.

**PDF.** Панели просмотра расположены вне зоны страниц. Страницы измеряются по оставшемуся viewport с единым защитным отступом системных панелей и IME. Горизонтальный и вертикальный списки используют 8 dp, а горизонтальная страница сохраняет пропорции при вписывании. Геометрия поворота, масштаб, координаты текста и обрезка сохранены. Прошли 10 тестов геометрии, включая вписывание после поворота и обрезки. UI-001 и проверка диффа пройдены, приёмка реального PDF на устройстве открыта.

**Случайное видео.** Shuffle расположен слева от поиска. Главная, актёр и коллекция используют ту же выдачу с активными ограничениями. Выбор ищет от случайной позиции по rowid с возвратом к началу, без перемешивания всей выдачи, и проверяет локальный файл. План SQLite подтвердил проход по INTEGER PRIMARY KEY без временной сортировки. Корзина и несовместимые фильтры исключены. Room-сценарий подтвердил пересечение ограничений актёра, коллекции и тегов с проверкой доступности файла. Кнопку и открытие выбранного видео на телефоне предстоит проверить. UI-001 и проверка диффа пройдены.

**Второй целевой прогон.** Компиляция приложения и тестов прошла. JUnit XML подтвердил 23 успешных сценария из 24. Тест переключателя в MainActivity не дождался изменения настройки после касания на стенде Robolectric. Остальные пять сценариев входа и блокировки пройдены. Целевой повтор (1 из 1) через действие доступности видимого переключателя прошёл. Подтверждены запись параметра, вход в смену защиты после PIN, возврат к настройкам, ручная блокировка и защита окна в фоне. Физическое касание переключателя требует проверки на телефоне.

**Далее.** Провести приёмку на телефоне в портрете и альбоме с системной клавиатурой и панелями. Проверить реальные снимки при обоих положениях переключателя, навигацию полноэкранных редакторов, действия назначения и объединения, открытие случайного видео и PDF с поворотом, масштабированием, выделением текста и обрезкой. Lint, Full CI и APK в этом сеансе не запускались. Привязка тегов и людей к меткам отложена.

---

# 01.01.2027 — работа от версии 1.1.20 (43)

База рабочей ветки `arcanum/landscape-layout-v2` — `0a691288000debed43f0e88a6a4277b70de60a70`.

**Красные теги.** Панель предупреждений занимает ширину содержимого до 320 dp. Красный знак и кнопка закрытия закреплены над прокручиваемым списком. Каталог тегов, выбор тегов видео и «О файле» отмечают красные теги обводкой. Выбранный тег сохраняет прежние цвет, отметку и семантику выбора. Изменения схемы БД не нужны.

**Проверки.** Компиляция Android, UI-001, `git diff --check` и запросы на точной схеме SQLite v17 прошли. Первый прогон Robolectric подтвердил обычные и красные теги в портрете, два предупреждения и исчезновение значка в альбоме, прокрутку длинного списка с видимым закрытием. Проверка реального маршрута «действия видео → Теги → О файле → боковое меню» дошла до проверки компактности одиночного тега и выявила неоднозначность тестового селектора двух пунктов «Теги». Целевой повтор после уточнения селектора прошёл. Всего подтверждены четыре сценария Robolectric. Физическое устройство не проверялось.

**Миниатюры видео.** Извлечение в редакторе ждёт до 5 секунд, поздний результат отбрасывается, а одновременно заняты не более двух декодеров обложек. «Пересоздать миниатюру» пробует до трёх позиций только этого видео. Плеер передаёт готовый кадр своей видеоповерхности; при недоступности кадра можно выбрать фото из локальной медиатеки. Пользовательская обложка сохраняется в прежнем закрытом хранилище по явному сохранению и читается раньше автоматической. Исходные файлы не изменяются.

**Проверки обложек.** Компиляция Android, UI-001, тест возврата управления во время заблокированного нативного вызова и сценарий Robolectric «видео → Изменить миниатюру → ошибка → повтор → выбрать фото → сохранить → открыть заново» прошли. Проверены байты исходного файла и чтение сохранённой обложки новым экземпляром загрузчика. Захват подготовленной видеоповерхности и аппаратное декодирование длинного видео требуют телефона.

**Смена защиты.** В «Новый способ доступа» поля прокручиваются, а «Сохранить способ доступа» и «Отмена» остаются в нижней строке защищённого окна. Убрано повторное применение отступов. На экране входа по биометрии отпечаток расположен ближе к середине. Границы авторизации и системная защита экрана сохранены. Прошли 10 целевых тестов, включая нажатие «Отмена» над имитированной клавиатурой, геометрию биометрического входа и прежние переходы защиты. Системную биометрию и реальную клавиатуру на телефоне предстоит проверить.

**Финал MOVE.** Подготовленный пакет ожидает системного согласия до возврата фокуса в авторизованное окно. В фоне доступно нейтральное уведомление, если пользователь разрешил уведомления. Нажатие открывает ожидающую партию после авторизации и не передаёт URI или разрешение на удаление. Сохранён существующий одиночный запрос MediaStore на пакет заранее проверенных файлов и повторная проверка перед удалением. Пройдены 15 целевых проверок MOVE и фоновой очереди, включая открытие уведомления через PIN, одно применение согласия и точный набор из двух URI. Системное согласие и удаление через поставщик на физическом устройстве не проверялись.

**Ручные тайм-коды.** Подключена кнопка закладки со счётчиком в плеере и панель списка. Новая метка сохраняет одно точное время из плеера. Можно добавить необязательное название, переименовать метку и удалить её с подтверждением. Тап строки передаёт миллисекунды существующему точному seek. Список по текущему видео использует существующий `VideoMarkerEntity`. Прежние метки и их связи сохранены. В альбомном окне панель размещена справа, в портретном — в центре. Дополнительная шкала не добавлена.

**Проверка тайм-кодов.** Прошёл целевой `VideoPointMarkersTest`. Он использует панель и Room, проверяет добавление двух точек, переименование и удаление, точность передаваемой позиции, смену видео и повторное открытие базы с сохранённым прежним назначением. Реальный рендер и seek Media3, системная клавиатура и поворот открытой панели на телефоне остаются к проверке. Редактирование привязок тегов и людей в панели меток отложено, прежние привязки сохранены.

**Целевые классы.** `MaterialWarningTagTest`, `VideoCoverRecoveryTest`, `SecurityChangeLayoutTest`, `SecuritySurfaceTest`, `MoveCompletionTest`, `MainActivityMoveNoticeTest`, `GalleryBackgroundImportTest`, `VideoPointMarkersTest`. Проверки выполнялись локально через `:app:testDebugUnitTest --tests <класс>` с локальными SDK Robolectric. UI-001 проходит в `preBuild`.

**Продолжение.** Начать с реального плеера на двух тестовых видео: проверить переход к нескольким меткам, закрытие и автоскрытие, поворот с открытой панелью, смену видео и перезапуск. Затем при необходимости подключить выбор тегов и людей к редактору, сохраняя старые связи и красный статус. Отдельно проверить аппаратный кадр для обложки, ввод PIN и биометрию со штатной клавиатурой, а также системный MOVE с двумя одноразовыми файлами после сворачивания. Версия 1.1.20 (43) сохранена, APK не собирался. Итоговый lint в этом сеансе не запускался.

---

# 01.01.2027 — красные теги материалов

База `arcanum/landscape-layout-v2` — `10c1f2f4861fba7afbed7b5c3a63f692282a158b`, Arcanum 1.1.19 (42). Фильтр актёра и предупреждения сохранены отдельными коммитами.

В каталоге тегов при создании и редактировании доступен тип «Обычный» или «Красный». Для старых тегов обновление Room 16 → 17 устанавливает обычный тип и сохраняет существующие назначения, псевдонимы и автотеги. Красный «!» в верхнем левом углу карточки открывает список назначенных предупреждений отдельным нажатием. Изменение типа и снятие назначения обновляют список и значок. Предупреждения для видимых карточек читаются одним реактивным запросом.

**Проверки.** Два сценария Robolectric прошли: создание и изменение типа тега через каталог в портрете, открытие двух предупреждений отдельным нажатием и снятие значка в альбомной ориентации. Сгенерированная миграция проверена на старой схеме SQLite с сохранением назначений, псевдонима и автотега. В итоговом прогоне прошли все 7 целевых тестов: 3 для фильтра актёра, 2 для красных тегов и 2 для точного обновления Room с версии 16 на API 26 и 35. Компиляция и UI-001 прошли, lintDebug — 0 ошибок и 72 предупреждения. Физический телефон и воспроизведение видео на нём не проверялись.

**Следующий шаг.** Воспроизвести недоступную миниатюру на синтетическом видео. Сейчас карточка запоминает ошибку до смены ключей эффекта, автоматический извлекатель уже пробует до трёх позиций ближайших ключевых кадров, а выбор кадра из проигрывателя открывает редактор в текущей позиции и снова извлекает кадр из файла. Добавить явный повтор только для выбранного видео с ограниченной серией попыток, включая ближайший обычный кадр. При отсутствии пригодного кадра добавить выбор локального изображения с постоянным хранением в `VideoPresentationStore`, отличая ручную обложку от автоматической. Проверить повтор, сообщение об ошибке и сохранение ручной обложки после перезапуска и фонового обновления. Функция пока не реализована.

---

# 01.01.2027 — фильтр тегов актёра

База `arcanum/landscape-layout-v2` — `10c1f2f4861fba7afbed7b5c3a63f692282a158b`, Arcanum 1.1.19 (42). Проверенная группа фильтра — `5f103c1`.

В «Люди → актёр → Материалы» панель каталога открывает теги текущего актёра. Счётчики учитывают выбранный тип материалов и вид связей, исключают корзину и незавершённое удаление. Одна строка материала считается один раз при совпадении на файле и в метках. По умолчанию применяются все выбранные теги, доступен режим любого выбранного тега и сброс. Активный фильтр виден в панели и хранится в сессии раздела. Сохранены параметры поиска и сортировки.

**Проверки фильтра.** Компиляция, UI-001 и независимая проверка плана SQLite с использованием индексов. В Robolectric прошли проверка подсчётов Room, портретный вход и отмена, альбомный вход через меню «Люди», тип «Видео», два выбранных тега, ограничение выдачи актёром, открытие просмотрщика, сброс и переход к другому актёру. Проверено открытие экрана просмотра. Нативное декодирование на телефоне требует проверки.

---

# 01.01.2027 — фоновые операции и управление видео

База `arcanum/landscape-layout-v2` — `8920de08efaf82f1ece2efd86faf9d6f1a4cfe86` (1.1.18, 41). Архитектура защищённых экранов и схема каталогизации сохранены.

- Пакетная подготовка видеопревью теперь принадлежит foreground-сервису с одним разрешённым запуском, паузой и уведомлением без имён файлов. После паузы или нового запуска готовые артефакты пропускаются. Системный тайм-аут останавливает сервис. Уход из настроек и Stop Activity сами по себе не отменяют принятую операцию.
- Подтверждение в галерее передаёт точную выборку сервису до Room-транзакции. Сервис использует существующую очередь, дедупликацию и проверку байтов. Этап подготовки MOVE остаётся в сервисе, системный запрос разрешения открывает авторизованная Activity. После одобрения временный доступ передаётся сервису только для подтверждённых URI, с прежней повторной проверкой размера, SHA-256, версии источника, каталога и прав. Неиспользованные запросы допускают повторную подготовку. Неопределённый результат остаётся в журнале для ручной проверки.
- Предпросмотр карточки можно остановить кнопкой или повторным свайпом. Проигрыватель отключается при завершении и теряет поверхность при уходе с экрана или скрытии окна. В полном видеоплеере свайп не перелистывает видео. Кнопки перехода, яркость, громкость и перемотка сохранены.

**Локальные проверки.** Компиляция, UI-001, lint Debug (0 ошибок, 84 предупреждения), 52 проверки TransferCoordinator, 9 ImportService, 13 MOVE, 1 SAF, 2 BulkPreview и 14 проверок видео. Сценарий галереи (1/1, API 35) прошёл через действительное меню «Галерея», множественный выбор, MOVE и «Спрашивать». После Stop Activity сервис записал очередь и побайтово проверил материал. Подтверждены SHA-256, сохранность обоих исходников, ожидание решения по дубликату без второй записи в каталоге и возврат к очереди после PIN.

**Приёмка на телефоне.** На одноразовой выборке проверить галерею и подготовку превью при переходе между вкладками, HOME и открытии другого приложения. Получить и отклонить системное согласие на запись, проверить отказ и отзыв разрешения, повтор после паузы, тайм-аут и завершение MOVE. Отдельно проверить фоновые ограничения Android, кодирование на реальном устройстве и освобождение декодера. Новый системный запрос показывается в авторизованной Activity. Android 15 ограничивает время foreground-сервисов. После принудительной остановки требуется явное возобновление. [Разрешения MediaStore](https://developer.android.com/reference/android/provider/MediaStore#createWriteRequest(android.content.ContentResolver,java.util.Collection)) · [Лимиты фоновых сервисов](https://developer.android.com/develop/background-work/services/fgs/timeout)

**Следующий отдельный шаг.** Измерить задержку первой видимой миниатюры и долю попаданий в кэш при холодной и повторной прокрутке, затем проверить ограниченную подгрузку следующей области с приоритетом видимых карточек. Профилирование и ускорение пока не выполнялись.

---

# 31.12.2026 — аватары в сведениях и страницы связей в альбомной ориентации

База ветки `arcanum/landscape-layout-v2` — `c528f2423980ebea583107d4a3f42a80bc084aba`. Код и целевая регрессия — `34ca174ab6c64168bdcb5e7c5bb4309927975850`. Версия 1.1.17 (40). Использована геометрия защищённых окон из `61f3273`.

- «О файле» показывает круглый локальный аватар в каждой строке «Люди». Для записи без фото используется штатная пиктограмма. Касание строки ведёт к человеку.
- На странице человека аватар, имя, счётчик и псевдонимы теперь в верхней строке. Во второй строке вкладки, фильтр связей, источники и автотеги. В портрете сохранена привычная компоновка. В категориях, тегах и обычных коллекциях переключатель закладок в альбомной ориентации перенесён в существующую панель каталога. У циклов уменьшена высота блока обложки, прогресса и выбора сезона.

**Подтверждено локально.** `compileDebugKotlin`, UI-001 и целевой `RelatedLandscapeTest` (Robolectric API 35, 1/1). Тест с 15 синтетическими фото прошёл маршрут «фото → Ещё → Сведения → Люди → страница человека». Проверены настоящий аватар и запасная пиктограмма, видимые границы сетки при боковом inset 48 dp, доступность кнопок, прокрутка до последнего материала, выбор связи, вкладки, сохранение черновика источника при изменении геометрии `840×378 → 378×840 → 840×378`. Сохранены два кадра фактически отрисованного UI. Первый запуск завершился до выполнения сценария из-за порядка Android qualifiers, исправленного в успешном повторе.

**Следующая проверка.** На телефоне с навигацией тремя кнопками открыть фото с несколькими людьми, перейти по аватару, прокрутить сетку, открыть и повернуть редактор источника с черновиком. Отдельно пройти связанные тег, категорию, коллекцию и цикл с выбором сезона. Физический поворот, системная панель на телефоне и эти родственные маршруты в Robolectric не прогонялись.

---

# 30.12.2026 — исправление геометрии защищённых окон

База `arcanum/landscape-layout-v2` — `b110a043588e9a5ee86ac4f5319986c334f09306`. Исправления окон и проверка на базе 1.1.16 (39) сохранены в локальной ветке `work/landscape-window-geometry`. Версия и главная не менялись. Причина, три кадра реальных экранов Robolectric, результаты по прогонам и точная следующая проверка описаны в [LANDSCAPE_WINDOW_GEOMETRY.md](LANDSCAPE_WINDOW_GEOMETRY.md).

---

# Arcanum 1.1.14 — проверка адаптивности и замены URL

Локальная ветка `work/arcanum-landscape`. База `arcanum/ui-v4`, `c38d3572f203a3169e47322e33037bc1a519952a`, версия 1.1.13, код 36. Исходники обоих APK — `367af9f2f6d812f892218e4ce3d6709848ca8c04`, версия 1.1.14, код 37. Исходники сохранены архивом на точном SHA, локальные коммиты и этот результат входят в отдельный Git bundle. Hosted CI для этой группы не запускался.

## Изменения

- Диалоги назначения, подтверждения и фильтров резервируют высоту для действий перед измерением формы. Тело прокручивается. В предельно коротком окне заголовок уступает место полю. Перелистывание текста и закладок PDF получает место под списком.
- Штатный экран присвоения ссылок получил «Заменить часть назначенных ссылок». Область задаётся типом и подборкой. Для смены домена используется точное сравнение host. Для пути можно заменить буквальный начальный фрагмент по границе компонента. После предпросмотра и подтверждения каталог проверяет пары повторно и сохраняет их одной транзакцией. При дубликате или изменении адреса операция откатывается целиком. Отмена доступна до закрытия диалога и проверяет, что никто не менял новые значения. Текущий мастер ограничивает одну область 10 000 материалами. Существующие правила создания ссылок самостоятельны.
- Вызов масштабированного извлечения кадра защищён явной проверкой API 27. На API 26 применяется прежний путь выбора допустимого fallback. Схема каталога, правила авторизации и необратимые операции в этой группе не менялись.

## Фактические проверки

| Проверка | Результат |
| --- | --- |
| AssignmentDialogLayoutTest | 11/11, поиск и геометрия назначения, касания действий над панелью, реальный экран фильтров в обеих ориентациях, оболочка редактора PDF |
| BulkLinkControlsTest | 10/10, вход в экран замены, предпросмотр, установка и отмена, прежние правила и выбор |
| PhotoImportFlowTest | 1/1, системный контракт выбора, явное COPY, файл фикстуры, миниатюра, просмотр и скрытие при блокировке |
| SecuritySurfaceTest | 8/8, PIN и доступ каталога, отмена биометрического запроса, мастер настройки |
| ViewerOverlayLayoutTest | 3/3, границы контролов видео и временная шкала |
| MaterialLinksTest и MaterialUrlReplacementTest | 11/11, Room API 26/35, пути, идентификаторы, query и fragment, чужие домены, пустые и невалидные адреса, конфликты и атомарная отмена. Модуль базы после этого прогона не менялся |
| Lint debug | 0 ошибок, 77 предупреждений и 21 информационное замечание |
| UI-001, debug и unsigned release | PASS |
| Манифест, формат релиза и подписи | PASS, no INTERNET, backup отключён, штатные внутренние dataSync-сервисы, выравнивание 16 КБ, debug с Android Debug и неподписанный release |

Первый запуск выявил тайм-аут захвата окна PixelCopy, вызов API 27, тест PIN без прокрутки и ожидавший повторного PIN тест штатного возврата из пикера. Тайм-аут устранён отрисовкой реального окна Robolectric. Тесты используют штатный возврат с проверкой отсутствия чтения URI до возобновления Activity. Финальный локальный прогон Gradle завершён успешно. Снимки получены из нативной отрисовки Robolectric API 35 и не содержат пользовательских данных. На снимке назначения отступ IME смоделирован, клавиатура не отрисована.

Проверка на физическом телефоне остаётся открытой. Нужны реальная клавиатура и системные панели в двух ориентациях, повороты и действия во всех просмотрщиках, редактор страниц с настоящим PDF, системная биометрия, обновление поверх подписанной 1.1.13 и полный пользовательский обход настроек, экспорта, массовых действий и справочников. Наличие общего адаптивного контейнера подтверждено кодом, но каждый экран отдельным скриншотом или сценарием не покрыт.

## Артефакты

- Debug `Arcanum-1.1.14-test-debug.apk`, SHA-256 `9210d0603579277b22da04800616a71600a374afd0a91f438b429756637bc3e2`. Отдельный пакет `com.domenota.arcanum.debug` для одноразовой проверки.
- Release `Arcanum-1.1.14-release-unsigned.apk`, SHA-256 `a3cfe4fb733d131599c5c6680b08a91373b993aaa7931172e007988e2f848165`. Пакет `com.domenota.arcanum`. Порядок подписи и обновления описан в `Arcanum-1.1.14-local-signing.md`.
- Кадры `assignment-landscape.png`, `filters-landscape.png`, `filters-portrait.png`.

---

# 30.12.2026 — Arcanum 1.1.14, короткое окно и замена ссылок

Рабочая ветка `work/arcanum-landscape` локальная. База `arcanum/ui-v4` на `c38d3572f203a3169e47322e33037bc1a519952a`, версия 1.1.13, код 36. Контрольный SHA исходников для сборки 1.1.14, код 37 — `367af9f2f6d812f892218e4ce3d6709848ca8c04`. Проверяются исходники этой версии.

Диалоги назначения, подтверждения и фильтры измеряют область действий перед заголовком и прокручиваемым содержимым. Кнопки могут переноситься по ширине. В совсем коротком окне заголовок уступает место редактируемым полям, если целая строка уже не помещается. Списки закладок и текст PDF оставляют место кнопкам перехода. В декодере кадров явно проверяется API 27 перед вызовом масштабированного извлечения. Системный бар, IME и наследование защищённости диалогов остаются частью действующего механизма окон Android.

В экране присвоения ссылок действие «Заменить часть назначенных ссылок» использует выбранные тип и подборку. В режимах точного домена и буквального начала пути выводятся количество совпадений и три примера. Подтверждение повторно проверяет строки и конфликты адресов. Применение и отмена атомарны. Отмена доступна в открытом диалоге и отклоняется целиком при последующем редактировании любой из строк. Уникальные хвосты URL, параметры и фрагменты сохраняются, пустые адреса пропускаются. Правила назначения продолжают обрабатываться отдельно. Схема Room прежняя.

Целевые проверки базы и URL прошли 11/11 на этом пакете логики. В первом прогоне Compose три проверки остановились на захвате PixelCopy после проверки видимости; захват заменён отрисовкой открытого окна Robolectric. Первый прогон также выявил старый NewApi Lint и два расхождения тестовых сценариев PIN/возврата пикера. Поправлены явная проверка API, прокрутка теста до нижнего ряда клавиатуры и ожидание текущего штатного возврата из собственного пикера при сохранении проверок приватности. Актуальные результаты финального прогона и артефакты фиксируются после завершения.

Приёмка на телефоне открыта. ADB в этой среде не обнаружил подключённого устройства, аппаратное ускорение эмуляции недоступно. Отдельно проверить системную IME и панели навигации, поворот полноэкранных просмотрщиков, реальное обновление поверх 1.1.13, PIN/биометрию, импорт и экспорт на одноразовых файлах. Work выполняется в своей локальной ветке, доставка через папку «Арканум» в Library.

---

# 10.12.2026 — viewer foreground return correction
Root cause: LibraryBrowser discarded its local remember(viewing) when the foreground security gate removed the catalog. Use the existing process-local LibrarySession.viewing instead, revalidate current media row and trash state after authorization before rendering; retain last in-memory video checkpoint only for matching payload hash. Resume the same viewer paused, never play while backgrounded or weaken authentication. Explicit close clears the retained selection; other library contexts are isolated. Regression fixture in BulkLinkControlsTest. Process death is not guaranteed to reopen the viewer; normal database position remains. CI303 superseded; owner offered to cancel it. No new CI launched yet.

---

# 10.12.2026 — final targeted validation
CI302 Core passed on 1db990c. Follow-up commits modify only app/docs/CI, so source-links-ui runs Build and affected App tests including clickable file relation identity. No repeat Core. CI302's APK is superseded; sign only the final successful SHA. Real-device UI acceptance remains outstanding.

---

# 10.12.2026 — full-screen file information
Replaced the alert with a protected full-screen information page, large bounded cached media thumbnail and play/open action, compact title without extension and individual populated relation groups. Opening from library uses the normal viewer and starts video; opening from existing viewer returns to it without a second player. PDF uses the normal reader. No size, resolution or page-count fields. Link row opens only explicitly. Separate visual/real-device acceptance remains required.

---

# 10.12.2026 — file info navigation follow-up
Owner requested minimal file information and clickable relations. Remove size, resolution, page count, extension and duplicate original name; show only populated people/tags/category/collections plus source URL. Each individual relation navigates via stable catalog ID to the existing directory detail, person page or series. Resolve current identity and authorization before opening; no name search. Move info below favorite and above trash divider. Prior CI302 already started for address/draft fixes; this is a separate source change, not qualified by CI302. Device appearance/navigation still needs acceptance.

---

## 10.12.2026 — targeted 1.1.8 verification
Added regression fixtures for simple literal addresses, separator preview, persistent incomplete draft, lazy complete match-list selection beyond the first six items, persisted rule exclusions and stale-preview rejection, and additive Room 15→16 migration from old rule rows. Source-links Build/Core/App dispatched on this candidate; no full suite, emulator or signature until results are confirmed. Device restoration and actual thumbnail performance remain manual acceptance items.

---

# 10.12.2026 — Arcanum 1.1.8 device-feedback correction
Simple source address prefix: literal base, no required token or protocol; auto slash once by default, optional none/underscore/hyphen. Retain old template behavior, normalize ordinary HTTP(S) only on explicit external opening; invalid/unresolvable text can be stored, other URI schemes are never dispatched. Additive migration 15→16 adds per-rule separator and excluded IDs; old rules, links and material bytes retained. Editor drafts (all values, exclusions and scope) persist in private preferences on each accepted edit, are restored on organization entry after lock/process recreation, and are separate from active rules; confirmed save/discard clears draft. Full lazy match list with original/current names, generated links, real private cached thumbnails, search, select/deselect and persistent per-rule exclusion; already-linked rows not modified. Tap photo/video thumbnail opens protected existing viewer; no position-save callback in wizard. Global result list also uses real thumbnails. Version 1.1.8/code31. Exact UI/device acceptance still required. Targeted source-links CI uses existing test classes; no full/emulator or signing at this stage.

---

## 10.12.2026 — Arcanum 1.1.7 signed private candidate
CI301 (48518102893), SHA b897bb50b81aceadb9fa48321d31bedd1abe93bf, source-links: plan, shared SDK, Build, Core, App and private delivery all successful. Private draft ZIP SHA256 169626bca9fa7841038a587da3ec0683da94627500106a0679b312248981b221 matched owner's Drive upload and local bytes; internal scope and unsigned APK SHA256 ec42620ccb66ad59e5a2b9414a760db3d61c611c15cff39126c22cd708b4831c verified. Official Build Tools 35 archive verified; local signing with existing key, certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, one signer, v2/v3 and zipalign -P16 verified. All 879 ZIP payload entries unchanged. Package com.domenota.arcanum, 1.1.7/code 30, minSdk26 target35, no INTERNET, allowBackup=false. Signed APK 42929246 bytes SHA256 26eb0038b49ec4d0339cd4df8ab8dda977e9ac27e99033225723f0a6d19e44fc; private Drive file 1RNtlR0vYN_BNrKXiO9rX2czmL2RqrPlg metadata matches. Install over existing version; real-device migration, UI, bulk-rule preview, exceptions and undo remain to be accepted. No additional CI or published release.

---

# 10.12.2026 — source-links final source review
Prepared targeted source-links CI tier (Build/Core/App) and control regression fixtures. Corrected ANY mode to treat special-character policy as a gate, never as an accidentally universal OR-clause. Explicit error clears stale apply confirmation. No test execution or workflow dispatch; prior CI300 green only for pre-link candidate. No release/signing. Rule editor and wizard need real-device acceptance.

---

# 10.12.2026 — bulk link assignment wizard wired into organization hub
New icon-led card shows active materials without source links. Wizard defaults to videos and original filename; supports all materials/other types, collection or series scope (searchable), inclusion/exclusion of individual matched files, and current title instead of original. Three views: saved rules, preview with matched/existing counts and checkbox selection, manual exceptions with reason and single-file URL save. Rule editor has digit/letter presence and min/max, special allowlist/presence, total length, literal contains/prefix/suffix, case, ALL/ANY, explicit template and live real-name sample preview; no real website preset or network lookup. Rule names/templates stored in private catalog; 64-rule/10,000-material per scope limit with explicit error. Apply and undo require confirmation, retain existing links, reload after changes. Undo survives restart and only removes unchanged wizard-created links from the latest automatic batch. Manual fixes are independent. Source and regression tests added; compile, Room migration, UI/device and performance acceptance still pending. No new CI, build or signing per owner's instruction.

---

# 10.12.2026 — bulk source-link rule engine (source only)
Approved design: reusable local filename rules, original/current name, digit and letter counts, presence/absence, special-character allowlist, length, prefix/contains/suffix, case and ALL/ANY. Match only a complete identifier without a recognized media extension. URI templates have one encoded {id} placeholder in a path or query, never authority. Same generated URL from several rules is accepted; different URLs are ambiguous; absent or invalid matches require manual handling. Existing URLs and trash excluded from writes. Apply requires a fresh exact preview, transactionally rechecks names, scope, rules and absence of an existing URL, stores only missing links and records durable undo for the last automatic batch. Manual edits invalidate their undo entry. New rule and undo tables are added to the still-unreleased additive 14→15 migration; version remains 1.1.7/code 30. No CI/build/signing authorized yet.

---

# 10.12.2026 — additional device feedback, source only
Owner requested compact move preflight, a persistent/openable source link on import, read-only file information with only populated relation rows, and correction of the organization hub's misleading missing-description count. Compact icon/count preflight separates candidate, needs-access, unsupported and nonzero manual counts; warnings and move/copy safety checks remain. One optional HTTP(S) source URL applies to every new material in the confirmed batch; no automatic opening, no network permission. Additive Room 14→15 tables link the batch and committed media by foreign keys; replay verifies the same URL, duplicate Keep Both receives it, skipped originals are not altered, PDF extraction inherits source URL. Links can be edited/cleared through full metadata editor; info action reads current stored metadata and omits empty relations, opens link explicitly in external app. Existing person URL validation reused. Optional description no longer makes a named material incomplete (PDF description editor remains). Candidate still 1.1.7/code 30, not released. Migration fixtures updated; new source tests added, not run. Owner explicitly requested no CI, build or signing until next feedback. No claim of device visual acceptance.

---

# 10.12.2026 — Arcanum 1.1.7 device feedback package
Owner reported three 1.1.6 issues: library lane drag only moved the viewport on release; people grid reverted to list after restart; library filter toolbar controls did not fill the band. Absolute-index Room Paging library now issues requestScrollToItem during each distinct drag rank, coalesced by layout; jumpThreshold enables distant placeholder refresh. No new pager per movement; release and accessibility progress use the same path. Existing date/restore anchor and external cursor-based gallery release-only policy retained. People and collection list/grid preferences persist independently using private SharedPreferences, default people list/collection grid; no private navigation IDs serialized. Library toolbar cells use a single 52dp band, full-cell touch semantics, centered 24dp icons and width distribution; narrow screens wrap instead of squeezing. Increment versionCode 30/versionName 1.1.7. Targeted tests cover live drag before release, existing progress, preferences, toolbar geometry and filter count. Build and App only; no database schema or PDF/file operations changes, no full/emulator run. Device latency and actual visual fit remain unverified until owner retests.

---

# 10.12.2026 — Arcanum 1.1.6 signed, private device preview

CI298 (48413067532) SHA 8a896462783dca752717dad1b3feb39d4d00c699: Build/Core PASS, App 76/77, sole failed test was the 40dp catalog toggle target. CI299 (48417539062), corrected SHA e7a72da89859866f690d51baf651bc714200555e: plan, shared SDK, Build, targeted App CatalogRuleControlsTest and private delivery PASS. No repeat Core/full/emulator; prior Core evidence is on the previous SHA. The private unsigned draft archive was retrieved via owner-provided Drive copy; verified archive SHA256 2e2e9e424088aa86055d20f29cb98a626a52c612b35c7b62d37ae81e4d680b33, exact scope.txt SHA/catalog-controls/all/Build/success and internal apk.sha256. Unsigned APK SHA256 f7232df015651c37fb21dc0f056b504442d45f990afd71e34bcc8275268db1f7. Official Android Build Tools 35.0.0 archive verified SHA256 bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88. Existing owner-provided keystore copy and local credentials used, certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff matched before and after signing; one signer, v2/v3 PASS, zipalign -c -P16 PASS, ZIP CRC and SHA256 all 879 original entries identical. Package com.domenota.arcanum, versionCode 29, versionName 1.1.6, no INTERNET, backup disabled. Signed Arcanum-1.1.6.apk 42900771 bytes SHA256 586c841e8002eed385499cec252efb7283942efca70ed02576b118147bfcd23b. Uploaded privately to owner's existing Arcanum Drive folder; verified metadata size and SHA256 match. Temporary local keystore/credential copies and signing workspace removed; source key unchanged; no secrets to GitHub/CI. No rebuild or published release. Update over previous version without uninstall. Real-device visual acceptance and physical PDF edit/recovery tests using disposable documents remain open; do not treat host checks as device acceptance.

---

# 10.12.2026 — CI298 compact rule toggle correction
CI298 on 8a896462783dca752717dad1b3feb39d4d00c699: Build and Core passed; App 76/77, only CatalogRuleControlsTest.iconStatesAreExclusiveReachableAndDisabledWhenBusy failed because the Material toggle semantics width measured 40dp instead of 48dp. Replace Material toggle with explicit 48dp toggleable semantics/gesture container, 40dp visual surface and 24dp icon; preserve accessible descriptions, checked/disabled states and existing test assertions. No database, file mutation, PDF or authorization changes. Explicit catalog-controls recovery selects one App test class plus release Build on the corrected SHA; no Core rerun, no full suite or emulator. Previous successes are historical evidence on the preceding SHA, not full acceptance of the new one. No signing before successful exact-SHA APK checks; actual device acceptance remains required.

---

# 10.12.2026 — combined candidate ready for targeted checks
Gallery grid now resets previews on full source identity, pauses loading during import, retains an existing preview across a failed resize, and retries one transient miss outside decoder permits. Gallery cache key is a typed source+size key, not concatenated strings. PDF workspaces reclaim only recognized generated snapshots and PDFBox scratch files under the private stage gate, including abandoned prior operations; unknown entries and the durable replacement journal are untouched. Added cleanup and independent extraction DAO fixtures. The agreed source package is ready for its single combined pdf-catalog Build/Core/App verification. No full/emulator run, no release/signing; actual results must be read from CI, and visual/device acceptance remains outstanding.

---

# 10.12.2026 — targeted qualification coverage
Source audit identified missing new module/tests in the existing pdf-catalog profile and core/pdf offline SDK setup. Corrected exact targeted Core/App test lists, added UI semantics/48dp reachability and count-state fixture, and added release dependency inventory assertions. Provider thumbnail helper API29 annotation and PDF source-list retry state corrected. No tests executed, no APK or release. Latest agreed physical scope is delete/reorder/extract/merge; physical CropBox rewrite is not part of this package, and reversible reading/cover crop remains independent. Earlier visual proposal for a thumbnail-recovery organization category is not a confirmed final-stage requirement; do not mislabel absent expendable cache entries as failed thumbnails. Exact visual mockup assets unavailable in this session; source-level compact design is not pixel or device acceptance.

---

# 10.12.2026 — compact catalog and PDF controls / thumbnail scheduling
Owner requested icon-first, concise, organized UI across the new features. Smart directory and organization hub use matching icon tiles and compact count badges, no repetitive card explanations; possible duplicates are explicitly labeled, not treated as verified identical files. Smart editor uses short ALL/ANY text choices, icons for media and tri-state filters, compact tag/person/category selectors. PDF physical editor keeps explicit confirmation and safety errors; extraction, deletion, merge, select/deselect and reset use accessible icon actions; removes repeated source titles for primary pages and uses concise pagination. Individual PDF preferences use icon rows without explanatory paragraphs. Import thumbnails propagate row cancellation to the provider CancellationSignal and use full source identity in preview state/cache; per-key gating, bounded permits and auth checks remain. No UI-001, authorization, catalog rule, or file mutation policy changes. Exact approved mockup comparison, Android compilation, native device layout, provider responsiveness and end-to-end PDF rewrite qualification remain unverified. No intermediate CI/build/release.

---

# 10.12.2026 — PDF extraction route
Extended the same durable journal to an exclusive new media ID (no previous fingerprint). A missing new catalog row rolls back only the exact journal-owned candidate, while a committed row retains verified bytes; invalid present rows fail closed. Added transactional copy of original document tags, existing plain collection/people links, retained page crops and bookmarks with distinct IDs and bookmark tags. Reading starts on the first page with inherited presentation preferences; original and its progress remain unchanged. Extract selection from the primary PDF (including reordered selection), name and explicit create action wired to the verified writer. No automatic deletion or overwrite. Added new-copy recovery fixture, no CI/build executed. Remaining review: dependency compatibility and release audit, thumbnail cache scheduling/visual acceptance, exact approved visual comparison, integrated tests. No release.

---

# 10.12.2026 — PDF replacement editor entry and reader retirement
Added separate physical file editor from Pages tab, compact ordered page list, selection/removal, reorder, append another catalog PDF (original secondary files stay untouched), reset and explicit replacement confirmation. Existing reversible crop/cover UI unchanged. Viewer saves position, retires native session, waits for close before swap; stale reader-position writes can carry expected source fingerprint. Failure before retire leaves editor open; after retire closes viewer and reports interruption without claiming success. No extraction/new-copy route yet, no test execution or actual device validation. The editor accepts only known fingerprint/page count and blocks deleting all primary pages or pages with bookmarks. Layout is an implementation choice until checked against approved mockups. No release.

---

# 10.12.2026 — PDF catalog transaction and coordinator
Added PdfRewriteDao and coordinator connecting the verified candidate to the durable replacement journal under the shared import/export/removal transfer mutex. Existing media ID, title, tags, relations, favorite and reading preferences retained; bookmarks on retained pages remapped without replacing their IDs or tags; deletion of a page with a bookmark is blocked, not silently destructive. Crops/hidden pages remapped, removed cover resets, removed reading anchor chooses next/previous, cache revision and file fingerprint updated. Pending import/export/removal blocks replacement. Noncancellable recovery resolves actual Room outcome. This is a source checkpoint: no UI route enabled yet, reader retirement must be wired, extraction/new-copy publication not implemented, merge source originals retained. DAO tests added but not run. No CI/build/release.

---

# 09.12.2026 — durable PDF replacement journal checkpoint
Added a storage-layer, single-operation private journal: verified old backup and candidate are synced before publishing intent, atomic same-filesystem replacement, recovery chooses old/new only from the durable catalog fingerprint, verifies restored bytes, removes backups last. Normal owned-path access rejects the unresolved target; CatalogDatabase onOpen resolves the journal before DAO use. No Room schema change. Recovery tests written for crash before/after swap and committed case, not run. The writer is not yet connected to this journal or a user save route; shared transfer mutex, metadata remap/commit, stale-reader prevention and isolation must still be integrated. No CI/build/release.

---

# 09.12.2026 — PDF object writer candidate
Added a local PDFBox-Android 2.0.27.0 page-object writer in core/pdf, with directly pinned Bouncy Castle 1.87 modules; no fork selected. Source API inspected at v2.0.27.0 and artifact coordinates verified in Maven Central. Apache PDFBox 2026 path-traversal advisories cover examples only, not the core library; this implementation never extracts attachments. Dependency and Android build compatibility not yet qualified. Conservative catalog/page structure allowlists refuse unsupported forms, signatures, annotations, outlines, actions, encryption and structured PDFs before writing; merge rejects document-level catalog extras and inherits first output source Info metadata. Deep copies raw streams and resolved inherited page attributes; no rasterization. Provisional maximum 20,000 pages; bounded scratch files. Candidate writer adapter can be used by the private verification workspace; no real user save route enabled. Native verification, resource isolation, durable journal, Room remap, recovery and UI still required. Writer fixture tests added, not executed; final CI must include core/pdf. Original files untouched. No release.

---

# 09.12.2026 — PDF staged verification layer
Implemented a private, bounded snapshot workspace and independent PDFium page verification for the physical-edit plan. Source identity, actual page count, geometry, chunked text, 256px render digest and final byte fingerprints must match. Existing PrivateFileStore verified copy boundary reused; no original replacement, no Room mutation, no new dependency, and no UI enabled. Candidate verification is not a full PDF feature/security proof. Writer adapter remains unbound; production requires a reviewed object writer, document feature preflight, persistent replacement journal, database remap and recovery plus UI. PDFBox-Android upstream candidate is old (2.0.27.0); hardened fork 2.0.27.1 has Bouncy Castle 1.73 dependencies, not yet approved/qualified. Do not silently add either to production. New verification tests written, not run; no CI/build. Limits 16 sources, 512 MiB input total, 1 GiB candidate are conservative provisional engineering choices, not user-facing requirements. Crash remnants are copies only; cleanup/retention policy required before enabling. No release.

---

# 09.12.2026 — physical PDF editing safety checkpoint
Stage 6 partial: immutable, fingerprint-bound page-object plan for delete/reorder/extract/merge, exact original-to-output index mapping, removed annotation detection, retained crop/hidden remapping and reading-position fallback; unit tests added, not run. No file writing or UI entry for physical edits enabled. Current PdfEngine explicitly read-only; existing storage, import/source-removal and private-removal contracts bind the owned filename to the media ID and verify original fingerprints. An in-place write or silent change of storage name would violate those contracts. Required before enabling physical save: verified page-object writer preserving text; source fingerprint and page count preflight; reject unsupported/encrypted cases rather than rasterize; durable original backup and staged candidate; journaled atomic replacement with crash recovery; coordinate export/import/removal, suspend stale reader writes; transactional metadata and page-reference remap including bookmarks, crops, reading state and cover, explicit handling of removed references. Original bytes must survive interrupted or failed operations. Smart collection count and selected-row stale-state guard included. Approved mockup comparison, compilation and all new tests remain outstanding; do not release or start interim CI.

---

# 09.12.2026 — smart collections and organization hub checkpoint
Stages 4/5 source implementation: additive Room migration 13→14; smart rules separate from manual membership; bound typed ALL/ANY criteria for kind, favorite, watched, tags, people, category. Same LibraryQuery handles display, counts, paging, navigation, selection and independent search filters. Organization hub uses the same queries for direct missing tags, visual missing category, stored hash+size duplicate candidates, blank title/description. No automatic deletion or file mutation. Smart collection editor, directory and hub use protected existing UI controls; actual approved visual comparison and device checks pending. Added migration and query tests, updated old migration fixtures; no tests/build launched. Physical PDF editor remains unimplemented; do not release.

---

# 09.12.2026 — thumbnail request scheduling checkpoint
Stage 3 partial: bounded per-key gates before decoding permits in private and import thumbnail loaders; cached import previews bypass decoder queue, clear invalidates in-flight cache publication, incoming preview stops retries on success. Existing private ownership and cache keys retained. No CI or build requested; tests added but not executed. Remaining: evaluate import scheduling and thumbnail display against approved designs, smart collections, organization hub, physical PDF editing. Do not release this checkpoint.

---

# 09.12.2026 — main library fast-scroll correction, 1.1.6 follow-up
Owner clarified issue concerns the vertical fast-scroll lane on the main library, not PDF. Existing snapshotFlow.collectLatest with delay(100) cancels database rank resolution on each newly visible row during continuous scroll; observed symptom matches. Use Room offset Paging placeholders with absolute indices, stable bounded placeholder card geometry, local frame-derived progress including row offset and true bottom endpoint. Remove scroll-triggered database rank/count queries; retain bound rank/date lookup for intentional jumps and session restore. Anchor converts loaded-window index using placeholdersBefore, pending jump remains highlighted. Same lane appearance and external gallery behavior; shared AppSlider untouched. New pure progress and actual Room placeholder counts tests. Device visual/performance acceptance pending. Stage 1/2 PDF preferences candidate CI296 began before this interruption; this follow-up supersedes that source for eventual release. Do not release earlier candidate as final combined build.
---
# Arcanum 1.1.6 candidate — PDF reading preferences (09.12.2026)
Approved designs: personal PDF settings, smart collections, thumbnail improvements, organization hub, safe physical PDF editor. OCR deferred. Stage 1/2: remove unconditional zoom/pan/axis reset on PDF editor save. Cover-only save leaves list untouched; reading edits re-anchor current original page and fraction on current axis, nearest remaining page if hidden. Nullable per-document overrides in view_states, migration 12→13, keep reading position and old scale/pan, no destructive migration. Global defaults edited in settings, per-document master switch and five independent controls; reset via viewer menu without deleting annotations/crops/cover/progress. Bookmark overrides scale/pan. Build+Core+App pdf-catalog tier, updated migration fixtures and targeted tests. Remaining stages not implemented yet: thumbnail coalescing/import scheduling, shared smart query and organization hub, crash-safe physical PDF rewrite and page remap. Device acceptance required.
---
# Arcanum 1.1.5 candidate — approved PDF reader toolbar redesign (09.12.2026)
Approved option V: upper unified lock / editor / pages with thin dividers, count only when hidden>0; remove separate long Edit pages button; editor opens CROP, pages opens PAGES, original lock behavior retained. Lower unified seven controls, same order/actions, display group and navigation group separated; active direction/night/rotation/text and lock/crop highlighted using theme primary. Shared rounded surface and neutral inactive icons, minimum 48dp height; narrow widths below 337dp wrap lower two semantic groups rather than overlap/hide controls, no new text labels. AppSlider unchanged, safe drawing unchanged. No DB/security/crop changes. Reuse pdf-handles tier Build+App, adds PdfReaderToolbarsTest for independent action routing, count, enabled/selected state and reachability in wide/narrow panels, retains PDF gesture regressions. Real-device appearance and interaction pending. Future proposals separately: preserve view when saving cover-only; optional reading presets, local OCR for scans, physical rewrite only after explicit safe design, thumbnail cache and catalog search improvements. No unapproved new features included.
---
# Arcanum 1.1.4 candidate — separate PDF cover / reading crop (09.12.2026)
Owner reports in 1.1.3 cover tab drag does not visually change cover, Save activates, then reading page gets cropped. Treat 1.1.3 device acceptance FAILED. Source inspection: shared preview reuses local ::setArea function reference and mode-dependent captured values; stale callback is plausible, not proven on device. Replace implicit routing with immutable explicit kind/page/rotation/epoch target, current-target check at delivery, keyed preview and pointerInput, explicit lambdas for precision and presets. Reading and cover edits are independent; stale events after mode/page changes ignored. Keep existing appearance and touch geometry. Actual shared Canvas extracted for Compose host regression with same bitmap/tab switch and drag in both directions; pure tests cover saved draft separation and stale epoch rejection. Version1.1.4/27; pdf-handles Build+App only, no schema change. Previously mistakenly saved reading crop is not silently discarded; restore via Reading crop Reset and Save. Real device confirmation still required; no physical rewrite.
---
# Arcanum 1.1.3 candidate — PDF handle hotfix (09.12.2026)
Bottom-center acquisition in both crop/cover: shared fitted preview bounds for draw/hit test, recompute at down using current pointer scope size, consume captured gesture at Initial pass, preserve original grab offset, abort if measurement changes mid-drag. Invisible radius 40dp (80dp diameter within canvas); nearest among all eight marker centers before edge fallback prevents corners stealing narrow midpoint. Visible circles unchanged (5dp radius), preview padding unchanged (24dp). Regression tests for bottom midpoint across preview sizes/aspects and narrow crop, side isolation, off-center hits. Actual device cause unconfirmed, manual retest required. No database or file rewrite changes. Version1.1.3/26, narrow CI pdf-handles Build+App PdfViewportTest; private draft fallback retained.
---
# 09.12.2026 — corrected PDF handle scope (1.1.2)
Owner corrected the immediately preceding clarification: the bottom-center handle is problematic in BOTH reading crop and cover editing, at minimum. Other handles are relatively functional; do not infer all fail. Existing visible marker size and appearance explicitly approved; do not enlarge/redesign. Prioritize shared bottom-edge hit testing, measured preview bounds, gesture acquisition and possible interception by controls below preview, including differences between modes. Root cause not yet verified. Change invisible hit targets / routing / geometry only as required. Acceptance on device: reliably acquire bottom-center handle and drag vertically in both modes, including full-page default and after other edits; preserve other handles and appearance. Documentation only; no code or CI changes. This entry supersedes inconsistent earlier scope descriptions.

---

# 09.12.2026 — clarification of PDF handle feedback (1.1.2)

Supersedes the preceding broad handle report where inconsistent: owner explicitly wants existing visible handle size and appearance unchanged. Reading crop works relatively normally; reproducible trouble is in COVER mode, specifically the bottom-center handle. Do not redesign visible markers or assume all eight handles fail. Prioritize reproducing bottom-center acquisition/drag in cover mode versus ordinary reading crop at the same page, including default full-page area, portrait/landscape, available preview height and mode transitions. Inspect shared geometry, pointer input measurement and mode-specific layout (cover lacks batch-apply button), bottom-edge hit testing, competing corner targets and gesture delivery. Actual root cause unconfirmed. Expand invisible interaction zones or fix gesture geometry as needed, preserving visible appearance and precise sliders. Acceptance: bottom-center cover handle responds reliably to normal touch and vertical drag; ordinary crop behavior must not regress. Documentation only; no code or CI changes.

---

# 09.12.2026 — Arcanum 1.1.2 device feedback: PDF crop handles

Owner reports severe touch interaction failure in PDF editor (example: cover editing): could not grab the crop handles at all. Mark actual-device handle acceptance FAILED, despite passing host geometry tests in CI285. High priority for next update; applies to both cover and reading crop (shared PdfCropPreview). Current source has visible 5dp-radius circles and nominal 24dp hit radius, but computes pointer-input page geometry outside awaitEachGesture; drawing uses current Canvas size. Possible stale dimensions after layout/rotation or dialog measurement, coordinate mismatch, or input interception; specific cause not yet verified. Do not treat increasing radius alone as a sufficient fix.

Requirements: use a single shared page/handle geometry for drawing and hit-testing, recompute using actual measured Canvas bounds per gesture, ensure edge and corner targets remain inside touchable surface, larger visible handles and generous touch regions (evaluate 64–80dp diameter), drag anywhere along a side, corner selection with deterministic overlap resolution, active-handle feedback immediately on touch and smooth movement without snapping/jumps. Preserve simultaneous two-axis corner drag, independent side drag, min crop dimensions, rotation and precise sliders. Verify actual portrait/landscape device, especially cover editor, default full-page border, short/narrow page and overlapping targets. Device acceptance: all eight handles can be acquired on first normal touch, including touches slightly off visible markers; side drag works along its length, no dead zones or unintended scroll. Add regression tests for measurement changes and gesture routing, not geometry alone. No implementation/build during this feedback checkpoint.

---

# Arcanum 1.1.2 candidate — 09.12.2026
User corrected prior thumbnail acceptance: only once did Files picker preview work. Keep open; add bounded retry (3 attempts) and AssetFileDescriptor video source fallback plus frame-at-zero fallback. Auto-tags confirmed on device; redundant manual/auto tag list below assignments removed. People directory sort now mirrors tags (name/date/active distinct media count, direction, independent prefs); old unknown creation dates remain NULL. Additive Room v11→12: person createdAt, media pdfCoverSpec and continueHidden, pdf_page_crops with original-page coordinates. Unified PDF editor (crop/pages/cover) with staged save/discard, 8 handles and ~48dp hit diameter, precision controls, original-page selection and ranges/even/odd/all, per-page saved reading crops, rotation transforms, persistent hidden pages and custom page+crop cover with cache revision. Source PDF bytes unchanged, export original. Actual file rewrite not implemented: requires vetted writer, verified output and crash-recovery replacement; no rasterization workaround. Continue list remove one/all (confirmation); preserves tags/files/positions/bookmarks/watched status, reappears when reopened from library, series resume intentionally ignores hidden marker. Version1.1.2/25; targeted CI pdf-catalog Build/Core migration+catalog queries/App relevant tests, no emulator; private draft fallback. Actual device UI, SAF reliability, source encryption behavior and performance pending; no new signed release yet.
---
# 09.12.2026 — Arcanum 1.1.1 manual feedback / next PDF editor design

Owner confirms automatic tag selected-row behavior and import thumbnails work on device. Mark those two acceptance items passed; no new evidence on video speed, PDF fullscreen or other acceptance items. Remove redundant manualLabels and ImportTemplateDetails below import assignment summary (including collection row); keep effective tag count, the unified selected-tag picker and confirmation semantics. Do not remove internal manual/automatic provenance or actor template behavior.

PDF editor next scope requested by owner:
- Refine UI into cohesive document editor with large preview, crop, page management, cover selection, and explicit save. Proposed interaction: eight handles (four corners and four side midpoints), generous invisible ~48dp touch targets with nearest-edge/corner arbitration; corner drag updates both axes; avoid accidental scroll/pan, preserve exact +/-0.5% controls as optional precision mode. Test compact portrait/landscape, overlap and short crop regions.
- Batch crop to user-selected original page indices, not just current/all. Thumbnail multi-selection, select current/all, ranges and deselect; display selected count; preview shared crop and explicit application. Do not modify unselected pages or erase unrelated per-page overrides. Existing exclusions must remain meaningful; exclude hidden pages from default selected set, permit restoration in page editor. Original-page indices until physical save.
- PDF cover: current PrivatePhotos.kt always renders page 0 for PDF, cache key has no PDF cover revision. Add persistent selected original page as cover, optional crop region for the cover separately from reading crop if feasible, reset to default. Cover changes invalidate only this material thumbnail, no document raster rewrite. Remap selected cover after page deletion; if removed choose first remaining page and surface decision. No schema reuse of video-only time semantics without explicit design.
- Owner requests actual modified PDF save with previous tags preserved, not just reading overlay. Treat as separate transactional document rewrite, explicit save vs reversible reading preview. Current PdfEngine wrapper renders/searches/selects/reads outline; no PDF rewrite/save method. Need verify suitable offline writer supporting actual page removal and page box transforms without rasterizing text; assess encryption, rotation, annotations, links, forms, outlines, signatures and unsupported cases. Do not silently flatten, remove encryption, break bookmarks or overwrite source on failure. Preserve same media ID and relations (tags, favorite, category, collection, title, description); update size/hash/page count and derived caches, remap reading position/bookmarks/hidden pages/cover by old-to-new page index. Atomic/recoverable staged replacement coordinated with filesystem and Room, validate reopened output, hash and page count before commit, authorization checks and crash recovery; original remains recoverable until transaction fully committed. Explicit confirmation and optional original backup/save-as-copy; do not delete last page. For unsupported features fail closed, leave original untouched. CropBox alone may hide rather than erase hidden content; no redaction claim. Real save implementation requires chosen writer, fixtures and migration/recovery tests; not implemented or qualified. No new build/CI on this feedback checkpoint.

---

# Arcanum 1.1.1 candidate (24) — 09.12.2026
Implement 1.1.0 device feedback: effective automatic tags selected in ordinary tag picker with count and provenance; auto contributions fixed while selected person supplies them; preserve existing manual overlap, no DB/schema change. Bounded SAF thumbnail fallback via sampled image decode and scaled retriever video frame, API26 video placeholder, content URIs only, async and auth gates; unsupported providers still show icon. PDF protected fullscreen window, direct page-editor action, four-edge crop in expanded dialog with horizontal/vertical modes, two controls per mode and neutral text, one page default or explicitly all (replaces previous page overrides), min 20% each dimension; shortened measured height; crop still session-only, resets on rotation. Persistent hidden pages unchanged, source bytes and export unchanged. Video: bounded +/-750ms sync seek for gestures/timeline, explicit time exact; immediate pending target, cumulative double-tap target; latest-request seek diagnostic IDs, discontinuity/READY/frame callbacks separately recorded and missing callback expires at 2.5 seconds; source setup/READY elapsed added. No actual device latency measurement, reuse/preload not implemented (per-item ownership and layout gate retained); exact first post-seek callback correlation is best effort, no performance claim. Version 1.1.1/24. CI device-fixes Build and targeted App only, no database changes; Core historical success CI272. APK fallback exact SHA private draft retained, new artifacts retention 1 day. Manual acceptance required.

---

# 09.12.2026 — additional 1.1.0 manual feedback: import and local playback

Pending next update; owner observations, not claimed fixed. Earlier PDF backlog remains in force. No new build or CI during feedback collection.

- Import tag selection: owner confirms automatic template preview appears (example person Миуз → tag Азио), but actual tag row remains unselected, title says Выбрано: 0. Remove separate automatic-tag header from tag picker; render effective union of manual IDs and actor-template IDs as the normal highlighted selected rows with checkmark, count unique effective IDs, show unobtrusive provenance on automatic rows (compact inline label, not separate duplicate list). Selected rows must be visible even when paginated or filtered, no duplicates. Preserve separate manual draft and automatic contributions; do not write automatic union back as manual selection. An active automatic contribution remains selected while actor supplies it; manual overlap survives actor removal; if suppression/overrides desired, agree separate semantics instead of silently fighting DB trigger. Confirm effective union limit and loading state, multiple people sharing tags, cancel draft, selection/deselection and actual imported assignments. Existing post-import independent tags unchanged.
- Incoming SAF file preview: owner reports no thumbnail for selected 75.80 MB MP4, only type icon. Current GalleryThumbnailLoader calls ContentResolver.loadThumbnail on API29+, catches provider exceptions and returns placeholder. Root cause for this specific file not confirmed. Lower priority; add bounded asynchronous local URI fallback (MediaMetadataRetriever for video / sampled decode for image), no full copy, no network retrieval, no import delay, auth/cancellation and bounded cache. Keep fallback icon if source unsupported. Test actual DocumentsProvider on device.
- Video: owner reports slow opening still and seek sometimes takes almost 1 second despite offline storage. Current LocalVideoPlayer recreates ExoPlayer per URI, uses progressive FileDataSource, default seek policy and direct seekTo calls; drag commits once on release already. No measured latency breakdown yet. Treat as performance priority, not a network problem. Instrument monotonic tap→owned file check→player/source/host prepare→READY→first frame; seek requested→discontinuity→buffer/READY→first post-seek rendered frame, separate resume/timeline UI feedback. Evaluate keyframe distance/GOP, codec/decoder and storage contention; compare exact vs bounded sync seek on gestures (explicit precision operations remain exact), coalesce rapid successive seeks, update displayed target immediately while actual frame pending. Profile real device, preserve position saves, authorization, pause/lock/release and NativeVideoHost layout gate. Finish previously deferred session reuse and next source preparation only if safe and justified; no parallel decoder, no promise of instantaneous precise seek. Benchmark representative local MP4s, distinguish actual frame latency from 200ms timeline polling. Do not claim optimization based solely on host tests.

---

# 09.12.2026 — Arcanum 1.1.0 device feedback / next update backlog

Owner screenshots and remarks (1.1.0, versionCode 23); pending, not implemented. Do not start new APK or CI for this documentation checkpoint.

1. PDF fullscreen coverage: screenshot shows a strip of the underlying library toolbar above the document (All/search/calendar/filter/sort/select/grid). Viewer background must cover the entire window, including upper system inset, in portrait/landscape, controls visible/hidden and nested editor transitions. Compare established ProtectedFullscreenWindow / ML viewer window sizing; keep controls within safe system insets and preserve security. Exact root cause requires device verification.
2. Crop editor: replace "Потяните золотую границу..." with neutral concise "Перетащите границы или уточните положение с шагом 0,5%." Both left and right boundary controls exist in PdfCropDialog.kt but owner sees only one in the current viewport. Rework layout so preview, both independent values, both fine-adjustment controls, both AppSlider tracks and confirmation remain accessible; preferably both controls visible simultaneously on ordinary portrait viewport, compact adaptive layout and scroll fallback for constrained heights. Preserve independent edges, presets, direct dragging and +/- 0.5%; no raw sliders. Verify moving both boundaries and reopening editor in same session, small-screen/landscape layout.
3. Manual removal of blank pages: current 1.1.0 feature is persistent non-destructive exclusion under PDF thumbnails → Править, not rewriting the PDF. Verify discoverability, hiding consecutive blank pages, restore selected/all, persistence across reopen, original page numbering, bookmarks and search restore. Provide a clear direct entry to page editing if existing path is obscure. No automatic deletion. Last page cannot be excluded. Owner also reports defective PDFs with text/image on only roughly one third of a page and the remaining blank background. Proposed next feature: manual top/bottom crop as well as left/right, with per-page adjustments (and optional explicit apply-to-all), so white gaps do not consume scroll height. Maintain original bytes, original-page coordinates, text/search/bookmark mapping, native bounded rendering and reversibility; vertical crop must reduce measured reading height, not only mask white pixels. Do not assume genuinely blank pages from absent text layer: scans/images may contain content. Arbitrary internal gaps/reflow and destructive PDF export are not approved implementation scope yet; discuss if needed.

Device checklist for 1.1.0: import actor template preview and manual-tag union/removal before import; source thumbnails; saved/skipped/failed counts and specific reasons; video startup / next / seek (measured improvement not yet established), auto cover selection and manual cover preservation; PDF pinch/double-tap/+/- zoom, continuous scrolling and X lock, left/right crop and independent edges, persistent page exclusions and restore; root double-back within 3 seconds, existing data and update migration. Owner has reported only the above PDF observations so far; remaining checks not marked passed. Latest signed version unchanged; no new tests or build.

---

# Arcanum 1.1.0 — PDF page editor and delivery fallback
CI270 on 033f7ea: Plan, SDK, Core and App SUCCESS; release Gradle BUILD SUCCESSFUL and privacy/unsigned APK audit PASS; Build artifact upload failed (quota). No reusable APK from that run. Add non-destructive manual page exclusion editor under thumbnails; persistent per-document original page indexes in Room table pdf_hidden_pages with additive 10→11 migration and FK cascade. Never remove all pages, restore selected/all, existing bookmarks retain original numbering; explicit restore prompt when jumping to excluded page. Trash/session-only views cannot write persistent changes. Crop preview draggable edges and +/- 0.5% fine adjustments. Source PDF bytes unchanged, exports still original. Crop remains session-only. New targeted pdf-edit-preview Build, Core migration chain tests, App PdfViewportTest; previous import/player test results historical and unchanged feature code. Normal artifact delivery preferred; if upload fails, exact-run cache bundle checked by separate restricted private delivery job creates draft release only in private repo with verified SHA/checksums. No key in CI, no public release. Draft download may require manual owner download/upload for local signing. VersionCode23 unchanged. New checks and actual device gestures pending.

---

# Arcanum 1.1.0 — PDF reading / CI quota recovery
CI269 cancelled after shared SDK verification succeeded but upload failed due GitHub artifact storage quota; Core did not execute tests, App/Build cancelled. Reuse existing pinned Actions cache instead of duplicating SDK jars as artifact, verify every restored SDK and resolve locally on miss; targeted playback-import uploads only Build artifact, retention 3 days for new result artifacts. APK upload remains required, quota can still prevent delivery. Add continuous PDF scale 1–5x across pages, explicit +/- and reset, bounded horizontal drag and X lock, vertical list stays scrollable; non-destructive horizontal crop with left/right presets and adjustable borders (min 20% width), applies to all pages in active viewer, resets on rotation/close; switches to vertical reading when applied. Crop and lock session-only, original document and existing bookmark schema untouched; saved zoom remains. Native visible tile rendering retained for nonrotated vertical reading. Add geometry tests to existing playback-import scope. No emulator; touch behavior, crop rendering and device performance still need real-device acceptance. Candidate versionCode23 unchanged.

---

# Arcanum 1.1.0 candidate
Owner-approved import and playback improvements plus double-back exit. Start local playback independently of catalog navigation, remove duplicate unused rank queries, pause gallery thumbnail loads and metadata refresh during viewer, measure first-frame and file-ready elapsed time in extended journal. NativeVideoHost and player lifecycle remain intact; reuse/preloading/seek tuning not yet implemented and require device profiling. Automatic covers use stable per-item pseudo-random interior keyframes (15–80%, max three candidates, shared retriever); manual covers unchanged, old derived caches lazily replaced. SAF visible rows load provider thumbnails asynchronously via existing bounded cache (API29+, unsupported provider/API shows icon). Import selection previews actor template labels live, keeps manual IDs separate, snapshots union on confirmation (existing 100-tag bound, visible warning), existing DB trigger continues to apply current templates at publication. Preserve duplicate skip location code, display historical unknown location honestly; separate bounded issues list plus counts and per-row retries. No global bulk retry or link to a specific matched media record (not stored). Double back within 3s on root library only, resets on pause/navigation, no change to other routes. Version 1.1.0 code23. Targeted CI playback-import Build, Core three DB classes, App eleven affected classes; no emulator or broad tests. Device timing and visual acceptance pending. No schema migration.

---

# Arcanum 1.0.1 — source dialog compilation recovery
CI263 (47779030808), SHA 1b9d22f0827f507cbc82428e15d52ada5ece2a30: Plan/SDK/Core SUCCESS, Build/App failed at Kotlin compile, both on PersonExtrasActions.kt:111:37 weight outside ColumnScope. No App tests executed on that SHA. Wrap sources dialog content in explicit full-size Column; weighted lazy list retains fixed footer, add actual dialog layout/add/cancel regression to existing AssignmentDialogLayoutTest. Database code, schema, version and auth unchanged. Narrow people-ui-retry runs Build and the same two App test classes, not Core (database code unchanged from successful CI263). No emulator or signing. Results pending.

---

# Arcanum 1.0.1 — candidate
Owner-approved person sources and permanent tag templates. Room 9→10 additive person_sources and person_auto_tags tables with foreign-key cascades only for the corresponding metadata. User-entered named HTTP(S) links open only on explicit tap via external ACTION_VIEW; no INTERNET permission, no media URI/attachment/credentials passed. Sources add/edit/delete; two compact outlined controls in PersonDetails, existing assignment picker for autotags. Direct new media_people insert (including import/bulk) copies template tags to ordinary media_tags atomically; duplicate insert does not regenerate manually removed tags; no reverse deletion on unassign/template removal/person deletion. New templates optionally apply to existing active directly linked photos/videos, never to derived collection/marker links or trash. Merge preserves sources and templates; tag merge preserves template references. Newly created links during person merge receive existing target templates, before copying source templates; no general retroactive propagation. Existing tag deletion remains global. Schema upgrades and old migration test chains retained; synthetic additive v9 boundary fixture plus historical export-based fixtures. New targeted people-preview CI: release Build, all database unit tests, App ImportServiceTest and AssignmentDialogLayoutTest; no other Core modules or emulator. New versionCode22; signing and manual device acceptance pending.

---

# Arcanum 1.0.0 — 07.12.2026

Owner considers the current product the first full 1.x version and explicitly requests removal of the preview suffix and build-only CI. VersionName 1.0.0, versionCode 21 (previous signed Preview.19 code20), unchanged applicationId com.domenota.arcanum and signing certificate. Includes b33f311: separate temporary gesture-seek timeline from global viewer chrome, preserve hidden action panels, suspend chrome auto-hide while scrubbing, add targeted overlay regression (not executed yet). Requested [ci build] only: no repeated tests, lint, Robolectric or emulator. This is the owner's private device build, not a declaration of completed full functional/security acceptance or a public distribution; existing pending device checks remain open. No signing before exact-SHA assembly and provenance verification.

---

# Preview.17 — signed


## Preview.17 signed — 06.12.2026
UI-REV-116–125 import and UI refinement package. CI251 (47661065195), SHA ee8088d639faef13d40414d6ec373ee9110ef779: Plan, shared Robolectric SDK, targeted App and Build SUCCESS. Explicit import-preview scope, not full Core/Lint/UI/emulator acceptance. Build artifact 15992752468, archive SHA256 7884323e22be029ae4606761549c8744dd0ca8c89a243025de2bc4818a13ae28 verified; scope.txt exact SHA, import-preview/all/Build/success. Unsigned APK 37406226 bytes SHA256 3de5fdfb215f78492fa817634d92d23409ca7260324b1c1e4a1d2922c48581cd. Existing official Build Tools 35.0.0 artifact 15979293118 SHA256 07e84f203e9aaab0f8b92d0858ef39afd3201e49a802c803a5a39e4f8534fc77 and individual checksums verified. Signed Arcanum-0.1.0-preview.17.apk, 37477787 bytes SHA256 54b43b9f908cbb66f00abed026064e0031a31b26842fccc6d4e0453ac5a1d68c. Original RSA4096 certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, verified against signed Preview.16 and existing local record. One signer, v2/v3 PASS, zipalign -c -P16 PASS, all 758 original ZIP entries byte-identical and CRC PASS; three META-INF signing entries added. Manifest com.domenota.arcanum, versionCode18, versionName 0.1.0-preview.17, minSdk26 target35, no INTERNET, allowBackup=false. Temporary signing workspace removed; existing source credential files unchanged. Private APK delivered, no public release. Update over Preview.16 without uninstall. Device acceptance remains pending, especially draft retention on ordinary background/rotation and revoked source access, gallery sort/navigation, queue resume visibility, search clear, auto-load, startup symbol. Draft is process-memory only; gallery explicit lock/screen-off still clears it. No durable process-death recovery claimed.

---

# Preview.17 — import and UI candidate


## Preview.17 candidate — UI-REV-116–125 (06.12.2026)
116: single-field tag/person/collection metadata editors from file menu use expanded shared picker, selected count, weighted single list, search and fixed footer; accepted ALL tab layout unchanged. 117: clear X in directory, parent/cover, library, filter, annotation, portrait, series, material/merge and PDF text search fields; existing search remains open and clears only its text/query. 118: local gallery import date added/name/size and reverse; non-private sort preference; stable ID ties, unknown date/size partition last. Provider ordering precedes bounded 100-row Paging windows; no entire media list materialized for sort. Rank, calendar and fast-scroll use current provider ordering; selecting all still uses existing identity cursor because display sort cannot change membership/series numbering. Provider/real handset performance and compatibility pending.
119: pure successful count receipts no terminal full stop, same notice source; partial warnings preserved. 120: terminal operation screen primary «Продолжить импорт» opens existing source chooser, secondary «В медиатеку», history preserved. 121/123: traced existing raster artwork (blob ef1265a1d0e7ed37dc01f0f72a12d2196fe08ae3), circular ring, A and arc crossbar, flat #FFC000 transparent vector only for startup, programmatic pulse retained, launcher unchanged. No generated replacement. 122: explicit runtime start admission with 60s permit-matched expiry, generation on admission/register/finish; queue reads fresh summary on transition and gates resume/cancel/move/terminal controls until current query epoch settles. Preserve existing permission, source removal, worker and durable batch rules. Device observation still to verify; no claim exact original timing trace.
124: in-memory Activity ViewModel owns gallery session/draft across ordinary background and rotation; IncomingImport owns document/share draft. Retain mode, duplicate policy, assignments, pending people/tag/collection picker choices, series and season/episode, confirmation state and selected source identities. On authorized remount revalidate provider grants/URI metadata and rerun move preflight; mismatched sources fail closed and clear confirmation parameters, no automatic enqueue. Explicit cancellation/new session/confirmed enqueue clear draft; existing gallery screen-off/manual-lock discard retained. No private draft in Bundle, disk or logs; process-death durable storage not implemented in this candidate (owner reported normal minimization). No security gate bypass. 125: automatic near-tail load in both shared assignment list variants, series picker and filter list; lazy rendering and page-sized growth, stable keys, no manual «Показать ещё» in assignment/filters; unrelated history controls and directory page arrows retained. Search/create rules and transaction semantics unchanged.
Version 0.1.0-preview.17/code18, no database migration. Explicit narrow [ci import-preview] adds an opt-in Build + App profile for this import-focused package, release assembly and existing release audit/UI-001/host QA, targeted new Preview17ImportTest, ImportRuntimeTest, ImportRunPermitsTest, ImportSourcesTest, GallerySelectionTest, ImportIngressTest, ImportServiceTest and two import authorization Activity classes. Existing profiles/test assertions not weakened. No full Lint/Core/UI/emulator suite. Tests/build pending, no signing yet. Manual acceptance for visual design, actual device lifecycle/source grants, MediaStore sort performance/compatibility, queue button flicker, long list scrolling and original preview regressions.

---

# Preview.16 — signed


## Preview.16 signed — 06.12.2026
UI-REV-115 expanded group assignment pickers. CI247 (47643430251), SHA 42bd2dd36eb3952954fc7bbcc9a3645f699edceb: Plan and Build SUCCESS, SDK skipped. Owner requested build-only; no repeated tests. Artifact 15985112909, archive SHA256 cc2cd93dbc9473a4c774fbadc50ad31b9ebd9011710b781fad2a9bec7b3cf70f verified; scope.txt exact SHA, build/all, successful assembly-only. Unsigned APK 37372786 bytes SHA256 6088a6f066bca63f14f193e6000001f9fbe07008d8219464d9dcc40b2c0fe19b. Existing official Build Tools 35.0.0 artifact 15979293118 SHA256 07e84f203e9aaab0f8b92d0858ef39afd3201e49a802c803a5a39e4f8534fc77 and individual checksums verified. Signed Arcanum-0.1.0-preview.16.apk, 37387422 bytes SHA256 3bbee7e9047eaa9ea2f0cc471ae18b84f6c221bd9b47e8434b74eca04602ccc6. Original RSA4096 certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, verified against signed Preview.15. One signer, v2/v3 PASS, zipalign -c -P16 PASS, all 757 ZIP payload entries unchanged and CRC PASS. Manifest com.domenota.arcanum, versionCode17, versionName 0.1.0-preview.16, minSdk26 target35, no INTERNET, allowBackup=false. Temporary signing workspace removed; existing source credential files unchanged. Private APK delivered, no public release. Update over Preview.15 without uninstall. Device acceptance remains pending, particularly expanded import/bulk assignment list, selection counter, keyboard, portrait/landscape, add/remove and apply/cancel. No repeated runtime or regression tests.

---

# Preview.16 — expanded group assignment candidate


## Preview.16 — UI-REV-115 implementation (06.12.2026)
Owner accepted interactive mockup and requested the existing build-only workflow without tests. ImportAssignmentPicker and BulkActions PERSON/TAG/COLLECTION links now opt into AssignmentDialog expanded=true and shared weighted MaterialLinkChoices list. New GroupAssignmentBody and GroupAssignmentTitle: selected count, search, one list with selected-first gold rows and portraits, 48dp minimum targets, fixed existing footer; safe measured screen/IME height, short/landscape single-scroll mode using accepted Preview.15 components. No new tabs in group picker. Import still allows existing records only, max100 people/tags, one PLAIN collection, existing PDF restrictions; bulk retains add/remove and create policy, disables mode/exit/apply while creating a directory entry, retains original transaction and selection semantics. The approved full MetadataEditor, shared AssignmentDialog implementation and other pickers are unchanged. No database migration or security/permission changes. VersionCode17, versionName 0.1.0-preview.16. [ci build] only; no repeated tests. Handset acceptance pending for group import copy/move and bulk add/remove, large selections, avatars, search, IME/rotation, cancel/apply and existing editor regression. No signing yet.

---

# Preview.15 — signed


## Preview.15 signed — 06.12.2026
UI-REV-114 full metadata editor redesign. CI244 (47640981246), SHA 881d850ac2750a9844fbcb917ba8ccc6d6d8389b: Plan and Build SUCCESS, SDK skipped. Owner requested build-only; no repeated tests. Artifact 15983479405, archive SHA256 2896f1cba23adcc9c055397f62e346cd8f5cc4912f01c9eebc3c5377fc522ab1 verified; scope.txt exact SHA, build/all, successful assembly-only. Unsigned APK 37372782 bytes SHA256 eec2ba901632f6eacda01b89afc82527c4629feba10e8dd4b417a890b2843f4c. Existing official Build Tools 35.0.0 artifact 15979293118 SHA256 07e84f203e9aaab0f8b92d0858ef39afd3201e49a802c803a5a39e4f8534fc77 and individual checksums verified. Signed Arcanum-0.1.0-preview.15.apk, 37387422 bytes SHA256 95ce36ea77d5dfe51413d49835a13a4da23013fc8a5520feec4f257f6bd81872. Original certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, verified against signed Preview.14. One signer, v2/v3 PASS, zipalign -c -P16 PASS, all 757 ZIP payload entries unchanged and CRC PASS. Manifest com.domenota.arcanum, versionCode16, versionName 0.1.0-preview.15, minSdk26 target35, no INTERNET, allowBackup=false. Temporary signing workspace removed; existing source credential files unchanged. Private APK delivered, no public release. Update over Preview.14 without uninstall. Device acceptance remains pending, especially active tab viewport, draft preservation, keyboard/landscape, tags/people/collection assignment and save/discard.

---

# Preview.15 — metadata editor candidate


## Preview.15 — UI-REV-114 implementation (owner approved 06.12.2026)
Full MetadataEditor now opens adaptive protected surface, width up to 600dp, remaining measured safe/IME height rather than fixed 560dp. Compact title/name and category/tag/people/collection selector with counts and selected gold state; active section alone occupies weighted viewport. Assigned and available records in one LazyColumn, selected first, check/add actions, 48dp minimum targets, portrait rows, matching/search/create/paging in same list. Removed nested 96dp selected-chip and 76dp dense result scrolls from ALL editor only. Start at Tags; PDF keeps title/description/tags only. Short/landscape layout puts headers/search in same scroll body, chosen per orientation to avoid relocating focused controls when IME changes. Save/Cancel fixed footer; all draft fields retained across tabs, nonempty tag query preserved and save gate unchanged with visible return-to-tags action; no implicit creation. During directory creation, tabs and exit/save disabled until completion. Existing single-field, import/bulk, cast and other dialog layouts unchanged. Existing metadata transaction, authorization, privacy, creation/alias matching, category and PDF restrictions, discard behavior unchanged; directory creation still follows existing immediate catalog create behavior. Existing UI tests retained; owner asked no extra test run, so [ci build] only, no database migration. Code16/version 0.1.0-preview.15. Actual portrait/landscape/IME and large selection hand acceptance pending; prior CI239/241 results do not cover this redesign.

---

# Preview.14 — signed


## Preview.14 signed — 06.12.2026
CI239 (47633663768), SHA 136132c28a8b5ae3a7d75d8d28ac3136706a3ffe: Plan, SDK, Build, Lint, Core, App SUCCESS. UI-REV-113 subsequent timeline touch-band adjustment, owner explicitly requested assembly only without repeated tests. CI241 (47635871297), SHA 1c179214dbcdaced309afdd640de8d3ef395e301: Plan and Build SUCCESS, SDK skipped. Artifact 15981762749, archive SHA256 ce5d2d1bdf36ec47092f061b1f63f060473627d01fa0c83d045e6cfe4e3be472 verified; scope.txt exact SHA, build/all, successful assembly-only. Unsigned APK 37356402 bytes, SHA256 d4760da881aa8a824874e863f5f9c61ea7c56f73878742e13d7e08c799ea2226. Existing locally available official Build Tools 35.0.0 artifact 15979293118 SHA256 07e84f203e9aaab0f8b92d0858ef39afd3201e49a802c803a5a39e4f8534fc77 and individual file checksums verified. No additional CI or key upload. Signed Arcanum-0.1.0-preview.14.apk, 37371038 bytes, SHA256 36c106fc8074f01442a5f641cf684da61f7915140401235d15d428706de84bab. Original RSA4096 certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, verified against signed Preview.13. One signer, v2/v3 PASS, zipalign -c -P16 PASS, all 757 ZIP payload entries unchanged and CRC PASS. Manifest com.domenota.arcanum, versionCode15, versionName 0.1.0-preview.14, minSdk26 target35, no INTERNET, allowBackup=false. Temporary signing workspace removed; existing source credential files unchanged. Private APK delivered, no public release. Update over Preview.13 without uninstall. Device acceptance remains pending, particularly 8→9 migration, prepared previews, section restoration and final timeline touch path; previous CI239 tests do not cover the final UI-REV-113 adjustment.

---

# Preview.14 — final timeline adjustment, build-only


## Preview.14 final touch-area adjustment — UI-REV-113
CI239 (47633663768), SHA 136132c28a8b5ae3a7d75d8d28ac3136706a3ffe, completed SUCCESS: plan, shared SDK, Build, Lint, Core, App. Owner explicitly approved UI-REV-113 and requested build-only after the adjustment, no repeated tests. Keep version 0.1.0-preview.14/code15 (not yet delivered). Shared AppSlider adds opt-in 48dp explicit input band used only by GalleryVideoChrome. Same 4dp stroke and 12dp circle, unchanged center/row/insets and existing default input for all other callers. Consume first down inside band, track same pointer to release even outside bounds, use radius-aware X and RTL mapping, cancellation clears transient scrubbing and timeline ownership. Accessibility setProgress and disabled duration state preserved; actual seek still protected by existing authorization callback. Hidden/locked chrome has no timeline. Existing VideoGesturePolicy and native player untouched. Updated UI-001 exact approved source, no raw slider exceptions. Build-only workflow requested [ci build]; current workflow skips UI-001 and repeated host/Android tests for build tier. Prior CI applies to prior SHA, not this new input path. Manual device check required for tap/drag near edges, crossing band from video, cancellation/lock, portrait/landscape, and unchanged video gestures. No signing yet.

---

# Preview.14 — candidate (06.12.2026)


## Preview.14 implementation candidate — UI-REV-107–112 (06.12.2026)
Owner resumed full agreed package, added 112 during implementation: show existing profile portraits everywhere people are assigned to materials. Reuse PersonPortrait in common AssignmentResults, selected chips and people filters; fallback person glyph, no new portrait file or permissions. Includes metadata, bulk assignment, import and series cast through MaterialLinkChoices.
107: explicit settings action prepares eligible active verified videos in sequential pages; existing plans/encoding reused. Prepared files in private filesDir/prepared-video-previews, separate from ordinary 128 MiB cache, valid cache entry promoted by rename, no auto eviction of prepared files. Show progress, cancellation, resume scan, worst-case storage estimate, separate storage usage/clear, deletion cleanup. Stop on leaving settings, pause/lock, disable previews, power saver/thermal, low space or transfer contention. No original modifications; unverified and trash entries excluded.
108: three sort keys, both directions, stored non-private preference, SQL ordering before pagination. Room 8→9 nullable tag createdAt; existing dates unknown (last in date sort); new tags timestamped and rename preserves identity/date. Added database tests.
109–110: shared three-second circular undo notice (accessibility recommended timeout respected) with undo/close, per-operation generation; expiry dismisses receipt only, not trash item; bulk notice after actual move. Permanent-delete icon and label both error red, disabled neutral. Existing restoration and purge guards retained.
111: process-local NavigationMemory ViewModel, separate section/list/grid/scroll/filter/detail states; directory and person selection revalidated on entry; main tab remembered; library query and season-specific sessions, stable item anchor + rank fallback resolved before Paging loads. Tag wrapping list uses pixel scroll, lazy directories use IDs/index/offset. No private navigation content written to preferences or saved-instance Bundle; no automatic playback restoration. Existing selection mode retained alongside its DB selection so it cannot silently select old items; destructive confirmations never retained. Bounded memory; cold process restart not promised. Annotation and journal positions retained. Existing root Back/chrome model maintained.
112: portraits as above. Tests added for timestamp and sort/eligibility, old migration NULL, isolated navigation anchors and separate prepared preview cleanup. All results pending. Preview.14 code15. One [ci preview] Build/Lint/Core/App/UI-001, full host UI/emulator intentionally deferred. Physical acceptance pending, including series autoplay and restoration of real paging positions. No signing/release yet.

---

# Preview.13 — signed, 06.12.2026


## 06.12.2026 — Preview.13 signed, private device acceptance
CI232 (47628030652) exact SHA 15d876fd5756ff4b5932fce820d554ab1226a438: Plan/UI-001, shared SDK, Build, Lint, Core, App all PASS; full host UI/emulator intentionally deferred. Build artifact 15978563901 archive SHA256 2f79aecae845b49276ad7c3b8c4491f11e55e8e76cc37c1d88686d5c8ecb52ef verified; scope.txt confirms exact SHA, preview/all, Build success. Original unsigned release 37307250 bytes, SHA256 fce68f4470f3e5eb95dd90645f1ee37f246ba4ef1cac0f277a5f21c6ceb217fc. Existing private key recovered locally; certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, RSA4096, one signer, unchanged. Official Build Tools 35.0.0 retrieved via isolated work/signing-tools-preview13 branch and tools-only workflow 47630286976; official archive verified against previously recorded SHA256 bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88. Tools artifact 15979293118 SHA256 07e84f203e9aaab0f8b92d0858ef39afd3201e49a802c803a5a39e4f8534fc77 and extracted file checksums PASS. No app recompile, Android test rerun or key upload. Signed Arcanum-0.1.0-preview.13.apk, 37321886 bytes, SHA256 56f4661f91ecceead40badba699e61dc85fc02908dec8cf4a0136502f6e260aa. apksigner verify v2/v3 PASS, zipalign -c -P16 PASS, all 757 ZIP payload entries SHA256 identical and CRC PASS. Manifest com.domenota.arcanum, code14, version 0.1.0-preview.13, minSdk26 target35; no INTERNET, allowBackup=false. Temporary local key/credential copies removed, source key unchanged. APK privately delivered, no public release. Update over Preview.12 without uninstall; verify DB7→8 preservation and COPY/MOVE with disposable files. All device acceptance still pending; video preview failure root cause remains open.

---

# 06.12.2026 — Preview.13 candidate (0.1.0-preview.13 / code14)

Combined UI-REV-094–106 implementation; see docs/PREVIEW8_FEEDBACK.md. All source edits staged as one push, no intermediate Android runner. New Room migration 7→8 preserves existing catalog and queue and adds optional durable import assignments. UI-001 exact-source comparison verified in source review; CI results not yet known. Mandatory preview tier (Build/Lint/Core/App with preflight) requested; full UI/emulator deferred. Device video preview failure not diagnosed yet: new stage-specific diagnostics and actionable error text added. Signing and real-device acceptance pending. Last signed device build remains Preview.12, CI221, SHA 1e4790da3f8684f6c1240ae54ec9dc636f049f90. No key change or external release.

---

# 05.12.2026 — Arcanum 0.1.0-preview.4 подписан, private device preview

Автоматическая приёмка: run 47434463760, exact 2b62b99165b20d90b491356f03fa177085d7045f — Build/Lint/Core/App PASS. Последующий UI-only run 47438486134 exact 5a3e04392d52d527fac9f5fd031cfe8e9f41bfed PASS, UI policy 47438486249 PASS. Сверен diff 2b62b991...5a3e043: изменены только host test classes/fixture, список UI test classes в app/build.gradle.kts и PROGRESS.md; production source, resources, dependencies, release packaging неизменны. Повторная сборка не выполнялась. Подписан именно ранее принятый unsigned release из Build artifact 15895167114, scope.txt SHA=2b62b991..., STAGE=Build, STATUS_BEFORE_UPLOAD=success.

Unsigned SHA256 da6d58ee1e72551aa2bc9f896d0e95633b04c2c725b7f05392b98f9dabf47b27, 36265242 bytes. Signed Arcanum-0.1.0-preview.4.apk SHA256 23bec4cc6f46d54724d487839e4c273702bf848582f449eca542bfff3e8d3e51, 36279218 bytes. Package com.domenota.arcanum, versionCode5, versionName 0.1.0-preview.4, minSdk26 target35, ABI arm64-v8a/armeabi-v7a/x86/x86_64. Использован прежний приватный ключ, сертификат RSA4096 SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, совпадает с предыдущими версиями. Trusted Android SDK Build Tools 35.0.0, archive SHA256 bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88. apksigner verify v2/v3 PASS, one signer; zipalign -c -P16 PASS. SHA256 каждого из 805 ZIP payload entries идентичен unsigned; CRC PASS; manifest package/version/no INTERNET/backup disabled PASS. Секреты не помещены в GitHub, CI, отчёты или артефакты. Подписанный APK передаётся приватно владельцу, не публичный релиз. Device acceptance остаётся открытой: update поверх preview.3 без uninstall, тестовые disposable files для фактического MOVE/SAF/MediaStore/фоновых операций/purge; нативная проверка не заменяется host CI. Полнота native third-party notices остаётся отдельной сверкой.

---

# 05.12.2026 — UI recovery: fixture lifecycle synchronization

Run 47436771785 exact 40fdd59: 35/36, no font ZIP exception; isolated SDK35 reaches actual UI test, fails with SQLiteClosable.acquireReference "attempt to re-open an already-closed object". XML artifact 15895759250: SourceRemovalDao_Impl.markInterruptedUnknown via Room transaction executor, MainActivity.kt:194 (authorized journal recovery LaunchedEffect); suppressed unexecuted main looper runnables. Existing fixture closes shared catalog in @After while that asynchronous recovery can still be active after preview returns. Test-only fix: after restoring busy=false and verifying preview, wait boundedly for real MoveOwner.reconciled on UI thread, then reassert no import side effects. Keep separate JVMs, both SDKs, all original gate assertions, production unchanged. No sleeps, no exception suppression, no skipped tests. Run only UI; prior 2b62b991 Build/Lint/Core/App unchanged. Outcome not yet verified.

---

# 05.12.2026 — CI v4 recovery: четыре этапа GREEN, отдельный UI

Run 47434463760 exact 2b62b991: Build/Lint/Core/App PASS; UI XML 35/36, zero skipped. Оба ReauthorizationGateTest API26/35 теперь PASS. Единственное падение MainActivityImportBusyGateTest API35 до @Before/test body, API26 PASS. Стек DefaultNativeRuntimeLoader.maybeCopyFonts:222 → FileSystems.newFileSystem → ZipFileSystemProvider:104 FileSystemAlreadyExistsException. Проверен upstream Robolectric 4.14.1: jar: fonts URI открывается через newFileSystem; ZIP FS process-global, закрытие в конце обычного пути. Решение: разнести именно этот dual-SDK fixture по двум test classes (SDK26 и SDK35) при существующем forkEvery=1; тот же inherited scenario, native SQLite, assertions, qualifiers, без отключения тестов/повышения timeout/подмены security. Оба класса входят в ui и ui-import, исключены из logic; общее число invocations остаётся 36. Это test-only change, production inputs неизменны; предыдущие четыре зелёных этапа сохраняются как evidence exact 2b62b991, Build artifact 15895167114. Один [ci ui], не пересобирать release, не повторять Core/App/Lint. После успеха UI зафиксировать проверку diff и подписывать только оригинальный принятый release от 2b62b991. Нативная QA на телефоне. Результат исправления ещё не подтверждён.

---

# 05.12.2026 — recovery plan preflight

Run 47434371807: mandatory UI/Python PASS; resume guard correctly rejected extra change to legacy tools/ci_verify.sh, no Android jobs allocated. Restored exact legacy script from base; v4 uses ci_stage.sh. No scope weakening, no repeated Android builds. Retry only recovery selection.

---

# 05.12.2026 — CI v4 и устранение ошибки конфигурации

Run 47430829006 exact 5e955d7: UI-001/generateThirdPartyNotices/Debug Kotlin/assembleDebug/Release Kotlin+Java прошли; generateReleaseLintVitalReportModel FAILED (implicit dependency на generated/thirdPartyNotices); release APK acceptance, Lint, Core/App/UI не завершены. Исправлен task-backed asset source и явные dependencies всех Lint consumers на generator. По решению владельца Full без emulator, пять независимых jobs с fail-fast=false; native scripts сохраняются для ручного Visual. Разовый resume guard на точный base + allowlist CI/build/docs. Запуск только assembleRelease, Lint, Core, App, UI; assembleDebug не запрашивается повторно. Gradle на новых runner всё равно может компилировать зависимости при cache miss. Kotlin/app/database sources не изменены. Предыдущий failed run не объявляется принятым. После успеха автоматических checks подписать точный новый release и проверить системные операции на телефоне с одноразовыми файлами. Полнота native upstream notices остаётся отдельной сверкой.

---

# 04.12.2026 — единственная итоговая комплексная проверка функционального пакета

HEAD после реализации фонового export, физической очистки terminal history, opt-in original MediaStore, offline OSS notices и исправления пути reauthorization fixture. Все четыре оставшихся функциональных пункта подключены исходниками; не объявлять пройденными до QA. BusyGate API35 был infrastructure exception, production security не менялась для обхода теста. Предпроверка: импорты Java в build.gradle.kts для исключения DSL shadowing; корректный ELF magic bytes и наличие PDFium .so обеих 64-bit ABI. Один Full включает сборку APK, Lint, privacy/notice/native alignment, все тесты, native emulator. При failure разбирать конкретный шаг, не дублировать Full на каждый fix. Только exact accepted unsigned release подписывать прежним cert. Никаких реальных пользовательских удалений в среде. Полнота native upstream licenses остаётся отдельной сверкой, как и фактический OS MOVE на телефоне.

---

# 04.12.2026 — завершение функционального пакета: лицензии

Добавлен offline экран OSS с локальными полными текстами Apache-2.0 и LICENSE PdfiumAndroid 1.0.32 (upstream johngray1965/PdfiumAndroidKt 3503f076, VERSION_NAME точно 1.0.32). Gradle формирует список реально разрешённых внешних runtime artifacts release и собирает их embedded license/notice/copyright, в том числе из вложенных jars, с происхождением и дедупликацией. Проверка APK требует наличие четырёх assets; контроль всех 64-bit ELF LOAD >=16KiB. Предыдущий unsigned Full артефакт проверен отдельно: arm64-v8a и x86_64, по три .so, все LOAD 16384; 32-bit PDFium LOAD 4096 (не 64-bit 16KiB target). Упаковка/zipalign итоговой сборки ещё предстоит. Отдельный аудит полного набора native third-party notices за пределами предоставленных upstream материалов остаётся не подтверждённым, не заявлять юридически полный список. OriginalMedia исправлен compiler-visible SDK check. Android compile нового пакета ещё не подтверждён.

---

# 04.12.2026 — чтение неизменённых оригиналов MediaStore

Для точного чтения исходного файла Android 29+ требует optional runtime ACCESS_MEDIA_LOCATION; отдельная добровольная кнопка «Доступ к оригиналам» в галерее, не при запуске/не вместе с основными правами. При явном системном согласии чтение использует MediaStore.setRequireOriginal для точного media image/video URI, durable исходный URI в журнале остаётся неизменным. При отказе обычная копия возможна, внешний MOVE всё равно требует совпадающий original hash; исходник не удаляется при сомнении. Нет чтения GPS как данных, передачи или сетевых permissions. SAF независим. Новая permission и native exact source route должны проверяться на телефоне. Добавлены тесты URI allowlist/denial. Компиляция ещё не подтверждена.

---

# 04.12.2026 — физическая очистка истории

Журнал теперь физически удаляет завершённые import/export batches и terminal purge records, по 100 записей каждого типа за транзакцию, с проверкой auth и shared transfer mutex. 30-дневная очистка при открытии журнала, ручная по подтверждённому cutoff; не трогаются файлы, незавершённые/неопределённые операции, частичные/cancelled staging, недавние catalog commit и pending private removal. Отдельные записи смешанных/неразрешённых очередей сохраняются. Убрано прежнее скрытие через hidden_before. Добавлена Room регрессия old/recent/unfinished/partial/authorization. Android не компилирован, Full не запущен.

---

# 04.12.2026 — фоновый экспорт

Добавлена внутренняя non-exported dataSync ExportService: отдельный одноразовый batch nonce через фактический foreground security gate, generic SECRET notification без имён, ограниченный wake lease, START_NOT_STICKY, один активный экспорт. Принятая явно COPY/MOVE очередь продолжается при сворачивании и блокировке, без разблокировки UI. После смерти процесса восстановление только явным продолжением. UI наблюдает runtime, выход из экрана не отменяет работу; пауза/отмена инвалидируют разрешение до выхода worker, повтор не стартует поверх завершающегося run. start/pause transitions не переписывают FINISHED/CANCELLED. Добавлены runtime regression и проверка merged manifest для нового service. Без новых permissions. Код не компилирован, Full не запущен. Нативная QA фонового MOVE и системных уведомлений требуется.

---

# Full 47422376002 — диагноз фактических XML

Build APK/Lint/privacy PASS. App 205/208, emulator skipped. Reauthorization API26/35 timeout fixture line245: ожидается «Изменить способ доступа» непосредственно на Settings, но согласованный новый раздел содержит кнопку «Безопасность». Fixture теперь открывает её, далее сохраняет все прежние assertions reauth/Inbox, использует уже принятый semantics click для host вместо ненадёжных legacy pointer bounds. Production gate не изменён. BusyGate API35 падает ещё в Robolectric beforeTest, DefaultNativeRuntimeLoader.maybeCopyFonts → ZipFileSystemProvider.newFileSystem → FileSystemAlreadyExistsException; это не failure assertion. API26 этого класса PASS. Не отключать native SQLite, не исключать тест, не обходить проверку. Требуется отдельный повтор после завершения функционального пакета; пока причина loader documented, без неподтверждённой правки зависимости. Full не повторять до закрытия функций.

---

# 04.12.2026 — Fast candidate GREEN; следующий Full

Проверен артефакт 15888440541, run 47419509100, exact b6bca92. XML: app 164, database 114, storage 68, security 54, model 8; итого 408/408, zero failures/errors/skipped, APP_UI_SUITE=deferred. Direct Room4→5 API26/35 обе PASS, также цепочки старых миграций. Compiler export Room5 63971 bytes SHA256 e9eb40f8b802edd77ab551a462efcdb17e876d532d8289c040def010de43ca4a, blob f519d31df645367f745f24e7a4c7c47b0d8b42f8, identity 7a18414ff9782af1d82e88d0b8ab6846; сохранён побайтно 67346ad. Добавлены реальные synthetic owned-file tests координатора purge/export (API26/35): физический unlink, чужие файлы, изменение байтов, отказ, повтор проверки назначения, interrupted intent. PURGE теперь также сверяет исходный fingerprint, не только path. Новые тесты ещё не запускались. Native SAF/MediaStore реального устройства не подменяется local fixture. Следующий Full включает APK/Lint/privacy/host Compose/native, это критическая приёмка кандидата, не финальная подпись. Открыты background export, ACCESS_MEDIA_LOCATION, полный third-party notice, physical terminal history cleanup и телефонная приёмка.

---

# 04.12.2026 — кандидат preview.4: первый диагностический Fast после функционального пакета

На базе b03f414 накоплены экспорт layouts/conflict policies, настройки/единый журнал, range selection/metadata jobs/предупреждение совпадающих имён, прямой импорт сезона, отмена остатка/пропуск verified duplicate. Исправлен порядок аргументов ExportDao.enqueue (trailing authorization), добавлены Room-регрессии прямого сезона с конкурирующим номером и skipped без ложного MOVE, расширен exact v4 migration fixture. Version 0.1.0-preview.4/code5, ранее согласованные gates активны в candidate source. Реальные файлы не удалялись; APK не собран/не подписан. Запускается один Fast all для фактической компиляции и non-Compose tests по CI v3, не итоговая приёмка. Открыты ACCESS_MEDIA_LOCATION (отдельное согласие, SAF независим), background export вне foreground, полные native third-party notices, физическая очистка terminal history (UI hide only), полный native/device/Compose QA, сверка FR/A. Приоритет после CI — исправлять фактические ошибки; финальный Full и подпись только после принятия. Не объявлять весь функционал завершённым или готовым к установке.

---

# 04.12.2026 — завершение очереди импорта

Добавлены отмена необработанных QUEUED без удаления файлов, счётчик SKIPPED, явный пропуск подтверждённого дубликата с durable DUPLICATE_SKIPPING, повтор после перерыва, повторная проверка существующей копии и точного лишнего owned файла. Внешний исходник никогда не удаляется пропуском. Unverified duplicate нельзя пропустить; разрешено оставить оба. После KEEP_BOTH/пропуска очередь продолжает обработку. Защитный флаг preview.4 для удаления внутреннего лишнего файла. Android пока не проверен.

---

# 04.12.2026 — непосредственный импорт сезона

При выборе 1–500 видео из галереи или SAF/Share можно назначить существующий сериал, сезон, начальный номер. Нумерация по стабильному порядку нормализованных исходных имён, показ первых пяти в форме. План сохраняется в import_batches (Room5), idempotent replay проверяет его вместе с исходным выбором, проверяет свободный диапазон до постановки очереди; membership фиксируется транзакционно при catalog commit, в том числе KEEP_BOTH. Если сериал/номер изменился во время очереди, видео сохраняется без назначения, отдельный seriesIssue виден в очереди и журнале; исходные bytes и существующие номера не затираются. Android не проверен. Прямой импорт сезона подключён без изменения старых callback API тестов.

---

# 04.12.2026 — диапазоны выбора и фоновое чтение метаданных

Диапазон выбирается по двум материалам в текущей SQL-выборке, оба endpoint rank и INSERT SELECT в одной Room-транзакции, без загрузки всего каталога. Устаревшие selection sessions старше 7 дней очищаются при входе в библиотеку, текущие VM session IDs исключаются. Предупреждение совпадающего имени человека теперь по фактическому нормализованному имени. Добавлена Room5 metadata_jobs: фоновое последовательное чтение только собственных файлов при активной авторизации, размер изображения, длительность/размер видео, страницы PDF; поля с уже известными значениями не затираются. Неуспешные файлы не зацикливаются, доступен повтор в настройках. Не читаются GPS и персональные метаданные, оригинал не изменяется. Пока только foreground authorized process, без отдельной фоновой службы после ухода из приложения. Android compile и миграция ещё не проверены.

---

# 04.12.2026 — настройки и единый журнал

Подключены сохранённые значения по умолчанию импорта/экспорта, имени, структуры, KEEP_BOTH/SKIP; фото (лента, prefetch, анимация), PDF (горизонталь/ночной режим), системные разрешения по API с переходом в Android. Замена с резервом не становится неявным default. Добавлен общий журнал из существующих import/export/private-removal записей, фильтры, страницы, даты начала, байты и ошибки, переход к конкретной очереди для проверки/повтора; ручная очистка и 30 дней ограничивают отображение завершённых операций, а не физически стирают доказательства/чекпойнты. Незавершённое и неопределённое всегда видимо. Переход на PURGE в корзину пока через существующее меню. Экран About содержит версии и общую информацию о лицензиях; полный набор native third-party notices ещё требуется. Новых permissions не добавлено; Android CI не запускался.

---

# 04.12.2026 — экспорт: структура и конфликты

В исходниках Room5 добавлены policy всей очереди KEEP_BOTH/SKIP/REPLACE_BACKUP (default keep both, старые batches мигрируют с тем же поведением), резервный URI в истории. Экспорт по коллекции или сериалу/сезону; при нескольких связях выбирается первая коллекция в стабильном порядке справочника без дублирования. Skip до создания stage, при позднем конфликте stage и исходник сохранены. Замена после проверки stage сохраняет конфликтующий файл под резервным именем, не удаляет его, затем публикует новый под требуемым именем; неизвестный исход rename review-only. Это замена с сохранением резерва, не удаление старого внешнего файла. Права и preview gate остаются. Android не проверен. Фоновые операции и оригинал MediaStore ещё открыты.

---

# 04.12.2026 — PDF: выбор текста по координатам страницы

Добавлен режим выбора текста двумя касаниями (начало/конец) на реальной странице: используется уже интегрированный PdfTextPage.textPageCountRects/textPageGetRect/mapRectToDevice, без новых зависимостей/непроверенного JNI API и OCR. Нормализованные координаты учитывают поворот/масштаб/панорамирование, диапазон подсвечивается, буфер обмена только по явной команде и live auth. Границы: одна страница, до 8192 символов, до 65536 символов на странице для координатного hit test; текстовая панель остаётся для сложных страниц/сканов. При ошибке не подменять выбранный текст. Нативная производительность/геометрия и Android compile/Compose ещё не проверены. Отдельный Android CI не запускался. Никаких действий с пользовательскими PDF в среде.

---

# 04.12.2026 — просмотр фото и несохранённые аннотации

Добавлены ограниченная предзагрузка двух соседей в query window, одноразовый LruCache 24 MiB, проверка owned source и доступа при выдаче. GIF/animated WebP распознаются по заголовку, на API28+ декодируются платформенным AnimatedImageDrawable с ограничением входного размера/разрешения, локальный AndroidView останавливает анимацию при lifecycle STOP/dispose; на API26/27 и для слишком больших/неподдерживаемых анимаций показывается первый кадр с явным предупреждением. Анимированный кадр не перекрывается region detail. В редакторах видео-меток/PDF-закладок подтверждение выхода с несохранёнными изменениями. Регрессия кэша и повторного доступа; native animation и Compose ещё не проверены. Отдельный Android CI не запускался. Preview.3/code4, gates OFF.

---

# 04.12.2026 — массовое добавление сезона и продолжение сериала

Нумерация доступна также из общей медиатеки: выбрать видео, выбрать существующий сериал через поиск/страницы, назначить сезон и номера в явном порядке. Уже импортированные видео связываются без физического копирования. Это двухшаговый маршрут (импорт, затем привязка), прямой импорт с назначением сериала в момент выбора файлов ещё не подключён. «Продолжить сериал» выбирает первый незавершённый видеоэпизод текущей выборки с сохранённой позицией, иначе первый непросмотренный; порядок сезон/эпизод. Автопереход повторно проверяет lock, repeat, fragment, состояние плеера, разрешение и настройку перед непосредственным переходом. Android-проверки нового пакета ещё не запускались.

---

# 04.12.2026 — сроки хранения корзины

Добавлены сохранение срока 7/14/30/60/90 дней или ручной, default30; при сокращении — предварительный расчёт просроченного объёма и отдельное подтверждение настройки. В корзине — размер/число просроченных, предупреждения <=3 дней, ручная очистка только подтверждённого cutoff через существующий журнал удаления. Устойчивые keyset страницы; pending EXPORT исключается из очистки; при ошибке остаётся запись, отчёт частичных результатов. Не включено фоновое необратимое удаление без подтверждения (согласования требуют подтверждение), не затронуты внешние файлы. Никаких фактических удалений. Добавлена Room регрессия cutoff и tie. В сериальном списке стабилизирован Flow. Новый пакет не прошёл Android compile/tests; UI policy обязателен. Preview.3/code4, gates остаются выключены.

---

# 04.12.2026 — сериалы: компактный список и нумерация

На базе 40d31ab добавлен явный контекст SERIES в каталоге. Компактные строки с превью, сезоном/эпизодом, фактическим watched/coverage; ручной статус. Сортировка сезона теперь учитывает эпизод и соответствует cursor/keyset, автопереход использует возрастающую последовательность текущего сериала, а не случайную сортировку. Массовое действие «Нумерация серий» показывает до 500 выбранных активных видео в порядке исходных имён, позволяет переставить соседние элементы, сезон/начальный номер/число цифр/необязательное изменение каталожного названия с префиксом. Исходные имена и физические файлы неизменны. Конфликт с другими эпизодами отклоняется транзакционно. Добавлены Room-регрессии сортировки, keyset, конфликта и имени. Не проверено Android-компиляцией. Массовое добавление новых материалов в сериал, автоочистка корзины и остальной UX остаются открыты. UI policy обязателен, отдельный Android CI не запускался.

---

# 04.12.2026 — Room4 compiler export и проверка перехода к Room5

Сохранён исходный 4.json из Fast99 побайтно: git blob 5bcc7f638ce9d46281bb1a93fb9e1f39af9a91f6, SHA256 0534aadbc8cf40c14a7cdb217b7cf2f2a8f41d719093965f4119f2db42757035, identity 78980a24486c652acd674406c76cb836, commit 170cb51. Локальный SQLite с точным DDL из этого файла и SQL MIGRATION_4_5: прежний FK RESTRICT блокировал удаление media; после миграции 5GB запись экспорта и fingerprint сохранены полностью при удалении строки media, FK/integrity PASS. Это не Room compiler/runtime Android acceptance. Добавлен прямой Android migration fixture из самого compiler-export 4.json (API26/35), отдельный от цепочек 1/2/3→5. Проверка внешнего назначения при MOVE наружу перенесена непосредственно после проверки внутреннего файла перед unlink. Android проверки пока не запускались. UI policy на 73d0522 PASS. Следом оставшиеся функции каталога/просмотрщиков и исправление реального MediaStore original-read маршрута; ACCESS_MEDIA_LOCATION пока не добавлено. Preview.3/code4, gates OFF, APK нет.

---

# 04.12.2026 — P0: подключение MOVE наружу и окончательного удаления

На базе f2cd1af подключён PrivateRemovalCoordinator: одно явное подтверждение, shared transfer mutex, durable intent, удаление только точного owned файла, sync каталога, транзакционная фиксация истории. Экспорт MOVE сначала публикует и проверяет назначение, затем обрабатывает SOURCE_RETAINED до следующего файла; повторно проверяет назначение непосредственно перед удалением. COPY не удаляет. Для старых retained записей нужен явный запуск с предупреждением. История MOVED остаётся доступной для проверки/открытия/поделиться даже без media row. При неизвестном создании назначения статус REVIEW_REQUIRED, не FINISHED. Отмена не бросает начатое внутреннее удаление. Одиночное и массовое ручное PURGE в корзине с подтверждением, счётчиками частичных результатов, без автоочистки. Включение только для будущей приватной preview.4/code5, текущая preview.3/code4 без изменений. Никаких фактических удалений. Новая миграция и весь пакет ещё не проверены Android; нужны тесты координатора, фактического 4→5, Full и телефон. Никаких подписей или публикаций.

---

# 04.12.2026 — P0: единый durable journal внутреннего удаления

Вводится Room5: export_items больше не имеет RESTRICT-связи с media, но сохраняет исторический mediaId, имя, fingerprint, URI, состояние и связь с batch; все старые строки/индексы переносит MIGRATION_4_5. Добавлен private_removals для двух явно подтверждённых действий PURGE и EXPORT. Подготовка транзакционно фиксирует намерение и блокирует restore, проверяет незавершённый импорт/исходное удаление/конкурирующий экспорт. Для EXPORT требует проверенную запись SOURCE_RETAINED и RUNNING batch; ставит материал в корзину до удаления. Завершение после подтверждённого удаления атомарно удаляет запись media и очищает ссылку обложки, фиксирует DONE и MOVED. История не каскадирует. В этой группе только модель/DAO/миграция/регрессии; файловый coordinator и UI подключаются следующим коммитом. Никаких фактических удалений. Старые migration tests расширены до текущей версии; 4→5 schema/Room compile пока не проверены. Версия приложения и флаги без изменений.

---

# 04.12.2026 — Фактический Fast99 и функциональное продолжение

Из артефакта 15880706223 (Fast99, 5e8fa53) XML: database96/96, model8/8, security54/54, 0 failures/errors/skipped в этих модулях. CatalogFeatureMigrationTest API26/35 обе прошли; включая FTS, старые данные, aliases, FK/integrity. App test compilation failure исправлен 14ffef6, не считать весь Fast успешным. Получен настоящий compiler-export Room4 (59180 bytes; SHA256 0534aadbc8cf40c14a7cdb217b7cf2f2a8f41d719093965f4119f2db42757035; identity 78980a24486c652acd674406c76cb836,27 entities). Схема извлечена как файл, пока не внесена в git.

Новый функциональный пакет: реальные размеры media/staging/cache/database/service/free; отдельная очистка только восстанавливаемых thumbnail JPEG/temp под существующим cacheWrites mutex, без symlinks/unknown files, без удаления originals/staging. Исправлен расчёт размера при pruning; добавлена регрессия удаления только derived cache с проверкой исходных байтов. MOVE dialog не накладывается на сообщение или системный запрос; regrant только для точного локального SAF. Новые изменения не компилировались, CI не запускался. Preview.3/code4 сохранена, реальное удаление включается только в будущем кандидате preview.4/code5. Экспорт наружу, purge, другие хвосты остаются открыты.

---

# 04.12.2026 — P0: очередь настоящего MOVE (исходники)

На базе 14ffef6 завершено подключение независимого от страницы списка следующего кандидата MOVE: SQLite проверяет исходный checkpoint, каталог и отсутствие журнала удаления. Для осознанного отказа добавлено «Оставить исходник и продолжить»: отдельная причина MOVE_SOURCE_SKIPPED, статус SOURCE_RETAINED, не COMPLETED; backpressure снимается только после явного выбора, ни REQUESTED, ни EXECUTING, ни UNKNOWN не могут быть повторены или пропущены этим действием. Для известного отказа RETAINED разрешено продолжить очередь без повторного удаления. Shared mutex и auth проверяются. UI готовит корректное описание активного MOVE для preview.4; в preview.3 gate остаётся OFF. Добавлена Room регрессия для выбора, отказа, разблокировки следующего файла и сохранения записи. Android/Room проверки нового пакета не выполнены, новый CI пока не запускался. Никаких реальных удалений. Экспорт наружу, purge, остальные P0/P1/P2 и проверка провайдера открыты.

---

# 04.12.2026 — Fast99 и уточнённый порядок выпуска

Fast99 (5e8fa53, run 47407375558, job 145301421943) failure: :app:compileDebugUnitTestKotlin, MoveCompletionTest.kt:70:51 No value passed for parameter 'authorized'. После добавления последнего параметра removalEnabled trailing lambda привязалась к нему вместо authorized. Исправлена тестовая фикстура явным именованным authorized; production gate не изменён. :core:database:testDebugUnitTest завершился без зарегистрированного failure в логе, но итоговый прогон красный; XML и compiler export ещё сверить. Не считать APK или весь пакет принятым.

Владелец уточнил цель: закончить весь запланированный функционал единым пакетом, включить реальный MOVE для частной preview.4/code5, затем комплексная проверка и подписанная сборка для телефона. Промежуточный visual QA отложен; технические/визуальные замечания по телефонной приёмке. Разрешение на подключение MOVE дано, тестирование владельцем на ненужных файлах. Сохраняются проверка размера/хеша, durable commit перед удалением, OS grants, явный результат провайдера и отсутствие destructive fallback. Не включать неподтверждённое удаление в текущей preview.3. Plain checkpoint, без очередного Android CI до пакета изменений. Обязательные проверки критических файловых границ сохраняются.

---

# 04.12.2026 — Fast98: исправление синтаксиса FTS4

Fast98 (b6944ad, run 47402752072) failure: 94/96 database, 8/8 model. CatalogFeatureMigrationTest line 76 на API26/35: многословный поиск возвращал 0 вместо 1. UI policy12 success. В локальном SQLite FTS4/unicode61 воспроизведено: `"архив"* AND "природа"*` = 0, `"архив*" "природа*"` = 1 на заполненном индексе; неполные слова также совпадают, отсутствующий термин исключает запись. Исправлен общий формат bound prefix MATCH для LibraryQuery и AnnotationQuery: * внутри кавычек, пробел = implicit AND. Расширена регрессия миграции: тело индекса, отдельные слова, оба слова, префиксы, отрицательный результат, поиск метки с ё/е. Исходные assertions, alias/FK/integrity сохранены. DDL, миграция, данные и авторизация не изменены. Это локальное воспроизведение синтаксиса, не подтверждение Android. Новый Fast должен проверить накопленный код; APK и schema4 acceptance ещё отсутствуют. Версия и destructive gates без изменений.

---

# Fast96 — основной Kotlin compile и тестовые исправления

Fast96 (2cd962b, run 47401729085) completed failure: :core:database:compileDebugUnitTestKotlin, CatalogDatabaseTest.kt:47,53, старый trailing lambda saveMetadata теперь привязывался к knownTagIds. :app:compileDebugKotlin не сообщил ошибок. Исправлены оба вызова с именованным authorized, включая проверку отказа, без изменения production authorization. Также включены предыдущие обновлённые migration tests 1/2→4 и direct 3→4 на API26/35 (5242cbe). Из CI95 compiler artifact 15873642442 извлечён реальный 4.json, identity 78980a24486c652acd674406c76cb836, 27 сущностей: 20 новых DDL/index signatures совпали с миграцией, 6 старых таблиц неизменны, категории расширены. Runtime migration ещё не доказана. Fast повторяется для выполнения тестов, не Full. APK нет; gates неизменны.

---

# Исправление первого диагностического Fast95 — 04.12.2026

Fast95 (9e35529, run 47397195804) завершился failure на :app:compileDebugKotlin. Единственная зарегистрированная ошибка: ExportScreen.kt:167:17, невозможный smart cast public nullable verifiedSize из другого модуля. Проверка UI-001 №9 успешна. Исправление: один локальный non-null val после requireNotNull, используется и для target, и для verify; прежняя fail-closed проверка SHA/размера, авторизации, состояния и URI сохранена. Повторный Fast для фактической компиляции и тестов; это не принятие Room4, APK или разрешение необратимых операций. Версия preview.3/code4, MOVE/purge gates не изменены.

---

# Следующая группа UI и первый Android-прогон накопленного кода

После 9ee24cc подключены раскрывающиеся блоки фильтров по последнему макету (теги/люди/даты/размер/длительность, стрелки вверх/вниз), исключено противоречие «Без тегов» и включающих тегов, настройки отображения и видео (реальные preferences сетки, ленты, названий, seek 5/10/15/30s, hide 3/5/10s, auto-next), read-only статистика активных типов и корзины/свободного места. Не считать полным экраном хранилища: пока нет измерения кэша/staging/служебных данных или очистки. Прежняя защита доступна отдельным подразделом. Остальные настройки/лицензии/журнал, номера серий, PDF on-page selection, GIF/WebP и предзагрузка, полный экспорт/MOVE наружу/пурж остаются открыты. В обычной среде нет SDK, поэтому запускаем первый диагностический Fast всего накопленного кода (compile + non-Compose tests; schema4 export из compiler artifact). Это не принятие preview.4, не окончательный Full; исходная версия остается preview.3/code4, внешний MOVE не включается до отдельного кандидата и обязательной проверки. Не повторять Full89 без диагностики; Android ошибок еще не знаем. Не менять файлы ML или ключ.

---

# Продолжение после Codex e3920c2 — 04.12.2026

Сохранена первая группа завершения UI-связей: исправлена ошибочная повторная ветка MARKERS в icon when ArcanumRoot, восстановлен About; атомарное редактирование людей сериала через существующий DAO и Room transaction, PersonDetails с вкладками Материалы/Метки/Коллекции и фильтром ALL/DIRECT/DERIVED, компактные портреты, массовое назначение существующей категории. При преобразовании сериала сначала явно снять прежние связи; обычные файлы и storage/security ядро не изменены. Аннотации человека показывают именно связанные с ним видеометки. Код еще не проверен Android сборкой; не считать функционал принятым. Оставшиеся задачи включают нумерацию и UI сериалов, фильтры, настройки, хранилище/журнал, PDF native/license/migration, полный экспорт и purge, фото анимацию/предзагрузку и приемку. Пока preview.3/code4, внешнее удаление OFF. Без Android CI marker, одна группа реализации до накопленной сборки.

---

# Остановка по сигналу 11% — 04.12.2026, непрерывный пакет

Последняя отправленная база до этого checkpoint: d3944510cc2a2631d193acad2c53b3929cfcbc7b. По сигналу владельца новые блоки/Gradle/CI не начинать. Текущий код сохранён обычным коммитом без Android CI-маркера; точный SHA записывается в Сводку и Оставшиеся работы после push.

После d3944510 добавлены исходники общего AnnotationHub и вкладки выдачи меток/закладок в каталоге с прямым открытием времени/страницы; отдельный FTS4 индекс аннотаций и обновление связей/псевдонимов; видимая детализация фото через ограниченный region decode (без поворота, базовый просмотр с поворотом сохраняется); SQLite selection snapshot, массовое избранное/связи/корзина/restore, постраничная подготовка экспорта без списка всех ID в RAM. Корзина учитывает EXECUTING и монотонный stamp против устаревшего undo. Адаптированы проверенные gesture/scrub policy и их тесты из read-only ML; добавлены жесты яркости локального окна/громкости самого плеера/seek/zoom, ручной watched и подготовка 5-секундного перехода в явном контексте сериала. Фото человека из приватного изображения/кадра, справочное объединение с предпросмотром, производные связи людей через сериал подготовлены исходниками.

Фактически подтверждено: повторные tools/check_slider_policy.py PASS после логических групп, последний PASS после collection_people/FTS правок. Проверена неизменность remote перед сохранением; PrivateFileStore совпадает с базовым remote. НЕ запускались Gradle/Android compile, tests (в том числе скопированные ML), Lint, schema4 compiler export/migration, native/visual/device QA. Ни один новый сценарий не считается принятым. Сборок/APK этой группы нет. Старый Full89(ac1080e4) завершён failure; не отменялся/не повторялся, причина здесь не диагностирована. Самостоятельно после остановки не возобновлять.

ТОЧНОЕ ПРОДОЛЖЕНИЕ: сверить HEAD и текущие документы; сначала закончить текущую связку collection_people: подключить выбор людей в форме сериала, вкладки человека Материалы/Метки/Коллекции и DIRECT/DERIVED в LibraryBrowser (модель/DAO/FTS и LibraryQuery.personLinks уже добавлены, UI ещё НЕ подключён). Затем оставшиеся независимые пункты пакета и единый локальный цикл сборки/проверок по поручению владельца. Обязательно проверить Room4 generated schema против MIGRATION_3_4, FTS triggers/aliases/каскадное удаление, query keyset с NULL/series и bound placeholders, selection bulk/стабильный undo, SAF/MediaStore MOVE auth/permissions/unknown outcomes. Исправлять целевой класс/модуль, не отключать старые проверки. После успешных обязательных проверок — один обоснованный CI v3, для файловых/security границ Full. Не считать этот checkpoint устанавливаемой preview.

ОТКРЫТО: source пока preview.3/code4; MOVE flag разрешает лишь будущую приватную preview.4/code5. Бамп не выполнен, приватный кандидат не собран. ACCESS_MEDIA_LOCATION не добавлен: auto-review требует отдельного согласия; вопрос ожидает ответа, MediaStore RAW fail-closed, SAF независим. Нет ни одного удаления в этой среде; private-source removal экспорта/purge OFF. Экспорт ещё foreground/KEEP_BOTH, без полного MOVE наружу/безопасной замены/всех layouts. Закончить сериальную нумерацию/компактные строки/наследование UI, портреты в компактном списке и предупреждение одинаковых имён, полноценные фильтр-чипы/противоречия, анимацию GIF/WebP/предзагрузку, marker/bookmark unsaved confirmation, PDF on-page selection (сейчас отдельная text panel), PDF лицензии/native notices/16KiB всех ABI, общие настройки/хранилище/журнал/About. ABOUT пока попадает в empty section — восстановить реальный экран, не объявлять его готовым. Массовая установка категории пока только снятие; ещё нет range selection/устойчивой фоновой metadata queue. Выбранные selection sessions требуют ограниченной уборки устаревших временных записей после авторизации. Лицензии/настройки автоперехода пока не подключены к UI. Все разделы Оставшихся работ остаются открыты до фактической проверки.

Нативные риски для проверки: gesture cancellation/scrub reset, auto-next cancellation/lock/repeat/fragment, position restore после конфигурации, остаток короткого ролика в 95% coverage, debounce PDF search, cache/bitmap lifetime и region EXIF, provider publication/permission revocation/большие файлы. Пиксельная UI-001/обе ориентации/обновление с preview.3/биометрия/авиарежим/>4GB/большая медиатека — только реальная приёмка, не пройдена.

---

# PDF, контекст просмотра и видеометки — промежуточный пакет 04.12.2026

После 5cdff947 подготовлены: отдельный локальный PDFium-модуль (pinned 1.0.32, Kotlin metadata2.0, arm64 LOAD16KiB проверены по AAR), PDF password/search/TOC/страницы/закладки/ночной фильтр/ограниченный bitmap cache; полная SQL-навигация по контексту вне Paging window; счётчик/переход и миниатюры фото; видеометки/фрагменты/связи и интервальный учёт просмотренного без учёта seeks. Добавления Room4 ещё требуют compiler export/schema migration validation. Движок, нативные .so, Compose/Room API НЕ проверены Android-компиляцией или на устройстве. Текст выделяется в отдельной панели; on-page glyph selection, полная приёмка и лицензии движка остаются открыты. Photo region detail/animation, полный annotation hub, массовые операции, портреты, merge preview, серия/автопереход и оболочка ещё не завершены. Не считать пакет готовой сборкой.

Старый storage sync-блокер разрешён безопасным additive diff: добавлен только read-only fileByStorageName из существующего ac1080e4, без изменения remove(uri). Файл должен совпадать с базовым remote. Удаление файлов в среде не выполнялось. ACCESS_MEDIA_LOCATION остаётся отсутствующим: auto-review требует отдельного согласия; MediaStore RAW fail-closed, SAF маршрут независим. MOVE разрешён лишь будущей приватной preview.4/code5; сейчас версия ещё preview.3/code4, purge и private-source removal экспорта выключены.

UI-001 preflight PASS после последних изменений. Android compile/tests/Lint/сборка не запускались по единому проходу владельца; Full89 завершён failure на старом ac1080e4, не дублировался. Следующий шаг: связать глобальную выдачу меток/закладок с просмотрщиками, закончить доступный пакет, затем один локальный цикл с фактическими миграциями и целевыми исправлениями. Аппаратная/визуальная приёмка отдельно.

---

# Продолжение пакета: MOVE owner, справочники и фильтры — 04.12.2026

Послеc87c455 добавлены foreground MoveOwner/точное SAF READ+WRITE и MediaStore write-request. Системный callback хранится непрочитанным до PIN/foreground; после write-consent вновь проверяются исходные байты/размер/ревизия и private destination, актуальные Room/READY/не-корзина. До provider side effect журнал EXECUTING; UNKNOWN/EXECUTING никогда автоматически не повторяются. Для MediaStore используется условие generation/size/MIME при delete, не автоматическое удаление самим delete-request до повторной проверки. Legacy подготовленный контракт сохранён для прежних тестов, live owner использует новый write-route. Gate разрешён только следующей приватной preview.4/versionCode5 по прямому разрешению владельца, сейчас source ещёpreview.3/code4; операции в среде не исполнялись. Purge и MOVE наружу выключены.

Auto-review отклонил ACCESS_MEDIA_LOCATION без отдельного согласия. Вопрос владельцу передан; permission НЕ добавлен. MediaStore с редактированными EXIF не считается доказательством оригинала: setRequireOriginal fail-closed, источник остаётся. SAF exact persisted RW — независимый маршрут. PrivateFileStore sync остаётся блокером, remote-файл не менять старой локальной версией.

Каталог: CRUD категорий/тегов/людей/подборок, псевдонимы, одноуровневые категории/иконки/перенос в начало, parent/cycle/type validation, удаление структуры без файлов, формы с несохранёнными изменениями, привязка существующих/создание людей/подборок из материала. Снятие только явно известных связей, исходные описания фото/видео сохраняются без отдельного notes workflow. Поиск/пагинация справочников200 с уточнением запроса. Люди пока с силуэтами; портреты/производные связи/merge preview/полный сериал остаются. Расширенные фильтры с AND/OR/NOT и диапазонами/счётчиком, сохранённые sort/direction, memory-only запрос/контекст прокрутки (LRU24). Полный viewer context за paging window, фото/видео/метки/PDF/оболочка продолжаются.

UI-001 PASS. Android compile/tests/Lint/schema4 compiler export пока НЕ запускались по принятому единому проходу; новых тестов ради числа не добавлено. Full89(ac1080e4) завершился failure, не повторялся, его стадия отказа здесь не диагностировалась вместо реализации. Это checkpoint кода, не приёмка. После основного пакета — одна локальная сборка и профильные проверки, целевые исправления, затем один обоснованный CI v3. Все незакрытые направления1–13 остаются открыты.

---

# Непрерывная реализация по «Оставшиеся работы.md» — 04.12.2026

База ac1080e4f64f65087d47bdbf05a9871e1cace657 сверена с remote, текущие документы Диска/A21/План.txt прочитаны, ML main7f72377 неизменён. Старый Full89 не отменялся и не дублировался. Это промежуточный код, НЕ принятая сборка. По поручению владельца Gradle/Android tests пока не запускались; один цикл после основного пакета. UI-001 preflight PASS.

Подготовлены Room4 additive migration, коллекции/серии/люди/псевдонимы/связи, метки/закладки/view states, FTS4 индекс метаданных с транзакционными triggers; bound многословный поиск/е-ё и фильтры/сортировки. Экспорт: memory-only inbox системной папки, foreground экран/журнал, bounded items, durable create/write/verify/publish, точный локальный SAF tree, fsync/readback SHA и сравнение prefix при продолжении без truncation, KEEP_BOTH. Явная передача только экспортированного проверенного URI с READ. Неопределённые create/rename идут в REVIEW_REQUIRED, источник не удаляется. Работа экспорта пока foreground; фон/расширенные конфликты/полный MOVE наружу остаются. Нативная проверка и schema4 compiler export ещё не выполнены, API/Room/Compose не объявлены подтверждёнными.

Владелец дополнительно разрешил реальный пользовательский MOVE в приватной preview с явным/системным подтверждением и всеми проверками. Удаление в этой среде не выполнялось. Перенос исходников/foreground owner ещё подключается; purge не включать. UI и полный остаток разделов1–13 продолжаются в той же сессии, не останавливаться после этого checkpoint.

Технический блокер локальной среды: auto-review повторно отказал в точной синхронизации core/storage/PrivateFileStore.kt изac1080e4 из-за уже существующего remove(uri), даже после разрешения владельца только на синхронизацию. Файл локально оставлен прежним; remote НЕ перезаписывать старой копией. Все остальные исходники синхронизированы; старый remove нигде не запускался. Дальнейшую запись этого файла не обходить через другой инструмент. Экспорт использует уже существующий контракт copyToNewExport. Сверить этот единственный локальный diff перед итоговой компиляцией.

---

# Preview.3 — повторная адаптация просмотрщиков по замечанию владельца

04.12.2026: реальные фото/видео screenshots показывают верхнюю панель, но нижние действия отсутствуют. Пользователь требует воспроизвести ML UI, не упрощать его до голого просмотрщика: исключить только редакторы, вырезки, OCR/анализ текста и поиск музыки; оригинальные цвета сохранять. Сверены donor ML GalleryMediaViewer/LocalVideoPlayer @7f72377 и текущий Arcanum. Нижняя панель теперь размещена в общей bounded safeDrawingPadding колонке с фиксированными 68dp, у фото поверх изображения, у видео под шкалой; исправление предполагаемого clipping, не подтверждено телефоном. ML-like order share/favorite/trash/more, без editor. Меню тёмное, округлое и прокручиваемое, категории/заметки/теги/сведения подключены к текущему MetadataEditor с отдельными field modes; заметки используют description. Видео repeat/speed/aspect/audio/time jump сохранены, UI-001 AppSlider неизменён. Внешние share/wallpaper/cast/copy/open-other отображаются явно disabled до безопасного export; не выдавать за готовые функции. Арканум уже является приватной медиатекой, отдельного move-to-private не нужно; коллекции и export ещё не реализованы. Полноэкранный режим остаётся без нижней панели намеренно, при выходе панель возвращается. Нет изменений private file ownership/permission/PIN/deletion/manifest. Не новая сборка; объединить с остальными замечаниями в следующий Preview, static UI-001 on push. ML read-only. Ручная приёмка необходима, визуальная идентичность пока не доказана.

---

# Приёмка preview.3: UI-001

Телефон 04.12.2026 подтвердил исправление фото-миниатюры, обе миниатюры видны; видео воспроизводится. Скриншот выявил стандартный толстый Material track/вертикальную ручку. Владелец категорически запретил такой вид во всём приложении без исключений, требует hard failure tests. Заменён Slider видео на единый ML-style AppSlider, белая дорожка 4dp/круг 12dp, механика seek сохранена. Новый mandatory source guard + negative tests, Gradle/CI preflight; docs/UI_POLICY.md. Изменение не затрагивает безопасность/файлы. Нет нового APK и CI пока; объединить с очередным preview. ML read-only. Внешнее удаление OFF. Реальная визуальная проверка шкалы ещё нужна.

---

# Preview.3 — подписанная частная сборка, 04.12.2026

CI80 Full source 8fc0e165256edcebdfab2c55372a96ea410218c4: 413/413 XML (app189, db94, model8, security54, storage68), Lint/APK/privacy PASS, native security scenarios completed, synthetic MediaStore Downloads fixture failed; native photo import not confirmed. CI82 Preview source c098a4d3999bcda2bf1abba95df644204b9fb64f, run47360134818/job145135112923/artifact15857181153 SUCCESS: 377/377 XML (app153, db94, model8, security54, storage68), 36 host UI invocations deferred, no failures/errors/skips within selected suite. Build/Lint 12m54s, tests4m57s, total Gradle17m51s vs Full80 18m33s before emulator. Speed improvement modest, build artifact available earlier. Exact CI82 unsigned APK SHA256 f51b80bd8c803a1f1b4ee7bcc547676090a60eb19cf608e8be76717178b409e9. Signed Arcanum-0.1.0-preview.3.apk, 16515207 bytes, SHA256 059b0af7cd4e5cfccc771b34c29d99bdbe01cb8183d46a291662b03ec2abe09e, versionCode4, com.domenota.arcanum, min26 target35. apksigner v2/v3 PASS, same RSA4096 certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, zipalign 16KiB PASS, original payload unchanged, no INTERNET, backup disabled. Credentials not committed. Delivered private handset update without uninstall, no additional CI launched by signing, no public release. Concurrent HEAD 4ef8713 contains only native QA fixture fix and test/docs, no product changes. Its separate Full marker already exists; no duplicate run. Handset acceptance pending for ML-style viewers/drawer, photo thumbnails, metadata/category/tag functionality, PIN/resume and import. Native photo fixture acceptance remains pending. External deletion OFF; no mass import/unique originals until MOVE acceptance.

---

# Первый прогон CI v3 Preview — 04.12.2026

По запросу владельца запускается измерение нового режима Preview на неизменном коде preview.3 после 8fc0e16. Конфигурация d8353ad, все прежние тесты сохранены, тяжёлый host Compose набор отложен в этом профиле. Full80 (47358528149) ещё выполнялся на момент запроса; concurrency сохраняет его, Preview может ожидать освобождения runner group. Не считать Preview заменой незавершённой обязательной проверки изменённого PIN ядра. Сравнить фактические Gradle/runner durations, XML coverage, APK/Lint/privacy; не считать skipped/deferred тесты успешными. Никаких изменений product sources, ключа или файловых операций. Подпись preview.3 только после оценки обоих результатов.

---

# CI79 и переход на CI v3

CI79 (47354643568/job145115810228, b3e8c09, artifact15851508963) app185/189, four AppNotIdle after PIN in MainActivityImportGateTest on API26/35; XML confirms 60s timeout each and previous wake failure absent. Compile passed, Lint/APK/privacy not reached. While investigating, branch advanced to 8fc0e16 with a separate PIN publication fix and one regression, Full80 47358528149 in progress. Preserve that exact security fix, let Full80 finish; no overlapping runner. Full and Integration retain all tests, new Preview compiles APK/Lint and checks privacy before non-Compose suite, 36 host UI invocations deferred explicitly, separate UI/import/wake runs. CI v3 docs/CI_WORKFLOW.md. Configuration is not yet validated by an Android runner; compare next actual Preview time/XML. New CI-only commit does not alter app or security sources. No APK signed yet. No source deletion enabled.

---

# CI78 — исправление потока получения состояния защиты

Integration78 (47352566995/job145108565779, f7f2699) завершился на app:testDebugUnitTest, 188/189. Artifact15850748978: MainActivityWakeGateTest pendingWakeCannotPromoteStoppedActivity (API35), CalledFromWrongThreadException. XML trace: ViewRootImpl.requestLayout -> Compose test Recomposer/FrameClock -> Snapshot sendApplyNotifications -> StateFlow setValue -> AccessManager.verifyPin on DefaultDispatcher-worker-1. Confirmed test-time wrong-thread update, not proof of handset crash or security bypass. Explicit Dispatchers.Main.immediate for access/setup collectAsState in MainActivity; crypto dispatcher, AccessManager, wake/lock checks, tests unchanged. Retry Integration, no Full: UI state delivery only, existing gate semantics unchanged. Compile passed in CI78; Lint/release/privacy not reached. No new tests, no APK signed. Actual correction not confirmed until new CI.

---

# Preview.3 — ML visual adaptation and first metadata functionality, 04.12.2026

Preview.2 installed and real phone screenshots confirm previously imported photo opens and video plays without reimport, video thumbnail displays, labels hidden and grid selector visible, drawer icons. Photo thumbnail still placeholder; other PDF, OEM auth, launcher, theme paths not confirmed. Owner explicitly approves ML viewer styling including original black/white/red colors, no recoloring; editors excluded. ML drawer screenshot also approved as visual reference. Start partial planned functionality, not a new design round.

Current candidate: commits 67e7526 (drawer 80% width, ML-style logo/header, lock shortcut, bright inactive icons, yellow translucent selection, compact card overflow/idle queue, robust cache), 3579fec (material metadata, categories and tags, counts/search/filter, normalized tag dedup), ad2046c (adapt ML GalleryMediaViewer chrome, secure photo/video with local controls), current final cleanup (menu lifecycle, viewer playback id isolation, logical trash confirm, QA accessibility locator, versionCode4). ML main 7f72377 unchanged, donor GalleryMediaViewer/LocalVideoPlayer/ZoomablePhoto; UI recreated from donor and handset reference while preserving Arcanum local-file engine; not literal full source transplant. Drawer accent/favorite styling scoped; app global theme unchanged. Photos get temporary rotation, unzoomed swipe in current loaded paging window; video previous/next, doubletap seek, current/total time, speed/aspect/track/repeat/time jump/lock/fullscreen. UI still needs real phone review. Photo thumbnail possible first-directory creation race (mkdirs after concurrent creation), optional derived cache failures and sample-size fallback addressed, not proven exact device cause. New cache key v3. Metadata editor accepts one category and newline tags, creates them on save, directory limited200/search; no people, collections, alias/merge, full Unicode category normalization or advanced search yet. Room3 schema unchanged. File contents/ownership, security gate, release ID and external deletion OFF unchanged; no export/share/external playback or ML floating service/editor. No physical deletion. Two targeted added regressions only, expected411 Android/unit tests from409 (actual XML required). Integration selected: UI and reversible metadata, no authorization kernel or irreversible operation change; do not repeat Full for routine preview. Version 0.1.0-preview.3, versionCode4. No APK signed yet. Check CI compile/tests/lint/release/privacy, then sign exact successful artifact with original key and phone update. Correct QA locators for updated drawer; native not run. Real MOVE remains next substantive file stage, separately gated.

---

# Preview.2 — подписанная частная сборка

04.12.2026: владелец предоставил исходный JKS, подпись выполнена в текущей рабочей среде без повторного Full. CI72 source 44bdc10a04cfe6ffa075fdbe035d72a7b202e50e, artifact15846464986, XML 409/409, 0 failures/errors/skipped. Native QA остановился на устаревшей строке About; subsequent PIN/photo native scenarios not executed, replaced by owner handset acceptance for this private preview. Signed Arcanum-0.1.0-preview.2.apk, 16449671 bytes, SHA256 948cfd00332847112472a287424d2c8ad51ce7232257be383b6d0d1986ce1a82, versionCode3, com.domenota.arcanum, min26 target35. apksigner v2/v3 PASS, original certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, verified before and after signing; zipalign 16KiB PASS, unchanged original APK entries, no INTERNET, backup disabled. Credentials not committed. APK delivered privately for update over preview.1 without uninstall. Actual handset acceptance pending; external deletion OFF, use small disposable copies. No public release or new CI. Next check existing imported photos/video, PDF, thumbnails, layout/labels/grid, scroll, lock/resume and launcher icon, then resume MOVE and planned features.

---

# CI72 — готовый артефакт preview.2, частная приёмка

Full72 47343199365, job145076072282, source 44bdc10a04cfe6ffa075fdbe035d72a7b202e50e, artifact15846464986. Verify and assemble PASS; XML 409/409 (app188, db93, model8, security52, storage68), 0 failed/errors/skipped. Privacy PASS. Native launcher reached actual About correctly showing 0.1.0-preview.2-test, failed due to stale 0.1.0-test literal. Later native PIN/photo scenarios did NOT execute. Owner explicitly approved using existing artifact for private handset preview without repeating Full. Corrected QA script to read actual APK versionName via pinned aapt instead of stale literal. No product code change, no CI marker, native QA still not rerun. Unsigned release artifact extracted and verified package/versionCode3/versionName0.1.0-preview.2/min26/target35, bytes16374134, SHA256 e0caa234dd3e54127899016a87e4b62511925a4755c4587a47560146b448fd5b, zipalign 16KiB PASS unchanged. Signing blocked: new runtime lacks permanent JKS, Drive folder contains password file but not JKS, Library metadata found but raw-byte materialization denied. Do not generate replacement key. Owner needs to attach existing arcanum-release.jks or provide exact accessible Drive link. Signed APK not delivered. No public release, no full library import, MOVE external deletion OFF. Next action sign this exact artifact with original cert SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, verify signature and deliver private update without uninstall.

---

# CI71 — точное исправление контракта теста галереи

Full71 https://github.com/DomEnota-hub/VD/actions/runs/47338010895 на 4e718e3b8f713e143da6c501b0a8bfaca3a6d5cf, job145058251699, artifact15843897593. Компиляция успешно прошла; app 186/188, database93/93, model8/8, security52/52: 339/341 executed, 2 failures, no errors/skipped. Storage68, lint, APK, privacy/native не достигнуты. XML обеих ошибок: GallerySelectionTest.pagingSkipsEmptyFilteredPagesAndRetainsPreviousCursor at line86 → GalleryPagingSource.load line25 throws ImportAccessDenied when authorization false. Earlier normal paging and cursor assertions reached successfully. ImportAccessDenied in TransferCoordinator.kt explicitly extends CancellationException; production loader intentionally propagates cancellation rather than returning retryable LoadResult.Error. New test incorrectly expected Error. Corrected test to require precise ImportAccessDenied before provider access and after simulated authorization loss during provider read, assert read counts and absence of returned page; existing positive cursor/empty-page assertions unchanged. No production code change, no gate relaxation, no skipped tests, expected total409 (unchanged). Repeat Full because the previous Full has not accepted auth changes. No new signed APK; preview.1 remains only delivered build. No MOVE activation. Update without uninstall after successful build/signing and real phone QA remain required.

---

# CI70 — исправление компиляции preview.2

Full70 (47336859663, job145054342561, 5773c16) завершился на :app:compileDebugKotlin за 3m7s: PrivateVideoViewer.kt:77:69 Unresolved reference 'dp'. Добавлен недостающий import androidx.compose.ui.unit.dp для уже внесённого отступа 20.dp. Единственная зарегистрированная ошибка компиляции. Тесты, Lint, APK, privacy, native не достигнуты. Повторный Full на исправленном SHA необходим; никаких изменений логики, отключения тестов или подписи. Ожидаемые409 тестов не подтверждены.

---

# Preview.2 — пакет телефонных замечаний готов к контрольной сборке

Коммиты 928fb37 (canonical owned paths, all thumbnails, theme, grid/labels, compact UI), f3dc40f (post-resume biometric prompt, explicit cancellation fence), dc74294 (continuous bounded gallery), текущий (safe diagnostic codes, proportions feed, icon 66dp, source choice layout). Пользователь просил сначала устранить замечания, затем догонять функциональность. Не включать реальный MOVE. Актуальный номер 0.1.0-preview.2, versionCode3; прежний applicationId/Room3/постоянный сертификат. Ожидается409 invocations (403+alias1+VM2+UI1+gallery2), до XML не считать прошедшими. Новый PagingSource 100/окно400, lazy thumbnail, выбор загруженных отдельно от всего альбома; cursor checks, empty filtered page and backward cursor. Отмена текущего unlock challenge uses existing Pending.Cancelling fence, поздний callback не разблокирует, independent PIN enabled, no automatic retry same cycle. Added host regressions. Safe photo/video codes never contain arbitrary paths or URI. Actual device cause of previous playback failure remains unconfirmed. Для изменённого auth boundary выбран Full по CI policy, включая native; отдельный emulator только для UI не запускается. Не считать Full native проверкой физического fingerprint sensor. Проверить XML/lint/unsigned/privacy/native и затем подпись/обновление без uninstall. Реальное воспроизведение и preview всех типов, внешний вид, OEM authentication, continuous scroll, скорость/retained original остаются предметом device QA. 

---

# Preview.2 — первая группа исправлений по реальному телефону, 04.12.2026

Preview.1 установлен и запущен. Пользователь импортировал тестовое фото и видео, каталог показывает записи/размеры, источник сохранён (MOVE=SOURCE_RETAINED). Фото PHOTO_DECODE_FAILED, видео general playback failure, фото/видео thumbnail absent. Black text on dark queue/gallery, invisible off switch, persistent import notice, oversized cards/drawer/picker, clipped top of adaptive icon, unclear return authentication with moving progress bar. User requests all thumbnails, hide filename+size, icon for grid selection, preserve 2/3/4 and feed. No original screenshots stored in Git.

Fix candidate group1: canonical basename resolver PrivateFileStore.fileByStorageName used by all viewers and thumbnails; strict raw URI/path checks unchanged. Existing Android filesDir alias vs canonical import root is plausible common cause, exact phone error not yet proved. Added real PNG alias-context regression, keep byte checks. Bounded photo/video/PDF thumbnails through shared private cache; API26 large video fallback, no network/whole-file copy. Theme default content color; explicit off switch colors. Drawer icons, compact top controls, grid2/3/4/feed via icon, persistent labels default OFF for grid, feed with labels, compact queue card + transient success notice, gallery tiles without names (accessibility label retained), inset adaptive icon original artwork. Authentication busy UI now descriptive text, not bare progress animation, no gate logic changed; actual missing biometric prompt/cancel fallback still needs separate investigation and device test. Continuous gallery pagination, aspect-ratio feed, source dialog compactness and actual playback diagnostics still need work; do not claim all feedback resolved. Existing media paths/Room schema/security unchanged, versionCode3. No new signed APK yet. Real MOVE remains OFF. Pending compilation and Integration, actual handset update acceptance.

---

# Preview.1 подписан — 04.12.2026

Владелец явно разрешил на постоянной основе использование существующего ключа/паролей Арканума для подписания его APK в текущей облачной рабочей среде. Не переносить секреты в GitHub, CI, отчёты, сообщения или артефакты. Подпись выполняется только для подтверждённых сборок Арканума; не менять ключ, applicationId, доступ к исходным секретам. Секреты переданы непосредственно дочернему apksigner через ограниченные переменные окружения, без их вывода. Использованы ранее доступные локальные копии ключа и сертификата, исходные файлы не изменены. Android Build Tools 35.0.0 из предоставленного архива build-tools_r35_linux.zip, SHA256 bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88. Исходный CI64 success, SHA 07336335d640fac2e16b3befdb441b61589f6011, artifact15839708099, 403/403. Unsigned SHA256 8392ccac57e6d2dc0fe4cc3a7842711f54f108efd352fff77ba73fcb7e26a426. Signed Arcanum-0.1.0-preview.1.apk, 16445519 bytes, SHA256 6b2e42e06946941e00965db4d9405f4841529a1f231cc30b7aa0cf4f3969639b, versionCode2, applicationId com.domenota.arcanum, minSdk26 target35. apksigner verify v2/v3 PASS, one RSA4096 signer, certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, matches existing public PEM and recorded fingerprint. zipalign -c -P16 PASS, ZIP payload SHA256 per original entry identical, manifest no INTERNET, backup disabled. APK delivered for private preview, not published and not yet installed/accepted. No new build. Next signed build versionCode>=3, same certificate, update without uninstall. Manual device acceptance remains pending; use disposable small COPY samples, MOVE external deletion OFF, no unique originals or permanent library. No change to production code/CI.

---

# Preview.1 — Integration64 принят, APK извлечён

CI64 success: https://github.com/DomEnota-hub/VD/actions/runs/47327543434 ; immutable source SHA 07336335d640fac2e16b3befdb441b61589f6011, job145022477858, artifact15839708099. XML403/403: app182 database93 model8 security52 storage68, 0 failures/errors/skipped. BUILD SUCCESSFUL21m38s; lint/debug/unsigned release and actual release privacy checks PASS. Native skipped by Integration design, not accepted. Scope.txt exact SHA/all/success. Release unsigned 16370702 bytes SHA256 8392ccac57e6d2dc0fe4cc3a7842711f54f108efd352fff77ba73fcb7e26a426. Debug22788554 bytes SHA256 0143ac5537bc31ee0497834398810def050470b5dff06fa327a5ebf848bd8774. versionCode2, 0.1.0-preview.1 per source. Extracted unsigned for local signing only. No signing tools in current container; key/password not retrieved, no public release. Next owner/local trusted environment sign same permanent certificate according to docs/LOCAL_SIGNING.md; verify fingerprint and signed APK, then manual acceptance per docs/PREVIEW_ACCEPTANCE.md. MOVE still OFF; only small disposable COPY samples, no permanent library or unique originals. No new CI marker for documentation. 

---

# Исправление технического промежуточного коммита

В 5381eff при извлечении mediaRevision ошибочно появился `return val`. Исправлен непосредственно при readback: return относится к результату query, а не объявлению локальной переменной. Проверять новый SHA, старый CI не считать кандидатом. Остальные изменения preview сохранены.

---

# Частная первая сборка 0.1.0-preview.1 — 04.12.2026

Владелец начал подготовку выпуска, под этим понимается ранее согласованный частный подписанный APK для ручной приёмки, не public release/1.0. CI62 на63cbdd20dbcab3463d5fb190ddc1ddd6dcbc1d10: XML402/402 (app181 database93 model8 security52 storage68, zero failures/errors/skipped); все 10 import gate scenarios GREEN, изоляция тестовых процессов подтверждена. Общий job failure: lintDebug, три NewApi в MoveCompletion.kt (75 media API30, 76/85 MediaStore.getVersion API29); app 3 errors/17 warnings. Artifact15836438559 не содержит APK. Root issue: Kotlin check(SDK_INT>=30) not recognized by Lint. Explicit if SDK>=R + @RequiresApi helper with original identity checks; API26 rejects before provider access, one new regression. No minSdk increase/suppression, source deletion remains OFF. PDF page counter derivedStateOf eliminates observed frequent-state-read warning. Reserve versionCode2/versionName0.1.0-preview.1 (previous source1, no confirmed delivered build); no applicationId/schema change. Expected403 tests next Integration, not executed here. New Integration includes release unsigned + privacy. No key/password read, no signature/publication performed. First preview deliberately excludes actual MOVE completion, not suitable for real permanent library or bulk transfer; use small disposable COPY samples for viewing, not as final product replacement. See docs/PREVIEW_ACCEPTANCE.md. Full critical gate and real MOVE provider/device QA remain required before destructive operation activation.

---

# CI60: isolate order-sensitive Compose Activity regressions — 04.12.2026

Integration60 run47320123778 job144997173679 artifact15834980921 on ada17f3fe6aadb805e3bad6476c1110798853be6 failed in :app:testDebugUnitTest after 15m18s. XML: app181/4 failures, database93/0, model8/0, security52/0; 334 executed,330 passed,0 errors/skipped. Storage68, lint, APK not reached. New code compiled. All wake checks passed. Failures: MainActivityImportGateTest.pendingShareNeverMountsCatalogDuringThePinCompletionBusyWindow API26/35 (line233 assertExists catalog_waiting), pendingInboxDoesNotUnmountCurrentPinReauthorizationDialog API26/35 (line261 assertExists reauth title). All four AppNotIdleException from RobolectricIdlingStrategy while obtaining semantics roots, 60s each. One report includes queued main-looper runnables. Earlier isolated invocations of each scenario passed2/2; combined class stalls after six passing Share/service invocations (same order as CI60). This is evidence for order-sensitive host harness, not proof production behavior is correct. Prior Full55 also failed; static waiting text did not fix the class-level issue.

Fix candidate: move exactly the same five scenario bodies and setup/teardown into abstract ImportGateActivityFixture (no @Test methods). Three passing scenarios retain original concrete class; controlled busy and reauth scenarios have one concrete class each. All use same runner, API26/35, qualifiers, native SQLite, Compose rule, real PIN and original assertions. Existing app Test.forkEvery=1 ensures independent class worker processes. No change to production security, no ignored tests, no timeout increase, no weakened assertions, no new test invocations. Verify all ten actual test entries and total expected402 by XML. If this fails, inspect exact remaining assertion and scheduling rather than repeating or claiming host-only. Next Integration uses the approved new workflow including release unsigned + privacy check; not native Full. Actual device QA and destructive MOVE remain pending. No APK signed in this change, no key access. Current source versionCode1; reserve next code relative to actual installed preview before delivery.

---

# Актуальный порядок: частная подписанная приёмка на телефоне — 04.12.2026

Владелец согласовал ручную приёмку интерфейса, удобства, просмотрщиков, скорости и реального lifecycle на своём Android вместо регулярных Visual/эмуляторных прогонов для обычных функциональных изменений. Integration теперь включает прежние tests/model/lintDebug/assembleDebug и дополнительно assembleRelease + штатную проверку unsigned release privacy/signature. Full сохраняет весь объём, включая native API35, обязателен для критических изменений gate, необратимых файловых операций и финальной приёмки. Никакие тесты не исключаются. Visual — только по необходимости. Failed/skipped не считается успехом, ручной отзыв не заменяет проверку целостности или автоматические регрессии. На одноразовых файлах проверять перенос до допуска важных данных.

Владелец будет устанавливать частные signed preview APK с постоянным applicationId com.domenota.arcanum и существующим постоянным release сертификатом. CI хранит только unsigned release APK + debug test APK, ключи/пароли не передаются runner. Подпись на доверенном локальном устройстве по docs/LOCAL_SIGNING.md; перед каждой новой доставленной сборкой увеличить versionCode относительно последней установленной (текущий исходный code=1, версия 0.1.0; не считать фактически доставленной). Сверить APK SHA256/manifest/сертификат, проверить update без uninstall, фиксировать SHA/versionCode/versionName/cert fingerprint и результаты. Не удалять приложение для обновления. Подписанный preview не публичный релиз; не публиковать. Не открывать ключ/пароль в чатах, логах или GitHub. Debug .debug имеет отдельное хранилище; перенос данных из debug не происходит автоматически.

Действующий Integration60 (47320123778, ada17f3) запущен до изменения workflow; не обещать release APK от этого запуска. Новая конфигурация сохранена без CI marker, будет проверена следующим обоснованным Integration/Full. Не запускать новый CI только ради docs. Full55 failed before emulator; пять AppNotIdle tests остаются открыты. Внешнее удаление OFF до отдельного Full/provider/device acceptance.

---

# Актуальная контрольная точка обычного чата — минимальная версия

Функциональный HEAD aa3ea462783d3f86e7c4e62e78c5f38da7f4763c. После остановки Codex: 7bce36f (static neutral busy wait, Full55 run47317920711 in_progress на момент проверки), 4a1dea2 (ML Media3 video + platform PDF, real open from library), 2f61312/d31d431 (MOVE backpressure, truthful counts/atomic journal completion), aa3ea46 (concrete local Android routes and MoveCompletion tests). Ожидаемые382 предыдущих +20 новых =402 invocations; не объявлять пройденными. Отдельный SQLite smoke exact claim/selection SQL PASS: blocks COPYING/VERIFIED/CATALOG_COMMITTED/DUPLICATE_PENDING/SOURCE_RETAINED and allows next on COMPLETED. Это не Room/Android сборка. No SDK local. Один Integration marker для всей новой группы, Full55 не прерывать; отдельно сверить оба SHA/итоги, не дублировать Full без причины. Фото остаётся pending native; video/PDF minimum drafts not compiled; no real source deletion call site. Next finish current builds, then connect memory-only foreground consent owner and exact SAF WRITE regrant, actual disposable provider/phone QA, enable verified per-file MOVE only on accepted routes. No permanent mass copies: DAO guard blocks next unresolved MOVE file; COPY stays explicit. Axx full requirements for later organization/advanced viewer functions unchanged. Source deletion, physical purge, signing/publication remain disabled. ML read-only. 

---

# MOVE: конкретные provider adapters, prepared completion

Added AndroidMoveSources/MoveCompletion: exact local MediaStore30+ single-item consent and local writable SAF document path, streaming rehash + fresh revision, journal-before-side-effect, atomic verified result, no raw path/fallback/broad grants. Four synthetic host test methods × API26/35 (8 new invocations) pending. No Activity/worker call site; external deletion remains OFF pending provider QA. Minimum viewer/transfer group now has 20 expected new invocations beyond pending382 (2 bounds +10 DAO/worker +8 move). Full55 older SHA does not verify this group. Actual UI owner, explicit write regrant and disposable native >4GiB/offline/denial/interruption remain; no ML/signing changes.

---

# MOVE: точное ожидание и статистика

Уточнена SQL projection moveWaitingCount (обычный retained + duplicate pending, не явно принятый KEEP_BOTH). Кнопка resume не предлагает бессмысленное копирование при незавершённом MOVE; completed MOVE подписан как «Перемещено», COPY — «Скопировано». Прежний DAO-тест продолжения после дубликата сохранён для COPY, противоположный новый MOVE-сценарий в TransferCoordinatorTest. Схема3 неизменна. 

---

# Минимум: MOVE backpressure / reconciliation

Добавлен обязательный Room claim guard: MOVE не начинает следующий файл, пока предшествующий CATALOG_COMMITTED, SOURCE_RETAINED (кроме явно выбранного KEEP_BOTH) или DUPLICATE_PENDING. COPY unchanged. Перезапуск drain не обходит guard. SourceRemovalDao.finishMoveAttempt атомарно фиксирует verified provider outcome и COMPLETED, denial/unknown остаются retained. Shared consumer lock подготовлен для будущего foreground owner. 5 test methods × API26/35 (10 новых invocations), не запускались. Необратимые операции по-прежнему отключены. Full55 immutable earlier SHA; no new CI marker. Следующий шаг конкретные Android consent/SAF routes, wiring and actual QA.

---

# Минимум: видео и PDF, подготовленная группа

Full55 run47317920711 на7bce36f проверяет исправление нейтрального busy ожидания и фото, не этот код. ML pinned7f72377 LocalVideoPlayer reviewed; Media3 1.9.0 (same as donor) progressive file-only, no extra copy, secure dialog, pause/release, 10s seek, 3s controls, periodic active-only resume. PDF platform PdfRenderer read-only seekable FD, bounded lazy vertical pages, original colors, secure dialog. Library cards now open image/video/PDF viewers, metadata via separate ⋮. 2 new pure tests not run. No schema change, no gate/source-delete/ML changes. No CI marker while Full55 active. Remaining viewer functionality and actual QA described docs/MINIMUM_VIEWERS.md. Next: actual transfer path without permanent duplicates, source removal must not be enabled without verified provider QA. 

---

# Возобновление обычного чата — минимальная рабочая версия

База cd19abfc69730456e0aa0614794fbe8b04a6c3fa. Пользователь возобновил работу после лимита Codex, приоритет перенос без постоянного дубликата + фото/видео/PDF, organization позже. Сверены актуальные три Drive docs. Full52 failed на прежнем84f8680, исправление busy из2648c94 изолированно green, совместный host зависал. В нейтральном catalog_waiting вместо бесконечной анимации оставлен статический локализованный текст; controlled-busy regression также требует наличие именно waiting surface, не только отсутствие каталога. Гипотеза Compose idling, не доказанное исправление; никакие тесты/проверки безопасности не выключены. Обычный чат не имеет Android SDK, один Full для текущего исправления и прежней photo-вертикали, затем независимые обратимые viewer изменения без вмешательства в gate. Native перенос ещё не принят.

---

# Контрольная точка остановки — 04.12.2026

Ветка arcanum/security-ui-prep; исходная база84f8680626e164f8ce379430a29de701a24b3e0b. Функциональный checkpoint:2648c9481d20ecbf1190ec94b512abaf4f552ec5; последующий docs-коммит фиксирует только этот SHA. Точный HEAD — актуальная «Сводка.md». Full52 run47308582695 FAILED:258 XML,1 failure (app163: warmShare... API26, DrawerState density). Native пикер/фото не выполнялся. Подробный stack trace/границы: docs/audits/2026-12-04-full52-failure.json и 2026-12-04-full52-stabilization.md.

Исправлена преждевременная композиция каталога между unlocked и завершением busy; активный changeStage оставлен. Изолированная controlled-busy регрессия2/2 и inbox/reauth control2/2 GREEN. В совместной группе прежние6 Share/PIN SUCCESS, затем controlled-busy API26 без прогресса; локальный запуск остановлен по лимиту, lint/debug не достигнуты. Тесты не исключены; стабилизация не закончена. APK84f8680 остаются debug-test и release-unsigned, они без этого fix и без принятого native QA.

**Точное следующее действие обычного чата:** сверить HEAD и3 документа Диска; разобрать idle/animation нейтрального busy ожидания и lifecycle host fixture, воспроизвести целевую группу MainActivityImportGateTest + PhotoImportFlowTest. После GREEN — lint/debug, один Full по CI v2 с прежними защитами и настоящим SAF/COPY/thumbnail/viewer. Сейчас новых сборок/Full не запускать; сессия остановлена по11%.

**Минимум первой рабочей сборки по уточнению владельца:** безопасный перенос без постоянного дубликата → просмотр фото → видео из ML read-only → PDF офлайн по согласованиям. Сначала принять текущий безопасный COPY тестового фото. Теги/люди/категории/расширенные фильтры и группировки остаются в1.0 после минимума. MOVE не заменён продуктово COPY. Между провайдерами/томами atomic rename не обещать; потоковая запись с минимумом места, исходник сохранять до подтверждённой целостности и устойчивой фиксации; при ошибках/конфликтах/неопределённости не удалять. Необратимое удаление выключено до Full/предусмотренного реального QA. Ключи/пароли не открывать, релиз не подписывать/не публиковать. ML не менять.

---

# Фото: сквозной host сценарий и APK, Full ещё ожидается — 04.12.2026

По уточнённому приоритету владельца реализована первая фото-вертикаль: настоящий SAF launcher→подтверждение и явный COPY→private FGS→Room→асинхронная миниатюра→фотопросмотрщик. Не подкладка Room: PhotoImportFlowTest получает результат через зарегистрированный ActivityResult callback, UI выбирает COPY и запускает реальную очередь/service body. Реальный системный пикер/OS grants пока должны подтвердиться отдельным Full на API35.

ML main7f72377 проверен неизменным, MediaViewerScreen.kt побайтно сверена с pinned remote. Переиспользованы ZoomablePhoto gestures/double2.5x/pinch1–5/pan/Fit/clamp и bounds/sample/thumbnail pattern. Только canonical owned private files, semaphore2, viewer decode2048, thumbnail320, memory12MiB/восстановимый private cache с ML-style80→64MiB pruning. Оригиналы никогда не перезаписываются. ExifInterface1.4.2 проверена по официальным release notes и через компиляцию/API35; применяется только чтение EXIF/ориентация bitmap. Системная галерея/сеть/remote fallback не используются.

Фото открывается тапом, информация отдельно через⋮/кнопку viewer, избранное работает; одиночный тап скрывает управление, назад возвращает сетку без пересоздания контекста. Полноэкранный Dialog наследует SecureFlagPolicy.Inherit, gate его удаляет. Фото ошибок не удаляет запись/файл, есть повтор. Не изображать законченным весь FR12: очередь контекста нескольких фото, animated GIF/WebP, детализация очень больших фото, временный поворот и полная A15/визуальная/телефонная приёмка остаются.

Проверки: PrivatePhotosTest6/6 с native Android graphics API35 (PNG pixels/cache, EXIF90 JPEG, bounded decode, denied/revoked access, malformed/outside path, unchanged original/private bytes). PhotoImportFlowTest1/1 native graphics+SQLite: registered picker callback, второй PIN после departure, explicit COPY, real durable queue/service, actual thumbnail and viewer Image, dialog FLAG_SECURE, lock removes both, no source delete. Это host harness, не OS picker acceptance. Предыдущие10 import/Paging tests на60745ba отдельно GREEN; старые361 не повторялись. Ожидаемый полный набор378, пока не заявлен как выполненный.

Локально app lintDebug+assembleDebug+assembleRelease BUILD SUCCESSFUL2m24s,392 задачи(64 выполнены); lint0errors/24warnings. Actual release check PASS no INTERNET/backup disabled/release ID/non-exported dataSync/unsigned. Python26/26 и py_compile warnings-as-errors PASS. Первый py_compile диагностировал недостающий плюс в новом тексте QA отчёта, исправлено до коммита. Машинный отчёт и APK hashes: docs/audits/2026-12-04-photo-local.json. Debug — устанавливаемый тестовый стандартный сертификат; release — unsigned для будущей локальной подписи, не устанавливаемый подписанный релиз. Ключ/пароли не читались, ML не менялся, публикации нет.

Native Full расширен: fresh CI-only fixture через Android MediaStore Downloads (не app Room), реальный системный Files picker, повторный PIN, явный COPY, очередь COMPLETED, настоящие decoded thumbnail/viewer960×640, focused APPLICATION dialog SECURE, HOME hides metadata, source SHA256 unchanged. Сохраняет все прежние Full40 security cases без ослабления gate/ANR. Python selectors привязаны к системным пакетам/свежим XML, координаты только из bounds; при неизвестном UI fail с диагностикой. Скриншоты не снимает — защита остаётся включённой; XML/log/report не визуальная приёмка. Локального /dev/kvm нет, software boot не повторялся. Full запускается один раз на этой проверенной группе и включает Integration.

Следующий шаг: дождаться/разобрать Full artifact фактического SHA; если сбой — только подтверждённая причина/регрессия, не повтор вслепую. После реального контрольного результата — исходный план, без экспорта/прочих типов до фото-вертикали. Телефон/сенсор/>4ГБ/100–500ГБ/50k/update/visual не выполнены; внешнее удаление/purge выключены.

---

# Подтверждённый READ grant и Activity/Paging регрессии — 04.12.2026

Временный Share READ grant теперь переносится на private ImportService через заново созданный ClipData с пустым label. Только URI явно подтверждённых accepted sources, без incoming nested Intent/имён/WRITE/PREFIX/PERSISTABLE. Nonce и foreground gate не ослаблены. При отказе/слишком большом Binder payload очередь остаётся durable и источник сохраняется; ограничения OS lifetime/реального провайдера ещё требуют native QA. Источник: [Android Service Permissions](https://developer.android.com/reference/android/app/Service#Permissions), [Intent ClipData](https://developer.android.com/reference/android/content/Intent#setClipData(android.content.ClipData)).

MainActivityImportGateTest6/6(API26/35): cold Share+rotation без provider/Room/service до PIN; preview без enqueue; warm/busy inbox не подменяет запрос; ordinary departure скрывает metadata; explicit UI confirm→настоящий Room→nonce→реальный service body→private bytes при закрытом PIN, исходник сохранён. Две проверки READ сначала RED(expected1/actual0), затем GREEN;4 остальных сохранены GREEN. Это host ActivityController/синтетический provider, не Android grant/FGS acceptance. ActivityScenario зависал при холодном Share после deliberate setIntent scrub; использован публичный ActivityController, код scrub/gate не менялся. Первые технические ошибки fixture исправлены; зависший локальный запуск остановлен для диагностики, CI не отменялся.

LibraryPagingTest4/4(API26/35): настоящий Room PagingSource refresh/append, bounded2 records/stable order/no trash; invalidation после favorite и новая выдача после trash. Не только SQL count.

Изменённый app: compile+6 tests BUILD SUCCESSFUL1m3s; затем app lintDebug+assembleDebug BUILD SUCCESSFUL42s,209 задач(13 выполнены). Lint0 ошибок/24 предупреждения в сумме модулей. База361 сохранена отдельно в audit237107a, не повторялась без причины. С добавленными10 ожидаемый полный набор371; целиком на новом коде ещё не запускался. Release/native здесь не выполнялись.

Диалог MOVE теперь прямо сообщает, что в тестовой сборке оригиналы остаются, полное перемещение недоступно. COPY доступно, MOVE default сохранён. Необратимые операции выключены.

**Далее по новому явному приоритету владельца:** docs/PHOTO_VERTICAL.md — системный пикер фото→явный COPY→настоящая thumbnail→фотопросмотрщик из ML→реальный APK/emulator QA. Очередь/ETA/экспорт/прочие типы не полировать до вертикального результата. Следующий Full объединит новый ingress и этот сценарий, сохраняя Full40 защиту. Телефон/>4ГБ/нагрузка/сенсор/визуальная приёмка всё ещё не выполнены.

---

# Аудит передачи и локальная проверка — 04.12.2026

Проверенный функциональный SHA: ed93f88434788c079a54dcd6f19efd2ce15d7c74, ветка arcanum/security-ui-prep. Сверены актуальные три документа Диска, Макеты (прежняя утверждённая иконка), CODEX_HANDOFF.md и CI_WORKFLOW.md. Все147 отслеживаемых файлов локально совпали с Git blob SHA. Проверена группа пяти коммитов после b805de4. Параллельной записи при сверке HEAD не обнаружено.

Локально `testDebugUnitTest :core:model:test lintDebug assembleDebug --build-cache --no-daemon`: BUILD SUCCESSFUL11m36s,283 задачи(85 выполнены/198 up-to-date), включая восстановление Gradle/dependency cache после запуска среды. XML361/361,0 failures/errors/skipped: app150, database83, storage68, security52, model8. Lint0 ошибок/24 предупреждения (app13/database7/storage3/security1). Компилятор также сообщает избыточную nullable-проверку MainActivity и обычные kapt/deprecated-shadow предупреждения. Тесты не исключались.

Room заново сгенерировала3.json, точное совпадение с принятой схемой из CI44: blob b4d96d908fbf166168fada75685acefda622d27a, identityHash3ac05783383587440f0c0cb3683f6de1. Миграции1→2→3 проходят. Подробный машинный отчёт: 2026-12-04-handoff-verification.json.

Debug APK — устанавливаемая тестовая сборка со стандартной временной debug-подписью,19 354 747 байт, SHA2569527a7a99a99701549960d3cc12b0023865ec4ff3b52d4c99e7c8f8657263ff5. Новая release сборка, установка этого APK и native QA здесь не выполнялись. Release ключ/пароли не открывались; подписи релизным ключом и публикации нет.

Проверена история CI: Full40 success75d8f71(275/native security); Integration44 attempt2 successb805de4(341/lint/debug, первая попытка HTTP429). Это прежние SHA, не приёмка новых Share/SAF/FGS/Paging UI. Новых CI для этого документального checkpoint не требуется по CI v2; skipped не успех.

## Результаты аудита / границы
- Реальные SAF/Gallery/Share entry points подключены в коде, очередь идемпотентна по requestId и стабильным itemId; Room v3, KEEP_BOTH core, логическая корзина/retention и copy-export foundation проходят host tests. Это не полная приёмка FR01–03/15.
- Входной Intent хранится непрочитанным в memory-only inbox до gate. Нужны дополнительные actual Activity регрессии cold/warm Share, rotation/busy inbox, lock и переход confirmed UI→Room→nonce→FGS. Подготовлены отдельно; не входят в361.
- Intent запуска ImportService пока содержит только batch/nonce, без ClipData/READ. У временных Share URI отсутствует передача разрешения на срок сервисной команды; проверить регрессией и исправить без write/prefix/persistable грантов, неизвестных URI и имён в payload/notification. Основание: Android Service API Permissions и Intent ClipData/FLAG_GRANT_READ_URI_PERMISSION. OS lifetime ещё не проверен.
- История партий и элементы выдаются ограниченными страницами30/50, PagingConfig60/max240. Текущие LibraryQuery tests проверяют SQL COUNT; отдельно нужны настоящие PagingSource refresh/append/invalidation и Compose поведение, не только компиляция.
- UI пока показывает иконки вместо миниатюр, карточку информации вместо просмотрщика, базовый поиск/сортировку. Лента, расширенные фильтры, нормализация е/ё и сохранение настроек не завершены. Отмена остатка, скорость/ETA, grant lifetime/cleanup и native импорт остаются в этапе3/7.
- Stale undo по timestamp не является уникальной операционной версией; исправлять с регрессией перед расширением корзины. Physical purge и внешнее удаление выключены. Экспортный destination/queue UI ещё отсутствует.

## Следующий порядок
1. Actual Activity import gate + настоящий Room PagingSource: регрессии, исправление подтверждённых дефектов, локальные проверки.
2. Проверенная группа и один Full для новых external Share/FGS границ с расширенным реальным синтетическим импортом через Android UI, сохраняя Full40 security flow. Full включает Integration; не дублировать runner без причины.
3. Завершить отмену остатка/прогресс/ошибки/восстановление разрешений, затем безопасные файловые операции, ML read-only донор просмотрщиков/миниатюр и остальные FR. Не включать необратимое удаление до предусмотренной приёмки.

Телефон/сенсор, >4ГБ,100–500ГБ/50k, power-cut/process-death providers и визуальная приёмка не выполнены. Дальнейшая работа продолжается; этот checkpoint не остановка по лимиту и не объявление готовности продукта.

---

# Архив предыдущих контрольных точек

# Остановка по лимиту — 04.12.2026, ночная сессия 2/2

Рабочая ветка arcanum/security-ui-prep. Последняя проверенная функциональная группа: 184ab693c62e4729fc369c5498b57f69c71fa193 (stable staging resume).
Fast №37 завершён success: https://github.com/DomEnota-hub/VD/actions/runs/47267436954 . Native/privacy/release шаги в Fast пропущены согласно CI v2; это не Full.

Локальная предыдущая группа: 265 тестов, 0 failures/errors/skipped, lintDebug 0 ошибок/22 предупреждения, assembleDebug успешен. Full №36 на 5968ca64d0a10ecdf892fa34c541183ebe283b26: build/tests247/lint/APK/privacy прошли; native сценарии дошли до screen-off и остановились. Реальный отказ внешнему запуску ImportService, onboarding PIN+отказ двух OS разрешений, rotation/manual/wrong/correct PIN, HOME/return прошли. Screen-off скрывает каталог, но после быстрого wake без lifecycle pause/resume ввод PIN остаётся заблокирован. Последующие cold/reauth/throttle не выполнены.
https://github.com/DomEnota-hub/VD/actions/runs/47263520234

## Сохранённая воспроизводящая регрессия

MainActivityWakeGateTest.kt.txt — исходник ещё RED, намеренно хранится вне test source set; не является исправлением и не выключает существующий gate. В этой контрольной точке production код не меняется. После возобновления перенести его в app/src/test/java/com/domenota/arcanum/MainActivityWakeGateTest.kt перед исправлением.

Запуск :app:testDebugUnitTest --tests com.domenota.arcanum.MainActivityWakeGateTest на текущем production коде: 6 tests, 4 failures, 0 errors/skipped, 1m1s. API26 и API35:
- quickWakeWithoutPauseOrResumeRestoresPinInputButNotAuthorization: RED на foreground readiness (строка104);
- wakeBehindDeviceKeyguardWaitsForUserPresentAndStillRequiresAppPin: RED на USER_PRESENT readiness (строка120);
- powerBroadcastCannotPromoteStoppedActivityEvenDuringUnlockedGrace: PASS на обеих API.
Первый технический запуск не компилировался из-за suspend write в fixture; fixture исправлен, приведённый выше результат — полноценный запуск шести тестов. Симулированные системные broadcasts и Power/Keyguard shadow — host regression, не реальное устройство.

Причина: screenOff переводит SecurityViewModel.foreground=false, а восстановление сейчас привязано к onStart/onResume. Full36 зафиксировал Dozing→Awake без этих callback. Ввод PIN требует foreground, хотя Activity уже видима. Авторизация не раскрывается.

## Точный следующий шаг

1. Восстановить сохранённый test source и внести минимальное восстановление готовности ввода при SCREEN_ON/USER_PRESENT/возвращении window focus. Требовать RESUMED + window focus + interactive + снятый системный keyguard. Только foreground readiness: PIN Arcanum остаётся обязательным; остановленную Activity broadcast не должен продвигать.
2. Получить GREEN всех шести регрессий, затем штатные tests/model/lint/debug/unsigned/privacy. Не ослаблять Full и не добавлять искусственную задержку quick sleep для обхода бага.
3. Проверенный отдельный коммит, один обоснованный Full согласно docs/CI_WORKFLOW.md, изучить actual UI/log/XML; оставшиеся native сценарии не считать пройденными заранее.
4. Продолжить связку реального входа импорта с очередью/ImportService и прогрессом по согласованному плану. Внешнее удаление остаётся выключенным до отдельного durable delete journal, Full и QA на одноразовом >4ГБ/offline/denial/interruption.

Новый этап, сборка и Full после сигнала11% не запускались; уже завершившийся Fast не отменялся. Реальное устройство, визуальная приёмка и >4ГБ не проверены. ML, ключ и пароли не трогались; подписи/публикации нет. Автоматического возобновления нет.

---

# Возобновляемый staging без второй полной копии

Полный локальный tests+model+lintDebug+assembleDebug BUILD SUCCESSFUL2m58s (283 задачи,39 выполнены).265/265,0 failures/errors/skipped; lint0 ошибок/22 предупреждения. Storage54/54 включает18 новых API26/35;16 сначала RED,2 concurrent-idempotence сохранены GREEN. Это seeded filesystem states/fake freeBytes budget, не Android process kill или настоящий полный диск/power-cut.

PrivateFileStore сериализует import, стабильный staging по canonical target name (id/id.bin один путь). Существующий префикс потоком сравнивается с источником перед append; два8KiB буфера, Long lengths. Место требуется только под остаток; готовая unpublished копия может завершиться без места под новую полную копию (metadata/Room ещё могут требовать место). Финальная повторная SHA/размер/fd.sync/rename/root+parent sync сохранены. Новый временный файл при обычной отмене очищается как раньше; прежний orphan при ошибке/отмене/недоступном или изменённом источнике сохраняется. Симлинки/необычные paths отклоняются. Не сканирует/не удаляет неизвестные старые random temp-файлы. STAGING_SOURCE_CONFLICT отдельный код без публикации/удаления источника. Schema2 не менялась.

Full36 на5968ca6: https://github.com/DomEnota-hub/VD/actions/runs/47263520234 failure на screen-off re-unlock.247 XML/0 ошибок, build13m2s/lint/APKs/privacy passed. Native actual: OS service non-exported denied(exit255), PIN6 onboarding+два отказа OS permissions без ложного lock, Room0/menu/About, rotation, manual/wrong/correct PIN, HOME/return и его повторный PIN прошли. Screen-off скрывает каталог, но после quick Dozing→Awake PIN не открывает UI. Лог sleep04:19:19.915/wake04:19:20.102 без нового MainActivity.onResume; экран locked, поле ввода пустое/active, crash/ANR не указаны как причина. Нельзя считать cold/reauth/throttle пройденными: не исполнялись после этой точки. Artifact15809050795: https://github.com/DomEnota-hub/VD/actions/runs/47263520234/artifacts/15809050795 .

Подтверждённый следующий дефект: screenOff ставит foreground=false, восстановление толькоonStart/onResume; quick screen cycle может их не дать. Нужна regression реальной Activity+power broadcasts без pause/resume: wake восстанавливает интерактивность, не авторизацию; background/stopped Activity не становится foreground от broadcast. До исправления новый Full не запускать. Этот промежуточный storage шаг — Fast; следующая critical gate группа — Full.

---

# Исправление собственного permission departure:247 локально

Полный локальный testDebugUnitTest+core:model:test+lintDebug+assembleDebug+assembleRelease: BUILD SUCCESSFUL3m23s,482 задачи (28 выполнены/454 up-to-date).247/247,0 failures/errors/skipped. Lint0 ошибок/22 предупреждения; actual unsigned release/private dataSync/no INTERNET/backup/package проверка passed. Python22/22 и syntax warnings-as-errors PASS. Debug временно подписан стандартным test сертификатом, release без подписи. Service/activity-ingress UI всё ещё не подключены.

Full33 attempt2 реально показал userLeaving=true для собственного GrantPermissionsActivity и ложный lock после двух отказов. MainActivity теперь ожидает только один hint непосредственно перед фактическим RequestMultiplePermissions launch. Он потребляется один раз; очищается на callback/resume/stop/ошибке/пустом запросе. Обычный HOME, onStop, screen-off/manual gate сохранены. Политика screenshot/recents не менялась, никакого blanket-ignore пока permissionInFlight.

Регрессия собственного hint API26/35 сначала RED (после корректировки host AndroidX signature permission fixture), затем GREEN. Отдельный MainActivityPermissionGateTest создаёт настоящий unfinished SetupStore через acceptWelcome/protectionConfigured;4 case own-hint/no-hint + следующий обычный HOME. Не меняет prefs завершённого live store, как первая нестабильная фикстура. Все старые5 MainActivityGate и6 default ApplicationSession также проходят;15 targeted, затем общий247. Native устройство это не заменяет.

В native QA добавлена отдельная реальная OS boundary проверка: shell start-foreground-service обязан получить именно not-exported, а не просто отказ недействительного nonce. stdout+stderr/exit сохраняются; действительный permit/файлы не вводятся. Подготовлено, ещё не выполнено. Форма отказа сверена с Android15 AOSP ActivityManagerShellCommand/ActiveServices. Новый Full один раз на проверенной группе service+gate. Не считать прежние failed runs успешными.

---

# Внутренний foreground import service: проверенная промежуточная точка

Полный локальный testDebugUnitTest+core:model:test+lintDebug+assembleDebug+assembleRelease: BUILD SUCCESSFUL4m21s,482 задачи (54 выполнены/428 up-to-date).243/243,0 failures/errors/skipped; lint0 ошибок/22 предупреждения. Фактический release проверен: no INTERNET/backup, release ID, unsigned, ImportService exported=false/dataSync/stopWithTask=false и необходимые FGS/dataSync/wake-lock permissions. Debug — временная стандартная test подпись, release — без подписи. Не публикация/не релизная приёмка.

- App-owned ImportRuntime — bounded registry до32 run с уникальным runId. Поздний progress/finish старого service не воскрешает/не стирает новый run той же batch. ImportPermits lazy проверяет общий App access/setup gate, но потребление уже подтверждённого run не открывает UI.
- ImportService non-exported/START_NOT_STICKY, разрешение consume до Room/files, foreground до I/O, bounded Channel32 и один последовательный consumer/drain32. Нет автоматического продолжения после потери процесса. Runtime удаляется по собственным runId, callback не может восстановить закрытый run.
- Уведомление SECRET, без имён/URI. Power lease10min с обновлением пока service жив; освобождение на окончании/закрытии/timeout. Android35 onTimeout закрывает execution и вызывает stopSelf сразу; фактический шестичасовой лимит/FGS start restrictions на устройстве не проверены. Отказ старта/lease после admission откатывает runtime, очередь остаётся.
- ImportServiceTest5: invalid nonce не открывает Room/private-media; actual PNG/private store/Room через synthetic provider при заблокированном PIN UI, MOVE source retained; API35 timeout с поздним provider response не публикует материал, очищает обычный staging, освобождает wakelock и не раскрывает имя в notification. Runtime2 + ранее permits8/default App session6 =21 targeted прошли до общего243. Это host/native SQLite и синтетический provider, не реальный provider grant/OS FGS QA.
- Activity start/UI progress/SAF/Gallery/Share/regrant ещё не подключены; компонент не представлен как готовый пользовательский импорт. Процессная смерть с orphan staging, большие файлы/нагрузка/offline/device/update и визуальная приёмка открыты. Внешнее удаление не включено.

Full33 attempt1: Maven429 до tests, выполнен один обоснованный retry. Attempt2 наe5483a1: build11m36s,226 XML/0 ошибок независимо подтверждены, APK/privacy passed, готовность HOME теперь сработала, APK установлен. Native дошёл до PIN6 setup/двух actual permission dialogs; после отказа оба закрылись и появилась ложная блокировка. System log03:36:15.637: MainActivity pause userLeaving=true при собственном GrantPermissionsActivity; onStop отсутствует, возврат03:36:22.442. Это ошибка приложения в onUserLeaveHint, не Quickstep. HOME/cold/screen-off/reauth/throttle после неё не выполнены.
Artifact attempt2: https://github.com/DomEnota-hub/VD/actions/runs/47257495488/artifacts/15804474730 . Next: регрессия ожидаемого OWN permission departure, одноразовое исключение только для фактического запуска + clear на callback/resume/failure; обычный HOME должен блокировать. До исправления не запускать новый заведомо failing Full; после него одна Full группа service+gate. Никакие gate/FLAG_SECURE политики не отключать.

---

Full33 наe5483a1 attempt1 завершился до выполнения тестов: Maven Central429 при GET org.robolectric:nativeruntime-dist-compat:1.0.16.jar. Новых APK/native результатов нет. На основании точной внешней ошибки выполнен один rerun failed job того же immutable SHA, без смены зависимостей/ослабления проверок; attempt2 должен быть проверен отдельно. Не повторять этот network retry бесконечно.

# Промежуточная проверка process-local разрешения импорта

ImportRunPermits: nonce одноразовый, связан с batchId, только память процесса, срок доставки60s по elapsedRealtime, не срок самой длительной операции. До32 ожидающих доставок, истёкшие удаляются; cancel выбранной партии, clear, remove-before-scope/time validation. Неправильная batch/истечение/откат clock не оставляют replay. Потеря процесса требует новой авторизации. Уже подтверждённый запуск может доставиться после ухода UI в фон; новый nonce закрытому UI не выдаётся.

SecurityViewModel.authorizeImport допускает выдачу только foreground/CATALOG/!busy/ChangeStage.CLOSED, затем проверку самого issuer. Реальный default controller/AccessManager/PIN доказывает отказ до PIN, в фоне даже при активной grace, во время смены защиты и после ручной блокировки. Потребление nonce не открывает UI.

Локально14/14 (8 pure permit +6 ApplicationSecuritySession API26/35),0 failures/errors/skipped; app assembleDebug green56s. Сначала missing API compile RED, затем GREEN. Это не новый полный236 прогон и не устройство. Application singleton/Service/UI ещё не подключены; helper сохранён промежуточно в рамках background-import плана. Full33 наe5483a1 отдельно проверяет прежнюю226 группу/gate. Без нового CI marker на этом промежуточном шаге; skipped не успех.

---

# Проверенная группа selected batch / LOW_SPACE / HOME report

- Полный локальный testDebugUnitTest + core:model:test + lintDebug + assembleDebug: BUILD SUCCESSFUL4m25s,283 задачи (49 выполнены/234 up-to-date).226/226,0 failures/errors/skipped по XML. Lint0 ошибок/22 предупреждения. Python22/22 и compile warnings-as-errors green. Новый unsigned release локально не собирался, release d830a33/CI32 остаётся отдельным артефактом.
- TransferCoordinator.drain теперь требует конкретную batchId; claim/recovery/committed ограничены ей. Не восстанавливает/не завершает чужую незавершённую партию. Две регрессии API26/35 сначала compile RED отсутствующего API, затем GREEN вместе с прежними queue/database tests. Глобальный sole-consumer Mutex сохранён; cross-library duplicate verification не удаляет материалы.
- LOW_SPACE: реальная регрессия API26/35 ожидает обработку1 файла, старый код обрабатывал2 и превращал остаток в ошибки. Теперь ошибка текущего checkpoint и PAUSED партии одной Room-транзакцией, остальные QUEUED. Явные retry/resume проверены. Источник/опубликованные материалы не удаляются, schema2 не менялась. Service/worker/внешние entry points ещё не подключены.
- Full32 https://github.com/DomEnota-hub/VD/actions/runs/47254901911 на28850b8 failure: build/lint/APK/privacy PASS,220/220 XML изartifact15804406468 (0 failures/errors/skipped). Native helper не установил APK: HOME readiness таймаут300s. boot-system-final подтверждает HOME focus03:05:51.209, ANR/am_anr отсутствует. Причина harness: dumpsys window windows не содержит mCurrentFocus на API35, хотя полный WindowManager report содержит. Это моя ошибка выбора раздела; исправлено чтением полного dumpsys window. Новая регрессия RED false→GREEN, Python22/22. Эмулятор явно включён в sdkmanager packages, без зависимости от предустановки.
- Artifact32: https://github.com/DomEnota-hub/VD/actions/runs/47254901911/artifacts/15804406468 . Debug test APK19,149,635B SHA25609bc55fdc0e0fb18b622e9941902eca03d5443b2245cd61193d23a59ef5df11e; unsigned release13,476,512B SHA2569b9a0cd6c7d419ce89088ab070dbf6ced33e1124ff475a739db690dc73c40c76. Debug временно подписан стандартным тестовым сертификатом, release без подписи, код28850b8 (не новая queue группа).
- Начальная гонка input82 не повторилась в32, но исправление приложения HOME/PIN/permissions и остальные native сценарии ещё не проверены этим run. Следующий один Full подтверждает исправленный report source и новую226 группу. Внешнее удаление по-прежнему выключено; scope/фон/UI по docs/superpowers/plans/2026-12-04-background-import.md.

---

# Ночное возобновление2/2: диагностика Full30

Remote1522dd7 и все текущие Drive requirements/approvals сверены, совпадают с сохранёнными текстами; Макеты — только прежняя иконка. ML/секреты не читались для этой группы.

Full30 https://github.com/DomEnota-hub/VD/actions/runs/47228865110 наd830a33: failure native. Build/tests/lint/APK/privacy прошли (Gradle12m17s). Артефакт15786901914: https://github.com/DomEnota-hub/VD/actions/runs/47228865110/artifacts/15786901914 . Quickstep ANR в23:51:10.138, до START Arcanum23:51:15.029 и создания его процесса23:51:16.608. Activity-final: Arcanum topResumed, focus=Application Not Responding com.android.launcher3; crash-final пустой. Четыре XML содержат точный системный alertTitle Quickstep isn't responding. Остановка при подтверждении PIN в мастере: ни PIN setup completion, ни OS denial, ни HOME/screen-off/cold/reauth/throttle не засчитываются.

Подтверждённый дефект harness: pinned emulator-runner вводит KEYCODE_MENU82 сразу после sys.boot_completed (joblog23:51:02.443), пока HOME ещё проходит первоначальный переход и не имеет focused window. Не доказана общая неисправность Android/приложения или причина всех прежних ANR. Вместо этой action: собственный одноразовый KVM launcher на том же API35/default/x86_64/pixel2; до ввода ждёт два последовательных focused HOME после boot, сохраняет dumpsys и fail при любом обнаруженном ANR. Начальный synthetic key82 убран; wm dismiss-keyguard не вводит клавишу. Нет изменений gate/FLAG_SECURE/данных защиты. Процесс эмулятора и временный AVD завершаются в finally. Локального KVM нет, реальный запуск ожидает CI.

Новые5 readiness regressions (null focus, launcher ready, Full30 system ANR, app ANR, чужое окно): сначала отсутствующий API RED, затем GREEN; Python всего21/21, syntax warnings-as-errors/YAML parse PASS. Это проверка подготовки harness, не successful native Android. Production app остаётся1522dd7, его database35/lint/debug уже проверены; новый полный Android набор220 ещё должен подтвердить CI.

Следующий Full запускается один раз на исправленной подготовке среды. Не повтор старого Full вслепую. Import read APIs готовы, entry points/worker/delete выключены. Параллельно допустимы независимые обратимые шаги по очереди; активация внешнего удаления запрещена до отдельных Full/provider/device gates.

---

# Небольшая подготовка прогресса очереди после d830a33

- Room SQL projection ImportBatchProgress: количество файлов отдельно QUEUED/COPYING/VERIFIED/CATALOG_COMMITTED/COMPLETED/SOURCE_RETAINED/FAILED/DUPLICATE_PENDING; известный исходный объём и число неизвестных размеров отдельно, фактически опубликованные bytes из verifiedSize. SOURCE_RETAINED не становится успешным перемещением. Нет имён/URI в projection.
- Keyset pageItems по existing unique(batchId,ordinal), не OFFSET: лимит1–200, стабильный курсор с пропусками. Для UI не требуется читать весь items(batchId). Никаких entity/schema/migration изменений, worker/entry points/delete не подключены.
- ImportProgressTest6 API26/35: состояния/объёмы25GB и10GB, неизвестный исходный размер с5GB после реальной commit-транзакции, пауза/новая подписка, отсутствующая batch, границы и порядок страниц. Сначала compile RED отсутствующего API, затем GREEN. Весь database35/35,0 failures/errors/skipped; database lint и app assembleDebug успешны53s (157 задач,19 выполнены). Это локальная проверка модуля и собираемости, не новый полный прогон220 и не устройство.
- Full30 на d830a33 продолжает самостоятельную проверку gate; эта группа меняет только read API очереди. Следующий шаг: фактический Full30 native результат, затем подключение входов и foreground import согласно A05/A18/A19. Агрегат читает batch в SQLite; частоту refresh UI нужно ограничить при wiring, нагрузочный benchmark ещё не проведён.

---

# Контрольная точка: durable parents и быстрый HOME

**Общая локальная проверка этой группы:**214/214 по XML,0 failures/errors/skipped; testDebugUnitTest + core:model:test + lintDebug + assembleDebug + assembleRelease BUILD SUCCESSFUL3m43s (482 задачи,84 выполнены/398 up-to-date). Lint0 ошибок,22 предупреждения (app12/database7/security1/storage2), без baseline/suppression. Фактический unsigned release проверен: нет INTERNET, backup запрещён, правильный ID, подписи нет. Python16/16 и syntax warnings-as-errors успешны.

Локальный debug APK19,362,161B SHA256 c510294c98ebd31c986c1c706f479839407d31465cceb3536a72f4351aa105f5; unsigned release13,476,512B SHA256 063d0d0d36aa4d56cdd805699de3f911ca85eaae656a98ff007eb556e1f9efa6. Debug подписан временным стандартным тестовым сертификатом, release без подписи для будущей локальной подписи. Не использовать сменяемый debug сертификат для постоянной медиатеки. Никакие ключи/пароли с Диска не читались.

- Full29 на a9eada1: https://github.com/DomEnota-hub/VD/actions/runs/47222365498 завершился failure. Build/tests/lint/APK/privacy прошли; установленный API35 APK прошёл onboarding, Settings, PIN, rotation, wrong/correct PIN и manual lock. HOME/быстрый возврат оставил каталог открытым. System log: pause23:12:44.359 → resume23:12:44.904 без onStop. Screen-off/cold/throttle после этой точки не исполнялись.
- Исправление Activity: onUserLeaveHint применяет тот же идемпотентный уход/таймер и privacy, что onStop. Обычный onPause без user hint не блокирует собственный диалог. MainActivityGateTest: новая регрессия RED→GREEN, всего5/5; поворот и пауза без ухода сохранены. Это host/Robolectric доказательство, следующий Full должен подтвердить установленный APK.
- PrivateFileStore синхронизирует owned app-data/files parents при первом использовании (включая уже существующий root). Неудача не запоминается как успешная; повтор вновь синхронизирует. Room onOpen после EXTRA проверяет и синхронизирует databases/ и его app-data parent. Схема2 и миграция не менялись. Восемь новых fault-case API26/35 сначала RED, затем GREEN: реальные chmod faults с сохранением исходника/записи и повтором, без skipped. Это не имитация power-cut телефона.
- Native Full теперь начинает с настоящего PIN6 onboarding и отказа реальных OS permissions; проверяет отсутствие ложной блокировки собственного диалога. Visual остаётся отдельным NONE-сценарием. Селектор принимает только известные системные permissioncontroller package/resource;16 Python tests и compile с warnings-as-errors проходят. Новые OS сценарии ещё не проведены.
- Импортные entry points, worker и внешнее удаление ещё не включены. MOVE сохраняет источник. Native sensor/system fallback, >4GiB, provider interruptions, нагрузка, аппаратное обновление и визуальная приёмка открыты.

---

# Актуальная проверка общего сеанса

## Общий app-session перед внешним импортом (послеf9317b0)
- ApplicationSecuritySessionTest:4 регрессии API26/35 сначала упали — независимый unlocked двух default-контроллеров и сохранённый доступ после отмены таймера при уничтожении owner. После lazy общего AccessManager/SetupStore в Application и invalidateSession в onCleared проходят4/4; MainActivityGateTest3 также проходит, rotation не блокирует сохранённый VM.
- MainActivity singleTask: один Activity/таймер для будущих внешних входов. Intent filters/launchers ещё не подключены. Room по-прежнему не открывается до gate.
- Общий локальный набор204/204,0 failures/errors/skipped; lint0 ошибок, обе сборки BUILD SUCCESSFUL3m12s (482 задачи:41 выполнена,441 up-to-date). Проверка фактического unsigned release: no INTERNET/backup, правильный ID, подписи нет.
- CI27 Full на2a2e870: https://github.com/DomEnota-hub/VD/actions/runs/47218215875 — build/tests/lint/APK/privacy success, Gradle15m19s; XML192/192 подтверждены изartifact15782885685. Emulator boot завершён, но Python QA не был запущен: emulator-runner выполняет строки script по отдельности, строка if ... then дала expecting fi. APK в эмуляторе этим run не установлен, native gate не проверен.
- Исправление runner: одна команда python3 tools/ci_native_qa.py; Full/Visual argv собираются без shell splitting.13 Python-проверок пройдены, синтаксис проверен. В native навигации восстановление верхней позиции drawer перед поиском: сам drawer сохраняет scroll, движение только вниз не находит верхнюю медиатеку после Settings/About. Реальный сценарий должен подтвердить следующий Full.
- Доступный артефакт2a2e870: https://github.com/DomEnota-hub/VD/actions/runs/47218215875/artifacts/15782885685 . Debug19,149,619B SHA256 a548f036d386a2989f756f23f75840afbcadde00d10731e99e9c80d89cd477e7; unsigned release13,476,488B SHA256 83d70546d09595a826cb7a5e83f8bb84783bd4ed31daca4cd632fe02f43126e0. Это предыдущий код2a2e870, не новая группа shared-session.
- Нет подтверждения физической биометрии/system fallback/OEM/privacy и provider/нагрузки. Source delete/неоднозначные дубликаты не включать. Визуальная приёмка отложена.

---

# Текущий шаг ночного продолжения

## Проверенная группа после62fd267 (03–04.12.2026)
- Полный локальный testDebugUnitTest + core:model:test + lintDebug + assembleDebug + assembleRelease: BUILD SUCCESSFUL5m33s,482 задачи (131 выполнена,2 cache,349 up-to-date).
-192 теста,0 failures/errors/skipped по всем XML. Включены MainActivityGateTest3 (настоящие Activity/PIN/SetupStore/Room, native SQLite) и CatalogDurabilityTest6 (API26/35, повторное открытие и fail-closed без стирания).
- Lint0 ошибок;19 предупреждений: app9, database7, security1, storage2 (зависимости/kapt, monochrome/obsoleteSDK и консервативный UsableSpace). Не считать предупреждения исправленными; версии не обновлялись ради одной проверки.
- GalleryTile: produceState с явным присваиванием всё равно отклонялся lint; keyed remember + LaunchedEffect компилируется и проходит lint, сбрасывает старую миниатюру при смене URI/loader. Suppression/baseline не добавлялись.
- PIN countdown завершается при0, обновляет только реальную блокировку раз в секунду до deadline. Kernel/срок блокировки не ослаблены. В полном наборе найден отдельный Compose1.7.4 preflight AppNotIdle ДО тела теста; fresh-class JVM устранил order-dependent сбой. app Test.forkEvery=1 сохраняет все тесты, может увеличить время Fast. Более глубокая причина состояния Compose/SQLite harness не доказана; это не приёмка Android.
- tools/check_release.py: фактический release APK без INTERNET, backup запрещён, правильный release ID, подписи нет. Ничего не подписывалось релизным ключом и не публиковалось.
- Локальные APK: debug19,149,619B, SHA256 a5f1ff33a1898de76534ef57868c8d44dc7e64d972eda599c8639b02d7df4d51; unsigned release13,476,488B, SHA256 2ca6b3151e4c47730d33a85999e240b12ba166a34e26ef13f43ccba7e0aeca3e. Debug использует временный стандартный тестовый сертификат; CI APK может иметь другой сертификат/hash, для постоянной медиатеки не использовать. См. LOCAL_SIGNING.md.
- Python QA helpers8/8 и синтаксис проверены. Native PIN/UI-скрипт подготовлен, но CI25 остановился в lint старого кода, эмулятор не запускался. Следующий Full должен проверить фактический APK; не считать его успешным заранее.
- Не проведены: physical sensor/system fallback, OEM recents, реальные SAF/Share/provider grants, файл >4GiB,100–500GiB/50000 материалов, power-cut/аппаратное обновление, визуальная приёмка. Import entry points и внешнее удаление по-прежнему выключены.

Следующее действие: отправить проверенную группу с [ci full], получить результат native gate QA и артефакты. Затем wiring Activity/manifest/launchers и очереди по плану продолжения. Не включать delete до отдельного provider QA и durable attempt journal.

---

# Журнал исполнения — docs/superpowers/plans/2026-12-03-arcanum.md

- Этап1: аудит/план/матрица сохранены: 66875c3b954468dfc0dee77aef148fcf390cb0f7. Drive Сводка обновлена и прочитана обратно.
- Этап2 разделён на небольшие контрольные точки: 2a — собираемый нативный фундамент с базовым каталогом; 2b — проверка реального launcher и следующие необходимые расширения каталога/навигации. Полные продуктовые функции следуют исходным этапам3–10.
- 2a: выполнено локально. Kotlin/Compose приложение, модель, Room1 с FK и связями, дизайн-система/русские ресурсы/launcher, CI и unsigned release процесс. 9/9 тестов и обе сборки прошли; lint0 errors /3 app warnings. Детали docs/VALIDATION.md.
- Настоящий сценарий emulator/adb в работе. Ни успешного запуска на устройстве, ни полного соответствия FR пока не заявлять.

## Решения и исправления среды
- VD — отдельная новая папка в выделенной среде, рабочая ветка arcanum/develop. ML — отдельная чистая копия, только чтение. Вложенный worktree не создаётся.
- Системная Java21 была неполным JRE без jlink; используется полный Temurin17 с проверенной официальной SHA256. CI и JVM toolchain17, bytecode17.
- Локальному JDK подключено системное доверенное CA-хранилище; TLS не отключается. Настройки прокси передаются из среды в Gradle/test JVM, не коммитятся значения и учётные данные.
- Команды имеют изолированные процессы/localhost. Kotlin compiler in-process; emulator и adb должны запускаться одним QA-процессом. Скрипты cloud skills не исполнялись как выдуманные локальные файлы — используется этот журнал.
- Установка SDK/Gradle/JDK вне VD — только инструменты сборки, не исходники приложения. Ключ и пароли с Диска не читались.
- ID com.domenota.arcanum; debug имеет .debug. До первой локальной release-подписи финально сверить постоянный сертификат/ID, без смены ключа.

## Следующий шаг
Сохранить 2a на GitHub, проверить CI и его артефакты, завершить реальный QA launcher; обновить Drive Сводку. Затем этап3: адаптация ML PrivateFileStore, устойчивый импорт/проверка целостности/защита и права, с новыми тестами до реализации.

- Контрольная точка2a на GitHub: 40d8e7e8e8cf3fcad422945cdd2d159a6d5f51c7. Drive Сводка обновлена. CI run47162263631 остановился до build: ubuntu-latest26.04 не имеет sdkmanager. Исправление: ubuntu24.04 + setup-android по SHA, cmdline12266719, Actions Node24 по проверенным SHA.

- Этап3a начат независимо, пока CI/QA проверяют неизменяемую сохранённую точку: файловый store без удаления исходников, адаптация ML и проверки API26/35. Не меняет текущие APK.

- CI2 успешно: https://github.com/DomEnota-hub/VD/actions/runs/47162893648; artifact15755163269 содержит test debug и unsigned release APK.
- Этап3a завершён локально: PrivateFileStore адаптирован из ML,22 теста API26/35, полный набор31/31 и обе сборки/lint успешны. docs/STORAGE.md. Компонент пока не подключён к UI.
- Локальный реальный QA launcher не выполнен: программный эмулятор без KVM не завершил boot за600s, APK в этой попытке не устанавливался. Следующая проверка — аппаратно ускоренный CI.

- Launcher QA перенесён в CI: KVM + emulator-runner по проверенному SHA; тот же adb-сценарий установки/resolve-activity/авиарежима/пустого каталога/меню/версии. Локально проверены синтаксис YAML/Python; фактический результат должен подтвердить новый CI, не считать его успешным заранее.

- Этап3b1 начат: ядро защиты по ML, четыре режима, PIN4/6, PBKDF2, persisted throttle, одноразовые permits повторной авторизации, защита от поздних результатов. Сначала тесты API26/35, реальная системная биометрия будет проверяться отдельно при UI-интеграции.

- Этап3b1: ядро защиты завершено локально:36 security-тестов,67 общий тест, lint и обе сборки прошли1m10s. Регрессии потери настроек/зарезервированного режима воспроизведены RED→GREEN. docs/SECURITY.md. К UI ядро ещё не подключено.
- CI3 успешен (31 тест/сборки): https://github.com/DomEnota-hub/VD/actions/runs/47166393083. CI4 прошёл build/tests/privacy, но native QA не запустился: раздел userdata требовал7372.8MB при6979.16MB свободных. Установка APK не выполнялась. Исправлено явным disk-size2048M; следующий CI должен проверить.

- CI5 failure на boot до установки APK: Emulator37 сам восстанавливает minimum userdata6GB; input disk-size2048M и отдельная нормализация INI/CLIoverride не изменили реальное требование7.37GB. Экспериментальные helper/tests удалены. Исправление среды: освободить ненужный предустановленный .NET SDK только на одноразовом github-hosted runner после Android build; приложение/SDK Android/Gradle/userdata не удаляются. Затем повторить native entry.

- 03.12.2026: CI12 success, CI13 build/tests/lint/debug/release/privacy success, native QA XML ParseError before onboarding interaction. HEAD fa90f82: integration in arcanum/security-ui-prep. Владелец утвердил CI v2 (docs/CI_WORKFLOW.md); полный следующий прогон должен подтвердить исправление QA и новый workflow. Не объединять этап3b2 без проверки.


## Актуальная точка 3c6 — 04.12.2026
- Ветка arcanum/security-ui-prep; проверенный код 6287b264fd6a7b8f01effc3641399ef2057a2ae8; arcanum/develop по-прежнему 8a760a611e1d0dd49f1d1738a5041853e5a5ca01. ML read-only.
- 3c1–3c3: Room2/schema migration, sequential coordinator/recovery, verified duplicate detection. CI18 151/151. Схема 2.json сохранена и сверена с артефактом.
- 3c4–3c6: MediaStore/SAF sources, Compose gallery picker/confirmation, incoming SAF/Share screen/inbox. CI23 Fast: https://github.com/DomEnota-hub/VD/actions/runs/47202770316, SHA 6287b264fd6a7b8f01effc3641399ef2057a2ae8, job 144598644274, artifact 15774021217. XML: 183 tests, 0 failures/errors/skipped, 76 import tests (44 previous +32 new). Gradle 1m34s; 148 tasks, 69 executed,79 from cache. Scope all. Lint/APK/privacy/native QA intentionally skipped. No actual provider, worker, source deletion, physical device, or visual acceptance evidence.
- CI14 native QA не принят (persistent Quickstep ANR); PIN/biometric/lifecycle проверки остаются. Entry points не подключены к Activity/manifest; destructive source delete и worker отсутствуют. Политика разрешения дубликатов не согласована. Visual подготовлен, визуальная доводка отложена.
- Следующее действие: безопасное удаление оригиналов только после verified copy + atomic Room commit + подтверждённое право/системное разрешение + проверенный итог. Не активировать до Full/реальной QA; затем wiring, worker/progress, conflict resolution, интеграционные проверки. Не повторять уже сделанное. Drive Сводка и согласования актуализируются отдельно.

## Ночное продолжение: native PIN QA перед wiring импорта
Сверены три актуальных документа и Макеты на Диске, ветка d1c35c6 и CI23 success. Локальная копия восстановлена из GitHub с проверкой blob SHA, без повторного наложения 3b2/3c1–3c6. Подготовлен реальный UI-сценарий PIN6/неверный/верный/ручная блокировка/rotation/HOME/screen-off/cold start/повторная авторизация/5 ошибок и сохранение ограничения после force-stop. Python selector tests8/8 и синтаксис проходят; это не результат Android-сценария. Full должен выполнить его на фактическом APK. В Visual PIN-сценарий не запускается; отдельная доводка по снимкам остаётся отложенной.
CI14 artifact15770425810 подтверждает android:id/alertTitle=Quickstep isn't responding, focus окна ANR com.android.launcher3; Arcanum RESUMED, crash-final пуст. Корневая причина зависания launcher не доказана, защиту не ослабляем. Для следующего сбоя добавлены all-buffer logcat, lastanr/window/meminfo. Никакие внешние delete/Activity import ingress не активированы.


## Quick wake gate — исправление 04.12.2026 (проверка ожидается)
База 697f06e27097ecad1e23c7c15eaefa2aaff695e4; ночной RED fixture восстановлен в executable test source, все три прежних случая API26/35 сохранены; добавлены отсутствие фокуса с последующим возвратом и реальный pending wake при stopped Activity (10 проверок всего, ожидаемый общий набор275). MainActivity: SCREEN_OFF устанавливает pending wake и отзывает авторизацию как прежде; SCREEN_ON/USER_PRESENT/window focus/lifecycle ON_RESUME только восстанавливают foreground readiness при pending, RESUMED, действительном focus, interactive, снятом keyguard, без ordinary departure. onStart/onResume не обходят pending/keyguard. PIN/biometric kernel, FLAG_SECURE defaults, permission departure policy, import service, file operations и native QA script не изменены. Без sleep/delay workaround. Исторический RED исходник сохранён как доказательство. Локального Android SDK в обычном чате нет; Full запущен одним маркером: сначала all unit/model/lint/APKs, privacy и затем native QA, только после успешных предыдущих шагов. Не считать исправление доказанным до отчётов, не считать остальные native cases выполненными. Внешнее удаление и UI ingress остаются выключенными. 


## CI39 failure: focus test fixture (04.12.2026)
Run 47289565162, job 144894421666, SHA 753474b8b14e2c4030eef08191ec9ae261143a8d, artifact 15819466769. XML totals 275 tests,2 failures,0 errors/skipped (273 passed). WakeGateTest 8/10: original six regressions and two pending-wake stopped checks passed; wakeWithoutWindowFocusWaitsForActualFocus on API26/35 failed in setWindowFocus line81, expected false actual true, BEFORE recovery assertions. Gradle4m27s, app test task failure; native/privacy not reached. Robolectric4.14.1 ShadowViewRootImpl delegates windowFocusChanged to Android; suspected queued main handler, fixture now drains main looper before verifying actual focus. No production/gate change, no removal or weakening of tests, no arbitrary sleep; hypothesis requires confirmation. One Full on corrected fixture, not a blind rerun. Do not mark stage1/7 accepted until regression and native quick wake pass.


## Independent file core checkpoint — source removal journal
While Full40 runs on 75d8f7163359a8957f9cb6272e2be984d1ba4a93, no gate/Activity/worker/QA changes. Read-only ML audit at 7f72377bd6c7be8d2264d8825a19350246047de5 recorded in docs/SOURCE_REMOVAL.md. Added Room3 journal/2→3 migration, conservative one-intent-per-item, immutable terminal result, unknown recovery without replay, matching committed MOVE retained row + proof, no actual file deletion or UI activation. 20 new DAO/migration test invocations planned; prior v1 migration test now chains through v3. No new CI marker (plain checkpoint); compile/tests and compiler-exported schema3 pending. Current Full40 tests older schema2, not this checkpoint. Next verify CI40 independently; after functional group run Fast/Integration and obtain schema3 from compiler, before any deletion activation require Full and provider/device QA. No ML changes, no release/signing. Duplicate resolution still requires explicit policy; trash/export work remains.


## Independent file core — prepared non-destructive duplicate resolution
A05 explicitly leaves resolution policy open. Implemented only optional KEEP_BOTH path behind explicit future foreground decision; unchanged snapshot + live authorization + shared drain mutex + actual incoming copy verification + atomic catalog/terminal queue. MOVE retains external source with distinct reason, not eligible for source removal. No UI/worker wiring, no default action, no deletion/merge/cleanup. Six new TransferCoordinatorTest scenarios API26/35, twelve invocations unverified. No new CI marker. Next independent step logical trash/restore core; approval needed for other duplicate actions before activation. 


## Independent file core — logical trash
A17 prepared: metadata-only bounded move/restore via TrashDao, preserves existing row/links, blocks unfinished import or uncertain removal, timestamp CAS, paged kind-filtered trash, Long logical counts/bytes, retention policy 7/14/30/60/90/manual(default30) and read-only expiry preview. No new schema beyond pending v3; no physical purge/auto-cleanup/Activity wiring. 16 DAO invocations +4 model tests not yet run. Limitations incl timestamp undo, actual storage accounting, clock changes and future shared mutation lock documented in docs/TRASH.md. Plain checkpoint; current Full40 tests previous SHA. Next independent step export foundation. 


## CI40 verified; independent export copy checkpoint
CI40 Full success on 75d8f7163359a8957f9cb6272e2be984d1ba4a93, run47290705711/job144898145211/artifact15819469611; https://github.com/DomEnota-hub/VD/actions/runs/47290705711 . Verified artifact XML 275/275,0 failures/errors/skipped, WakeGate10/10; lint0 errors/26 warnings; Gradle9m40s; debug/unsigned release/privacy/non-exported service PASS. Native actual API35 PIN6 onboarding and two OS permission denials, manual/wrong/correct PIN, rotation, HOME/return, screen-off/return, cold start, current-PIN reauth/cancel, throttle retained after force-stop, airplane mode all PASS (security-result.txt and permissions-result.txt). Stage1/7 accepted; stage2 automated scope accepted, real sensor/OS credential fallback/OEM recents/SAF/Share/real phone not tested. No visual or import acceptance. Full40 did NOT test newer schema3/journal/duplicates/trash/export.
Prepared copy-only export storage boundary and 14 synthetic tests. New schema3, source journal20, duplicate12, trash20, export14 =66 new expected invocations since verified275, expected total341 (subject to compile/XML). No physical deletion or UI activation. One Integration marker for accumulated functional group; actual compiler schema3.json must be fetched and committed from artifact, not invented. Next verify Integration results, correct issues, then wire import UI/runtime using verified gate and test actual full import; remaining export provider/journal/name/queue and purge tasks documented. ML unchanged; no release/signing. 


## Stage 3/7 initial SAF wiring / CI44 retry
CI44 attempt1 failure confirmed from artifact 15821595713, ExportCopyTest XML: HTTP429 for org.robolectric:android-all-instrumented:15-robolectric-12650502-i7.jar; storage68/68 failed before test body, build1m6s. Exactly one failed-job rerun of run47293714585 accepted by GitHub; same immutable SHA b805de4afe05d8b6a34422b6c65c735fffe96511. No test or dependency weakened. Attempt2 pending; new code below not covered by it.
First increment: requestId-based stable batch/item IDs, transactional enqueueOnce checks same immutable selection/mode and preserves progressed state; no implicit retry. MainActivity registers StartActivityForResult, opaque successful SAF result in memory-only ImportInbox, existing IncomingImportScreen only after gate/foreground, actual library Add FAB opens SAF (intermediate direct entry; gallery/files chooser later), explicit confirmation enqueues then consumes inbox, obtains batch-bound nonce via SecurityViewModel and calls ContextCompat.startForegroundService. Normal external Activity lock preserved, no special departure bypass. Failure retains durable queue, generic text not completion. Two new source tests API26/35 (4 runs); actual Activity/provider/rotation/foreground lifecycle tests still needed, no new CI marker pending attempt2. Gallery/Share/manifest filters/progress/regrant/manual resume/grant cleanup remain; next implement durable queue list & explicit resume before full import acceptance. No source delete/ML changes. Real phone, visual and migration3 compiler schema pending.


## Stage 3 — import entry points and queue draft for Codex
CI44 attempt2 success immutable b805de4: XML artifact15823085218 verified341/341 (app142 database71 model8 security52 storage68), no failures/errors/skipped, build10m28s, lint/debug success. Compiler schema3 hash 3ac05783383587440f0c0cb3683f6de1 present in artifact, must commit exact exported 3.json (not fabricated). New post-CI44 changes unverified. Added source chooser FAB, GalleryPicker wiring, permission request/selection reset, Share SEND/SEND_MULTIPLE filter and cold/warm opaque inbox; no implicit grant of authorization. Queue compact card, last30 batch list, selected batch summary + bounded 50-item pages, current byte progress, pause/resume and item retry with batch scope, no automatic recovery or source deletion. Explicit resume checks active run; FGS delivery race and regrant/identity still need tests/design. Gallery selection clears on ordinary departure/lock (permission dialog may require reopening after actual stop); no saved metadata. Share rotation/process-death/grant lifetime and external intent boundary require Full. Four additional database test invocations. No new CI marker by owner's request: Codex must compile/test and fix all post-b805 changes; no parallel writer. Remaining durable history pagination, true regrant with source identity, duplicate action UI, cancellation semantics, performance/visual/provider tests and destructive gates. No ML/signing changes.


## Stage 3 → first library browser draft
Added Room PagingSource with bound LibraryQuery, active/favorite/continue/trash scopes, kind filters, newest/oldest/title/size sorts, basic literal search title/original/description/category/tag. Unicode Russian normalization, advanced people/collection/marker search, true continue95%, indexes/performance and saved state remain open. Compose browser grid1–4 with placeholder icons, preliminary info dialog, favorite/logical trash/restore, one-session undo; no actual file viewer, thumbnail decode, export or permanent removal. Catalog existing count preserved; authorized-only mount. 3 DAO tests ×2 APIs (6 invocations). New code is a draft not yet compiled. Before activation review raw query/paging, test gate/rotation/same-timestamp undo and replace with operation generation if needed. No CI marker per handoff plan; CI44 only older b805de4. 


## Stage 3 — history pagination, regrant, explicit keep both
Persisted compiler schema3.json exact Git blob b4d96d908fbf166168fada75685acefda622d27a matches CI44 attempt2 artifact bytes/hash. Added keyset queue history pages (30, no inaccessible older batches), explicit duplicate KEEP_BOTH confirmation (verified incoming bytes, no external delete), memory-only exact-URI regrant for SOURCE_PERMISSION/UNAVAILABLE via separate picker and gate, exact single selection and metadata match, durable grant verification through DocumentSources, no URI replacement, no auto-retry or state change. Cannot prove unchanged external bytes merely from metadata; stable staging independently compares existing prefix; different URI intentionally rejected. Actual provider/SAF/Share grant lifetime, user intent/lifecycle/rotation and foreground race tests remain for Codex. Six more planned test invocations. No CI marker, no real deletion. 


## Codex handoff
Owner requested maximize implementation now, delegate compilation/debugging/native QA. Functional checkpoint 72019eb9c23c3831ad51134976e983cd9a7ebbc3, no local SDK/new CI for post-CI44 code. Schema artifact exact verified, handoff docs/CODEX_HANDOFF.md. Final small browser correction preserves approved grid2/3/4 and empty library string; no list-mode claim. Expected total361, actual only341 verified at b805de4. No destructive operation or new release enabled. Stop branch writes before Codex resumes. 

## 1.1.9 / 32 — source links, player and import refinement
- New rules accept a literal address without scheme or identifier template; bare two-label domain gets www, slash inserted once, match conditions optional. Legacy token rules remain readable. Saving text is separate from safe explicit HTTP(S) opening.
- Draft keeps inactive numeric bounds, unfinished input and exclusions; one editor state, restore authorized route from durable draft after restart. Existing assigned links and DB schema unchanged.
- Horizontal gesture seek zone lower 70% in inline and fullscreen player, one direction classifier for horizontal and vertical drags; paging and native controls retained. Physical edge gestures still governed by Android. Real-device gesture acceptance required.
- Import source field precedes duplicates/assignments. Collection entry offers ordinary collection or cycle with numbering; selecting one replaces the other. Existing person/tag constraints preserved; no new category assignment schema.
- Target CI source-links (Build + affected Core + App); no full qualification. Versioned Drive release backup required, see docs/RELEASE_BACKUP.md.

## 1.1.10 / 33 — device maintenance
- Import-only system-dialog handoff: a live authenticated session can resume once after the matching result within five minutes; foreground catalog operations blocked while away, no authentication granted by a result, screen-off/manual lock/ordinary background/foreign launch revoke the exception. Android does not expose a reliable signal for HOME while a separate picker owns the foreground; bounded handoff and matching result limit the exception. Real-device lifecycle/permission acceptance required.
- One dialog measurement owner (Compose), no repeated Window.setLayout from recomposition. Single color statistics block throughout transfer; retain warnings and integrity/deletion stages. No change to source deletion proofs.
- Video frame retrieval: keep owned input open, try scaled exact, bounded full exact, scaled sync, bounded full sync; never allocate full 4K frame. Existing cover remains unchanged on failed decode; retry main and missing sample frames. Sync fallback may show nearest keyframe rather than exact requested time. Power saver still defers new preview transcoding, recorded as warning rather than decoder error; cached previews usable.
- Diagnostic schema 3: build version/code/SHA per event, legacy unknown, version transitions, filter, timestamped export names. Existing two-file bounded rotation unchanged; export includes all retained events. Numeric import failure reason codes (1 low space, 2 staging conflict, 3 access, 4 source unavailable, 5 copy/verify, 6 state, 7 private copy unverified, 8 committed verification). No titles, URLs, actor/tag names, URIs or provider messages.
- Organization: Без актёров, photo/video only, excludes trash and direct/marker/collection person links. No database migration.
- Target CI maintenance-110: Build + affected Core + App. App isolated 3 GiB JVM, no full suite. Real-device regression and signing pending.

- CI314 (49101797346, d87e7ee2e9764cdd92b129381142034ce720233e): plan, SDK, App passed; Core security task passed, database 62/64 passed. Both failures are the same test fixture attempting to attach a person to a PLAIN collection, prohibited by the existing DAO; use a SERIES with a video member instead. Production sources unchanged. Build failed on Maven Central HTTP 429 before release compilation. Retry only SmartCollectionsTest and release Build (including release lint); carry forward the successful App and unaffected Core checks from CI314. Device acceptance remains pending.
