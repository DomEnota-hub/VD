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
