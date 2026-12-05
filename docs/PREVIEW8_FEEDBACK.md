# Preview.8 — обратная связь с физического устройства

Версия 0.1.0-preview.8, versionCode 9, SHA d5949dcb41cef4b20133ba95befc0490259db351, CI153: Build/Lint/Core/App PASS, UI 42/43. Частная ручная приёмка, не финальный релиз.

## Результаты ручной проверки
- 05.12.2026: владелец подтвердил работу экранной PIN-клавиатуры с 4 и 6 цифрами. Не считать этим доказанными остальные сценарии авторизации или причиной сбоя Robolectric.

## Утверждённые замечания следующего пакета

### UI-REV-052 — иконка смены способа доступа
- Экран: Настройки → Безопасность → «Изменить способ доступа».
- Наблюдение: карандаш ассоциируется с редактированием текста, не с настройкой защиты.
- Решение владельца: заменить карандаш на щит с шестерёнкой по согласованному интерактивному макету; золотой акцент #FFC000, контур щита, малая шестерёнка в правой нижней части. Сохранить размеры, выравнивание, текст и вторичную визуальную иерархию действия.
- Критерий: иконка читается при штатном размере и контрасте, не перекрывает текст, нажатие вызывает прежний сценарий смены доступа. Не менять логику авторизации.
- Статус: утверждено, ожидает реализации единым пакетом.
- Правило работы: визуальные варианты согласовывать через интерактивные макеты, не через генератор изображений. Не запускать отдельные сборки на каждую правку.

### UI-REV-053 — MOVE: неподдерживаемый источник, повторяющийся диалог завершения
- Статус: воспроизведено на физическом устройстве, ожидает диагностики и исправления; не косметика.
- Preview.8 code9, installed SHA d5949dcb41cef4b20133ba95befc0490259db351, SDK36, 05.12.2026.
- Доказательства: четыре скриншота импорта и экспорт диагностики JSON/MD. Один видеофайл 396528178 байт; COPY_VERIFIED 1943 ms; RUN_FINISHED; 4 MOVE_PREPARING, без MOVE_RESULT, MOVE_CANDIDATES или MOVE_PREPARED. UI: перемещено 0, исходники сохранены 1; диалог «Провайдер или версия Android не поддерживают безопасный маршрут. Оригинал сохранён». Реальное удаление не подтверждено; сохранность исходника заявлена UI, не независимо проверена.
- Код MainActivity.confirmMove на установленном SHA: сообщение соответствует ветке else после допуска authority media (SDK>=30) и com.android.externalstorage.documents. SDK36 удовлетворяет порогу; конкретный authority и способ входа неизвестны из журнала. POLICY_SKIP относится к политике дубликатов, не к пропуску удаления.
- Владелец подтвердил вход через «Из файлов», ACTION_OPEN_DOCUMENT (SAF). Исходный provider authority всё ещё неизвестен. В ImportIngress.persistConfirmedMoveWrites и MovePreflight действует ограничение на com.android.externalstorage.documents; чтение через DocumentSources допускает другие content URI. Проверить выбор из «Видео/Недавние/Загрузки» против прямого выбора из папки внутреннего накопителя; зафиксировать route classification и безопасное сопоставление с поддерживаемым оригиналом. Не принимать имя/размер за идентичность; не удалять по догадке, не расширять whitelist без доказательства безопасного маршрута. Сохранить хеш-проверки, права, повторную авторизацию и durable removal outcome.
- Дополнение владельца: файл выбран через «Загрузки» системного файлового пикера, не через «Видео». DownloadsProvider является вероятной, но не подтверждённой гипотезой (выбор корня «Загрузки» и физической папки Download может возвращать разные URI). Требование: исследовать поддержку стандартного Android DownloadsProvider для MOVE с точной идентичностью и разрешениями; не требовать от пользователя обходного маршрута как постоянного решения.
- Предлагаемое улучшение: согласовать предсказуемый UI для неподдерживаемого MOVE (объяснить до копирования, COPY/повторный выбор с поддерживаемым доступом; не предлагать бесконечный повтор неподдерживаемого завершения). Добавить структурированное событие отказа с категорией провайдера/маршрута без имени, пути, URI или секретов. Макет и конкретный маршрут ещё не утверждены.

#### Расширение цели UI-REV-053 — универсальные источники импорта и MOVE (решение владельца)
- Цель: максимально широкая поддержка доступных Android источников, а не исправление только DownloadsProvider. Включить системные SAF DocumentsProvider (внутреннее хранилище, Downloads, Media Documents, SD, USB), MediaStore, сторонние файловые менеджеры, Share, облачные/виртуальные источники в пределах доступных приложению прав и поддерживаемых форматов. Сохранить офлайн-модель приложения (не добавлять собственный сетевой доступ).
- Архитектура: централизованная классификация возможностей URI/провайдера; отдельно чтение/COPY, точный долговременный доступ, проверяемая идентичность/ревизия, возможность удаления, системное подтверждение и проверяемый результат. Не считать наличие read-grant, название, размер, FLAG_SUPPORTS_DELETE или один хеш достаточными для разрешения удаления. Не расширять destructive allowlist механически: добавлять проверенные маршруты с fail-closed для неподдерживаемых или неоднозначных случаев.
- UX: все читаемые поддерживаемые материалы доступны для COPY; MOVE при наличии безопасного маршрута, иначе до начала операции ясно показать ограничение и предложить COPY или получение точного доступа. Для смешанных пакетов показывать результат по каждому файлу и не выдавать сохранённые оригиналы за перемещённые. Не удалять облачный оригинал без явного информированного согласия о возможных последствиях синхронизации.
- Сохранить прежние authentication gates, проверку частной копии и исходника, точную идентичность, durable journal/outcome, устойчивость к отмене/прерыванию/изменению исходника, отсутствие несанкционированного удаления. Не запрашивать MANAGE_EXTERNAL_STORAGE как универсальный обход.
- QA: матрица источников × COPY/MOVE × права/отказ/изменение исходника/прерывание; Android API26/30/35/36 по применимости, реальные испытания на одноразовых файлах, отдельное подтверждение SD/USB/облачных провайдеров при доступности. Категории отказа в диагностике без личных URI/путей.
- Статус: цель утверждена владельцем, проектирование и реализация в следующем пакете. Конкретные возможности каждого провайдера требуют исследования; универсальность не означает возможность удаления из любого источника.

### UI-REV-054 — окончательное удаление из корзины после незавершённого MOVE
- Владелец воспроизвёл невозможность удалить импортированное видео из корзины, preview.8 code9, SDK36. Новый диагностический отчёт не содержит событий PURGE; по нему нельзя подтвердить конкретное исключение.
- Вероятная связь с UI-REV-053: ImportDao.nextMoveConfirmation требует active media и SOURCE_RETAINED/SOURCE_DELETE_NOT_ENABLED; TrashDao.markTrashed допускает SOURCE_RETAINED, а PrivateRemovalDao.unfinishedImport допускает SOURCE_RETAINED только с terminal codes DUPLICATE_KEEP_BOTH_SOURCE_RETAINED / MOVE_SOURCE_SKIPPED. Таким образом незавершённый MOVE может попасть в корзину, но не пройти preparePurge. При нажатии удаления нужно отдельно проверить actual UI route BulkActions.purgeSelection и single purge. Не считать гипотезу подтверждённым состоянием базы владельца.
- Цель: явное разрешение конфликта (оставить внешний оригинал, отменить pending MOVE, затем разрешить удаление именно частной копии) атомарно и с повторной проверкой состояния; неизвестный/выполняющийся внешний delete, export, изменение файла и чужое владение остаются блокирующими. Не ослаблять проверку хеша, авторизации, durable journal и завершения удаления. Не удалять внешний оригинал из корзины Арканума.
- Добавить структурированную диагностику PURGE started/blocked/completed/failed с безопасными reason codes, точные пользовательские сообщения вместо скрытого исключения; тесты для COPY, завершённого MOVE, незавершённого MOVE с сохранённым оригиналом, неизвестного исхода удаления, прерывания и множественного выбора.
- Статус: функциональный дефект, высокий приоритет, ожидает исправления.

### UI-REV-055 — постоянная нижняя панель корзины
- Утверждённое владельцем требование: «Восстановить» и «Удалить навсегда» сразу отображаются внизу экрана корзины; не требуется открывать верхнее меню для их вызова.
- Предлагаемое поведение макета: до выбора элементов действия видимы, но неактивны; выбор касанием/обычным режимом выбора активирует их, верхние select-all/range и прочие вспомогательные действия сохраняются. Панель не перекрывает контент и системную навигацию. Удаление красное, восстановление нейтральное; окончательное удаление с прежним явным подтверждением. Не выполнять удаление всех файлов при пустом выборе.
- Статус: размещение утверждено, детали взаимодействия показаны для согласования; реализовать в общем пакете. Не запускать отдельный CI.

### UI-REV-056 — аварийное завершение при открытии видео
- Native Preview.8 code9, installed SHA d5949dcb41cef4b20133ba95befc0490259db351, SDK36, 05.12.2026 около 21:37. Владелец сообщает о падении при попытках открыть видео. Скриншоты MIUI bugreport: java.lang.IllegalStateException: LayoutNode should be attached to an owner; LayoutNodeKt.requireOwner → MeasurePassDelegate.remeasure/measure → BoxMeasurePolicy.measure → InnerNodeCoordinator/FillNode/LayoutModifierNodeCoordinator → snapshot/measure stack. Полный stack trace и конкретная строка приложения отсутствуют.
- Классификация: блокирующий функциональный дефект воспроизведён на устройстве; точная первопричина не установлена. Не приписывать ошибку кодеку, формату или конкретному Compose bug без доказательств.
- Исследовать реальный маршрут LibraryBrowser → ArcanumMediaViewer → Dialog/HorizontalPager → LocalVideoPlayer/AndroidView(PlayerView), смену ключей и состава pager, callbacks во время measure/dispose, отложенную верификацию файла, lifecycle, insets/orientation и освобождение player. Сопоставить с ML donor, не изменяя ML. Добавить безопасные события фаз mount/unmount/player attach/release/crash, без содержимого, имён или путей.
- Критерии: реальное открытие и воспроизведение нескольких поддерживаемых MP4, пауза/seek/повторное открытие, переходы фото↔видео, поворот/полноэкранный режим, закрытие/блокировка во время подготовки, отсутствие crash и утечки player/session. Обязательная native проверка API36; host layout test не заменяет проверку полного маршрута.

### UI-REV-057 — нижняя панель просмотрщика фото не отображается
- Native Preview.8, скриншот около 21:37: фото открыто на полный экран, дата/время/назад/поворот видимы, нижний ряд действий отсутствует. Повтор прежнего замечания ML parity (025–029), не считать закрытым.
- Код на установленном SHA: ViewerActionOverlay при visible=true строит верхний Box и для фото всегда нижний Box с GalleryV10Bottom, bottom safeDrawing insets. Причина отсутствия на устройстве не доказана. Проверить реальные границы viewport/Dialog и нижнего overlay, z-order/insets/constraints/alpha, а также route и состояние chrome. Не лечить добавлением дублирующих панелей.
- ViewerOverlayLayoutTest на SDK35 проверяет только искусственный Box с видео chrome/overlay (portrait/landscape), а не реальный Dialog/пейджер/фото. Добавить проверки фактического маршрута для фото с видимыми и кликабельными share/теги/избранное/корзина/ещё, bounds внутри видимого окна, жесты/скрытие и восстановление chrome, системную навигацию и ориентацию. Native acceptance обязателен.
- Восстановить точный ранее согласованный ML layout и glyphs, без ненужных дополнительных действий. Изменения визуального дизайна сверх утверждённого образца согласовать интерактивным макетом.
- Статус: воспроизведено, требует исправления; высокий приоритет.

### UI-REV-058 — центрирование пустого состояния медиатеки
- Владелец: блок «Нет материалов» с иконкой должен находиться по центру, а не сразу под верхними фильтрами.
- Native screenshot Preview.8 после переустановки, пустая медиатека ожидаема (не считать потерей данных при обновлении).
- LibraryBrowser использует ArcanumEmptyState без заполнения оставшейся высоты; сам компонент Column.fillMaxWidth с вертикальным padding. Центрировать блок по обеим осям в доступной области контента, не перемещая toolbar, tabs, filters и FAB. Не менять глобально компонент без проверки scroll/compact usages; применить тот же принцип к аналогичным полноэкранным пустым спискам при подходящей геометрии.
- Статус: утверждено, ожидает реализации.

### UI-REV-059 — системная кнопка Back возвращает в медиатеку
- Владелец: из открытого раздела системная кнопка «Назад» должна возвращать на главный экран Arcanum, а не на launcher.
- ArcanumRoot на installed SHA хранит Destination в rememberSaveable; имеется BackHandler(importExpanded), но общего возврата non-LIBRARY → LIBRARY нет. Существующие вложенные BackHandler (settings subpage, catalog group, selection) сохранить.
- Приоритет: dialog/viewer/selection/drawer/expanded menu и локальная вложенная навигация сначала закрываются по своим правилам; из корня любого другого раздела переход в LIBRARY («Материалы»), без выхода из Activity. Только с корневого экрана медиатеки сохраняется штатный Android Back; не обходить security gate при возврате/возобновлении.
- QA: системный Back/gesture для всех Destination, вложенных экранов, коллекций, поиска/выбора, drawer, импортных/экспортных поверхностей, viewer, блокировки. Проверить на физическом устройстве.
- Статус: утверждено владельцем, ожидает реализации.

## 05.12.2026 — приоритет реального устройства
Владелец утвердил временный workflow device-first: до исправления функциональных замечаний 052–059 — только [ci build], подпись и частная проверка на телефоне. Все автоматические тесты отложены до финальной приёмки, не удалены и не считаются пройденными. Защита и проверки внутри приложения не меняются. См. docs/CI_WORKFLOW.md (верхний актуальный раздел).

### UI-REV-060 — оформление пункта «Импорт»
- ArcanumRoot.kt:119–124 uses default NavigationDrawerItem text/icon colors, unlike lines 145–149 for other destinations. Same explicit unselected foreground, selected accent, container and row geometry as other entries. No active/disabled implication when queue navigation is available.
- Статус: замечание принято.

### UI-REV-061 — чёрный квадрат вокруг логотипа
- Native screenshot: visible square black background in drawer. ArcanumRoot.kt:98 uses drawable-nodpi/arcanum_logo.png directly; AboutScreen.kt:51 uses same resource. Inspect actual alpha and artwork before choosing clean transparent/circular presentation, preserve original Arcanum emblem, verify on both themes and across all in-app placements. Do not replace launcher identity arbitrarily.
- Статус: замечание принято; визуальный вариант ещё согласовать.

### UI-REV-062 — единая система обратной связи после действий
- Владелец категорически отклонил модальные окна результата наподобие «Диагностика / Отчёт сохранён / Закрыть». Статический аудит всех 88 app main Kotlin files на SHA 60afbc48c2b668a6da6880cc18ca20d715e5ac01: searched dialogs, result/error messages, Toast, notifications and layout sizing. See docs/PREVIEW8_UI_AUDIT.md for concrete inventory. No native validation claimed.
- Предложение: компактный неблокирующий in-app snackbar/banner для кратких результатов, icon + short message, optional relevant action (undo/retry), no mandatory dismiss; inline errors near fields and persistent partial results in queue/journal. Do not replace input, irreversible confirmations, permission requests, or necessary user decisions with disappearing notices. Preserve Android foreground-service notifications and security/privacy boundaries. Final visual treatment to agree via interactive mockup.
- Статус: отказ от модальных result-only windows утверждён; конкретный дизайн уведомлений предложен.

### UI-REV-063 — компактные формы и аудит пустых пространств
- Native tag editor: fixed AssignmentDialog height min(maxHeight,560dp) and body weight(1f), despite only two input fields. Separate content-sized simple forms (create/edit tag, small editors and confirmations) from stable-height assignment/search windows where fixed header/footer and no reflow remain required. Audit all dialog/sheet/fullscreen usages, unnecessary min/fixed height, spacers, weighted blank body, keyboard/rotation, long content scroll and insets. Keep legitimate viewport-sized viewers/pickers; no blanket replacement.
- Статус: замечание принято.

### UI-REV-064 — убрать псевдонимы из редактора тегов
- CatalogDirectoryScreen.kt:285 shows aliases for TAG and PERSON. Tag UI: one field «Название», no aliases. Person: retain aliases. Preserve any pre-existing stored tag aliases and search/merge semantics until explicitly decided otherwise; do not silently delete aliases when saving tag after hiding field. Align create/edit and other tag creation routes; no migration/data deletion just for UI simplification.
- Статус: замечание принято.
