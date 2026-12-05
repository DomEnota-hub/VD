# Preview.8 — сверка первого пакета (05.12.2026)

Проверенный исходный коммит: 293d21dedc6e204ddf6bf995a201df7b46c51c3f. Сверка исходников, не Android/device acceptance. Ветка не изменена. Статус «есть» означает наличие соответствующей реализации, а не прохождение теста. «Частично» означает оставшийся функциональный пробел или неподтверждённое исправление.

| ID | Статус | Основание / остаток |
|---|---|---|
| 001 | есть | ArcanumRoot: раскрываемая FAB, Галерея/Файлы. Проверить реальные маршруты и back. |
| 002 | есть | SeriesPickerDialog, createOrSelectCycle, GalleryPickerScreen. Проверить создание, выбор, возврат, нумерацию. |
| 004 | частично | SEASONS/SEQUENCE, миграция, нумерация, сортировка, экспорт. Проверить все тексты и автопереход, миграцию Room. |
| 005 | частично | Новая очередь импорта и сводка экспорта; экспорт без live rate/current file progress, нет полного разделения проблемных строк. |
| 006 | частично | Byte delta/time, SHA readback, буфер 256 KiB. Реальный benchmark отсутствует. |
| 007 | частично | Сохранённая политика, немедленная обработка новых конфликтов, override ASK. Нужен service test на ранее ожидающие конфликты, повторное открытие и остановку при ошибке. |
| 008 | частично | Пакетный write request и повторная проверка; исходная причина отбора 1 из 21 неизвестна. |
| 009 | есть | Раздельные счётчики processed/published/duplicates/skipped; проверить асинхронный снимок и конечный статус со skipped. |
| 010 | есть | TransferProgressBar без stop dot; проверить все экраны. |
| 011 | есть | MoveProgress с реальными фазами/счётчиками. |
| 012 | частично | Автозавершение привязано к открытому экрану и volatile autoBatch; у экспорта сохранён дополнительный диалог MOVE. Проверить только уже санкционированные операции, не ослаблять gate. |
| 013 | частично | COPY/VERIFYING/VERIFIED, MOVE phase; экспорт не публикует live ImportRuntime.progress. |
| 014 | частично | Причины отказов журналируются. Исправление массового MOVE на устройстве не подтверждено. |
| 015 | частично | Resume durable queue; UNKNOWN source removal не переигрывается. Требуется device test. |
| 016 | частично | ImportQueueScreen/ExportScreen обновлены; OperationJournal.kt всё ещё offset и стрелки, отдельные строки без общего статуса партии. |
| 017 | есть | Успех MOVE в inline card, не mandatory dialog в открытой очереди. Проверить весь batch result после выхода. |
| 018 | частично | Durable Room; queueOpen/queueBatch в Activity, autoBatch сбрасывается при потере gate. Не сохранять чувствительные данные в saved state. |
| 019 | есть | Аудит manifest/PermissionOptions; проверка API26–35 и реальных grants остаётся. |
| 020 | есть | MANAGE_MEDIA/API31+, OS write grant сохраняется. |
| 021 | есть | Решение: не добавлять MANAGE_EXTERNAL_STORAGE без обоснованного маршрута. |
| 022 | частично | Запрос runtime permissions, special settings rows; нет последовательной orchestration всех разрешений и понятной индикации SELECTED/FULL/NONE. |
| 023 | есть | Battery optimization status/settings; проверить фон на телефоне. |
| 024 | частично | Read-only MovePreflight, capability checks. Не доказывает delete; проверить разные provider/volume и реальные grants. |
| 030 | есть | DiagnosticJournal, фиксированный словарь событий. |
| 031 | частично | Отдельный экран, important filter, toggle/export/clear; нет фильтра subsystem/operation, UI показывает только последние 250. |
| 032 | частично | Import/move/permission events; viewer/security/storage/UI и подробный export progress ещё не инструментированы. |
| 033 | есть | MD/JSON, ручной SAF, authorized write. |
| 034 | есть | Rotation/persistence/crash marker; хвост async queue при kill может быть потерян. |
| 035 | есть | noBackup, bounded async writer, whitelist, нет сети. |

Итого: 14 реализаций присутствуют, 15 частичны. Ни один ID не получает финальный PASS без предусмотренной проверки. Не повторять весь пакет; дополнить пробелы в следующем рабочем дереве, включить в согласованный второй commit либо фиксировать обоснованное ограничение.

## Начало этапа 6

Донор ML: 38ced7faf658e82b8f486090f504bbda9804d592. GalleryMediaViewer.kt blob 9d8bd18c3454d073b36e77ed1962805fecee353f; GalleryViewerV10Chrome.kt 012d333626b59ce573d6ee7f1beed14a4ce7ec74; GalleryViewerV10Icons.kt b362a6d05b5ac7c2fe34d54981d8c20d103f6c31; GalleryVideoChrome.kt ef0d60f4cd567b6b23417ea38ef1859dabc2d89b. Проверено наличие exact donor tree.

В VD ArcanumMediaViewer.kt содержит GalleryV10Header и GalleryV10Bottom под одним условием chrome && !locked && authorized(), следовательно отсутствие нижнего ряда при видимом верхнем нельзя объяснить лишь общей переменной chrome. Проверять реальный route, bounds/layout dialog/system insets, stacking и callbacks. Не считать наличие функции доказательством видимости. Для видео дополнительно проверить синхронизацию LocalVideoPlayer controlsVisibility с gallery chrome. Требуется сравнение actual donor bodies, затем фото/видео UI regression bounds и native device acceptance. Не менять ML.
