# Проверки — фундамент этапа 2, 03.12.2026

## Выполнено автоматически
Команда: `JAVA_HOME=<Temurin17> ANDROID_HOME=<SDK> python3 tools/gradle_local.py :core:model:test testDebugUnitTest lintDebug assembleDebug assembleRelease --no-daemon --console=plain`.
Результат: BUILD SUCCESSFUL, 292 задачи, 2m36s. 9 тестов, 0 failures/errors:
- CatalogRulesTest: 4 — е/ё/регистр/пробелы, Long >4GiB/неизвестный размер, границы меток, запрет удаления до каталога.
- CatalogDatabaseTest (Robolectric API35): 3 — удаление категории сохраняет материал, trash/restore сохраняет связи и прогресс, повторная связь не дублируется.
- MainActivityTest (Robolectric API35): 2 — launcher Activity создаёт secure window и не требует INTERNET; русские счётчики независимо от системного языка.

Схема Room1 экспортирована, разрушительные миграции не включены. Проверка реального merged release APK `tools/check_release.py`: нет INTERNET, allowBackup=false, release ID com.domenota.arcanum, APK не подписан.

## Артефакты и типы
- `app/build/outputs/apk/debug/app-debug.apk`: стандартная тестовая debug-подпись, package com.domenota.arcanum.debug, версия0.1.0-test. SHA256 b038619bdaad4479dda340db1c198a4ff5e3a3b345d358406f1707b4ed87ab25.
- `app/build/outputs/apk/release/app-release-unsigned.apk`: без подписи, package com.domenota.arcanum, версия0.1.0. SHA256 9be5d0b1c865610a207748ea54c786930991125cec5623c4ffa5b35f5a584809.
Это ранний фундамент, не готовое приложение для личных данных. Импорт/просмотрщики/полные разделы ещё не реализованы. Итоговый релиз не публиковался. Ключ и пароли не использованы.

## Замечания
Lint app: 0 errors, 3 warnings — закреплённый старый Compose BOM, избыточный -v26 qualifier при min26, отсутствующая monochrome-версия иконки. Утверждённый PNG не изменён; добавлена adaptive-оболочка. Monochrome остаётся открытой деталью до подготовки финальной иконки.
Kapt предупреждает о fallback language1.9 и неиспользованных processor options при test-compilation. Сборку и тесты не блокирует.
Нативная libandroidx.graphics.path.so упакована без stripping; совместимость страниц16KiB и работа на реальном устройстве пока отдельно не проверены.

## Ещё не проверено
Реальный launcher/навигация в эмуляторе сейчас проверяются отдельным QA. Физическое устройство, импорт/экспорт, восстановление после сбоя, PIN/биометрия, медиапросмотр, миграции между версиями, обновление с сохранением пользовательских файлов, 100–500+GiB / 50000+ / >4GiB на Android не проверены.
Полные критерии FR-01…FR-20 не закрыты. Наличие схемы, экрана или helper-функции не означает готовность функции.

## CI запуск1
https://github.com/DomEnota-hub/VD/actions/runs/47162263631 — failure на установке SDK: sdkmanager отсутствует на runner26.04; build/tests не выполнялись. Артефакт этого запуска содержит только схему, не APK. Workflow исправлен на явную установку SDK и закреплённый ubuntu24.04; результат следующего запуска проверить отдельно.

## CI запуск2 и компонент3a
CI2 прошёл: https://github.com/DomEnota-hub/VD/actions/runs/47162893648, BUILD SUCCESSFUL9m35s и release privacy/signature PASS. APK/отчёты: https://github.com/DomEnota-hub/VD/actions/runs/47162893648/artifacts/15755163269 (ZIP28.8MB, debug test + unsigned release).
Новый storage-компонент добавляет22 теста: локально31/31, полный test/lint/оба assemble прошли51s. Подробности docs/STORAGE.md; это не интегрированный импорт.
Локальный API35 software emulator: timeout600s до boot, launcher/menu не проверены, установка APK не выполнялась. Нужен CI KVM/реальное устройство.

## Реальная точка входа
После local TCG timeout добавлен CI KVM-сценарий tools/qa_bootstrap.py --existing-emulator. Проверяет установку debug APK, системное разрешение launcher Activity, am start, 0 материалов из Room, drawer/About, авиарежим и crash-buffer. До успешного run это только подготовленная проверка, не результат.

## Ядро защиты3b1
36 тестов API26/35, полный проект67/67; lint и assembleDebug/assembleRelease прошли1m10s. Критичные регрессии потери preferences/сохранённого UNCONFIGURED проверены сначала падающими тестами, затем всем зелёным набором. Реальные BiometricPrompt/сенсор/автоблокировка и вход перед контентом ещё не подключены; details docs/SECURITY.md.
CI3 https://github.com/DomEnota-hub/VD/actions/runs/47166393083 success. CI4 https://github.com/DomEnota-hub/VD/actions/runs/47166929814 failure: build/tests/release-check прошли, emulator до старта APK отказал из-за недостатка места под7.37GB userdata. Workflow теперь задаёт2GB для пустого launcher QA. Это не нагрузочный тест медиа.

CI5 https://github.com/DomEnota-hub/VD/actions/runs/47173023103: build67/tests/privacy PASS, общий failure из-за userdata boot: Emulator37 переписал размер обратно6GB. Native script ещё не выполнился. Две локальные диагностические попытки подтвердили, что INI и partition-size не уменьшают фактический минимум; не считать их эмуляторными сценариями приложения. CI резервирует место за счёт неиспользуемого .NET SDK на изолированном hosted runner.
