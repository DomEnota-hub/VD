# Preview.8 — пакет 1–5, контрольная точка 05.12.2026

База: preview.7, `e2a264992a1d9538d8e5297ec570375d16044c31`, CI147 (Build/Lint/Core/App/UI и отдельный UI-001). Рабочая ветка work/arcanum-ui-v4. Проверочная ветка arcanum/ui-v4 не изменяется. Версия и versionCode остаются прежними до второго пакета. Один обычный commit для первого пакета, без CI marker; общий CI после этапов 6–10.

## Объём реализации и статус

| Этап | Утверждённая группа ID | Реализация в первом пакете |
|---|---|---|
| 1. Диагностика | 030–035 (6) | Типизированный журнал, bounded rotation/noBackup, async writer, crash marker, expanded logging, export MD/JSON, build SHA/SDK/model, import/move/permission events. Нет raw exception, URI, media names или сети. |
| 2. Разрешения | 019–024 (6) | Централизованный статус и запрос разрешений, MANAGE_MEDIA/API31+, battery optimization settings, original bytes permission, предварительный read-only осмотр выбранных источников. Нет MANAGE_EXTERNAL_STORAGE. |
| 3. Импорт | 006–009, 011–015, 017–018 (11) | Политика дубликатов, остановка ASK на первом конфликте, решение для оставшихся дубликатов партии, измерение byte delta/time, SHA readback phase, 256 KiB buffer, реальный MOVE progress, proof diagnostics и восстановление UNKNOWN при оборванном запросе. |
| 4. Операции | 001, 005, 010, 016 (4) | FAB источников, активные/исторические операции, расширяемые списки без прежних стрелок, inline итог MOVE, отдельные счётчики результата, сводка экспорта, непрерывные determinate tracks. |
| 5. Циклы | 002, 004 (2) | Сезонная/последовательная структура, создание из импортного picker, нормализованное имя, естественный порядок, Room 5→6, сохранение старых идентификаторов и связей. |

Группы содержат 29 ID. Это implementation checkpoint, а не утверждение о прохождении 29 индивидуальных критериев. Повторная сверка каждого замечания и Android/Room/device acceptance открыты; 22 ID этапов 6–10 не начаты.

## Проверено в текущем сеансе

- 50 изменённых/новых blobs до добавления этой документации, удалённых файлов нет.
- UI-001: точное сравнение с принятым деревом CI147, AppSlider неизменен; все 36 изменённых src/main файлов проверены тем же forbidden-regex, 0 совпадений; одинаковых import-строк нет. Это delta-проверка, не новый CI.
- Kotlin/JVM: точные Git blobs DiagnosticJournal.kt a3eafdd3bf2e2cca7024c1719a54e882a4daeddd и DiagnosticReport.kt 81a8bf8a7838c04cacc3ff5f90380f0525c42323 (проверен SHA-1 Git blob); compilation/smoke journal encode/rotation/crash/clear, report MD and JSON parser PASS. Извлечённая transferRate function: 6 assertions PASS.
- SQLite smoke: таблицы collections/media_collections из exported schema 5.json, точный ALTER из CycleMigration.kt; default SEASONS, сохранение season=0/episode=3 и foreign_key_check/integrity_check PASS. Это не Room compiler/migration acceptance.
- Добавлены или расширены регрессии DiagnosticJournalTest, DiagnosticReportTest, TransferCoordinatorTest, TransferRateTest, ImportPolicyStoreTest, ImportProgressTest, PrivateFileStoreTest, CycleMigrationTest и миграционные цепочки. Android/Robolectric тесты не запускались: нет настроенного Android SDK/Gradle.

## Незакрытая приёмка и ограничения

- Genuine compiler-generated Room schema 6.json ещё отсутствует. Получить из реального Android build; не создавать identity hash вручную. Полная компиляция, lint, core/app/UI и миграционные тесты нужны на едином итоговом SHA.
- Предварительный осмотр оценивает маршрут, capabilities и доступ; не подтверждает возможность удаления. Проверка актуальных прав, неизменности байтов, журнала и результата провайдера остаётся обязательной. Нативное поведение MediaStore/SAF и причина прежнего частичного переноса не доказаны. Не утверждать, что проблема удаления 1 из N исправлена на устройстве.
- Скорость замеряется по фактическим byte deltas; буфер увеличен, выигрыш на устройстве неизвестен. Продолжение/перенос, фоновый режим и Android permission lifecycle проверять на disposable files.
- История расширяется по запросу (порции 30/50). Структуру непустого цикла нельзя менять, чтобы не потерять сезонные связи; последовательный цикл внутренне использует сезон 0, UI его скрывает. Настройки «для остальных» действуют только на конкретную ASK-партию.
- Незавершённое или неизвестное удаление не переигрывается. Сохранены проверки SHA-256, точных URI/grants, актуальной авторизации и durable removal journal. No signing, APK, public release, no ML modifications. Следующий шаг: сверить 29 ID и затем продолжить этапы 6–10 в согласованном порядке.
