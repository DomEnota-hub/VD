# Исправление собственного permission departure:247 локально

Полный локальный testDebugUnitTest+core:model:test+lintDebug+assembleDebug+assembleRelease: BUILD SUCCESSFUL3m23s,482 задачи (28 выполнены/454 up-to-date).247/247,0 failures/errors/skipped. Lint0 ошибок/22 предупреждения; actual unsigned release/private dataSync/no INTERNET/backup/package проверка passed. Python22/22 и syntax warnings-as-errors PASS. Debug временно подписан стандартным test сертификатом, release без подписи. Service/activity-ingress UI всё ещё не подключены.

Full33 attempt2 реально показал userLeaving=true для собственного GrantPermissionsActivity и ложный lock после двух отказов. MainActivity теперь ожидает только один hint непосредственно перед фактическим RequestMultiplePermissions launch. Он потребляется один раз; очищается на callback/resume/stop/ошибке/пустом запросе. Обычный HOME, onStop, screen-off/manual gate сохранены. Политика screenshot/recents не менялась, никакого blanket-ignore пока permissionInFlight.

Регрессия собственного hint API26/35 сначала RED (после корректировки host AndroidX signature permission fixture), затем GREEN. Отдельный MainActivityPermissionGateTest создаёт настоящий unfinished SetupStore через acceptWelcome/protectionConfigured;4 case own-hint/no-hint + следующий обычный HOME. Не меняет prefs завершённого live store, как первая нестабильная фикстура. Все старые5 MainActivityGate и6 default ApplicationSession также проходят;15 targeted, затем общий247. Native устройство это не заменяет.

В native QA добавлена отдельная реальная OS boundary проверка: shell start-foreground-service обязан получить именно not-exported, а не просто отказ недействительного nonce. stdout+stderr/exit сохраняются; действительный permit/файлы не вводятся. Подготовлено, ещё не выполнено. Форма отказа сверена с Android15 AOSP ActivityManagerShellCommand/ActiveServices. Новый Full один раз на проверенной группе service+gate. Не считать прежние failed runs успешными.

---

# Service не является разблокировкой UI

ImportService получает только one-use batch run permit, non-exported и non-sticky. После consumption продолжает подтверждённую операцию при закрытом UI по A18; новый start выдаётся через foreground VM gate. Host actual-bytes test с настоящим PIN оставляет UI locked. Closure/timeout отзывает execution registry до позднего provider response; private source не удаляется. Runtime memory-bound, notification SECRET/no names/URI, release merged manifest проверяет закрытую service поверхность. Настоящая OS/permission/lifecycle приёмка service ещё открыта, Activity UI start не подключён.

Full33 attempt2 выявил ложный lock на собственном permission dialog (userLeaving=true), после двух реальных отказов. Исправление ожидается; не считать native gate принятым.

---

# Промежуточная проверка process-local разрешения импорта

ImportRunPermits: nonce одноразовый, связан с batchId, только память процесса, срок доставки60s по elapsedRealtime, не срок самой длительной операции. До32 ожидающих доставок, истёкшие удаляются; cancel выбранной партии, clear, remove-before-scope/time validation. Неправильная batch/истечение/откат clock не оставляют replay. Потеря процесса требует новой авторизации. Уже подтверждённый запуск может доставиться после ухода UI в фон; новый nonce закрытому UI не выдаётся.

SecurityViewModel.authorizeImport допускает выдачу только foreground/CATALOG/!busy/ChangeStage.CLOSED, затем проверку самого issuer. Реальный default controller/AccessManager/PIN доказывает отказ до PIN, в фоне даже при активной grace, во время смены защиты и после ручной блокировки. Потребление nonce не открывает UI.

Локально14/14 (8 pure permit +6 ApplicationSecuritySession API26/35),0 failures/errors/skipped; app assembleDebug green56s. Сначала missing API compile RED, затем GREEN. Это не новый полный236 прогон и не устройство. Application singleton/Service/UI ещё не подключены; helper сохранён промежуточно в рамках background-import плана. Full33 наe5483a1 отдельно проверяет прежнюю226 группу/gate. Без нового CI marker на этом промежуточном шаге; skipped не успех.

---

# Быстрый HOME: подтверждённый lifecycle gap

Full29 (a9eada1, run47222365498) действительно установил/запустил APK и обнаружил открытый каталог после HOME/быстрого возврата: Android pause/resume без onStop. Это дефект gate приложения, не доказанная ошибка Quickstep. Исправлен onUserLeaveHint с общей идемпотентной обработкой ухода, privacy и существующего таймера; onStop остаётся страховкой и сохраняет rotation guard. Обычный onPause сам по себе не закрывает собственные системные диалоги.

MainActivityGateTest5/5: новая userLeaveHint/no-stop регрессия RED→GREEN, no-hint pause остаётся разрешённой, rotation сохраняет VM, прежние PIN/фон/cold Activity проходят. Настоящий OS permission denial при PIN onboarding добавлен в Full script, но ещё требует API35 результата. В Full29 screen-off/cold/throttle после HOME failure не исполнялись. Физический сенсор/credential fallback/recents OEM не проверены.

---

# Дополнение: единый process-local сеанс

## Общий app-session перед внешним импортом (послеf9317b0)
- ApplicationSecuritySessionTest:4 регрессии API26/35 сначала упали — независимый unlocked двух default-контроллеров и сохранённый доступ после отмены таймера при уничтожении owner. После lazy общего AccessManager/SetupStore в Application и invalidateSession в onCleared проходят4/4; MainActivityGateTest3 также проходит, rotation не блокирует сохранённый VM.
- MainActivity singleTask: один Activity/таймер для будущих внешних входов. Intent filters/launchers ещё не подключены. Room по-прежнему не открывается до gate.
- Общий локальный набор204/204,0 failures/errors/skipped; lint0 ошибок, обе сборки BUILD SUCCESSFUL3m12s (482 задачи:41 выполнена,441 up-to-date). Проверка фактического unsigned release: no INTERNET/backup, правильный ID, подписи нет.
- CI27 Full на2a2e870: https://github.com/DomEnota-hub/VD/actions/runs/47218215875 — build/tests/lint/APK/privacy success, Gradle15m19s; XML192/192 подтверждены изartifact15782885685. Emulator boot завершён, но Python QA не был запущен: emulator-runner выполняет строки script по отдельности, строка if ... then дала expecting fi. APK в эмуляторе этим run не установлен, native gate не проверен.
- Исправление runner: одна команда python3 tools/ci_native_qa.py; Full/Visual argv собираются без shell splitting.13 Python-проверок пройдены, синтаксис проверен. В native навигации восстановление верхней позиции drawer перед поиском: сам drawer сохраняет scroll, движение только вниз не находит верхнюю медиатеку после Settings/About. Реальный сценарий должен подтвердить следующий Full.
- Доступный артефакт2a2e870: https://github.com/DomEnota-hub/VD/actions/runs/47218215875/artifacts/15782885685 . Debug19,149,619B SHA256 a548f036d386a2989f756f23f75840afbcadde00d10731e99e9c80d89cd477e7; unsigned release13,476,488B SHA256 83d70546d09595a826cb7a5e83f8bb84783bd4ed31daca4cd632fe02f43126e0. Это предыдущий код2a2e870, не новая группа shared-session.
- Нет подтверждения физической биометрии/system fallback/OEM/privacy и provider/нагрузки. Source delete/неоднозначные дубликаты не включать. Визуальная приёмка отложена.

---

# Ядро защиты — контрольная точка 3b1

Источник PIN/соли/ограничения попыток: ML PrivateAccessManager, commit7f72377bd6c7be8d2264d8825a19350246047de5. ML не изменён. Новые UI/системная биометрия пока не подключены к приложению.

## Реализовано и проверено
- Четыре режима NONE/PIN/BIOMETRIC/BIOMETRIC_PIN и отдельное UNCONFIGURED. Комбинация означает альтернативные входы.
- PIN4/6 ASCII-цифр и повторное подтверждение при установке. PBKDF2WithHmacSHA256,210000 итераций, соль32B, результат256bit; constant-time comparison. Проверочный результат сверяется независимым JCE-эталоном в тесте.
- Исходный PIN не записывается в preferences, логи или источники. Тестовые значения в test-классе синтетические и не являются паролями/мастер-кодами приложения.
- Попытка записывается commit до хэширования. После5 ошибок минимум30s блокировки ввода, последующее увеличение; состояние сохраняется при пересоздании менеджера.
- Сессия только в памяти. Lock/configuration меняют ревизию и отзывают прежние разрешения и биометрические challenges; поздний результат PIN/биометрии не отменяет блокировку.
- Для смены защиты нужен новый одноразовый ConfigurationPermit после текущего PIN/системной биометрии либо явной первоначальной настройки. Permit истекает за60s и не переносится между процессами.
- Утерянные preferences после успешной конфигурации не считаются новым приложением: приватный fsync-маркер удерживает состояние закрытым. Неизвестные/зарезервированные сохранённые режимы не включают NONE и не открывают настройку. Нет автоматического удаления данных или мастер-пароля.
- Ошибка надёжного сохранения настроек закрывает сессию; требуется устранить ошибку/перезапуск, исходники медиа не трогаются.

## Доказательства
36 тестов (18 сценариев на API26/35 в Robolectric), включая реальный PBKDF2, приватные preferences, повторный менеджер, одноразовую/истёкшую авторизацию, ограничение попыток, отменённые/поздние callbacks и детерминированные гонки с Lock.
Регрессии потери preferences и сохранённого UNCONFIGURED сначала упали на обоих API, затем прошли после исправления.
Весь проект67 тестов,0 failures/errors; test/lint/assembleDebug/assembleRelease — BUILD SUCCESSFUL1m10s. Security lint0 errors/1 предупреждение о более новой версии Biometric.

## Граница проверки
BiometricManager проверяет доступность BIOMETRIC_STRONG в реальной реализации, но тесты политики используют контролируемую доступность и явное моделирование успешного системного callback. Это НЕ тест сенсора или BiometricPrompt. UI обязан вызывать completeBiometricAuthentication только из onAuthenticationSucceeded.
Нужны gate перед каталогом/share, трёхшаговая настройка, реальный BiometricPrompt, автоблокировка по жизненному циклу/экрану, настройки поверхностей и их повторная авторизация.
PIN не шифрует медиа. Доступ root/компрометация ОС вне защиты v1. Проверки физических устройств, изменения системного времени, системных поверхностей и телефонной перезагрузки не проведены; блокировка попыток пока использует сохраняемый wall-clock deadline.
При повреждении данных защиты доступ остаётся закрытым; файлы не удаляются. Автоматическое восстановление забытых/утраченных данных защиты не добавлено.

## Совместимость
Biometric1.1.0 выбран для текущего compileSdk35/существующего FragmentActivity API;1.4.0 вышел02.12.2026 и имеет более новую SDK-базу. Не обновлять только из-за lint без отдельной проверки совместимости. При UI-интеграции использовать согласованную версию в прямых зависимостях и проверить реальный системный prompt.
