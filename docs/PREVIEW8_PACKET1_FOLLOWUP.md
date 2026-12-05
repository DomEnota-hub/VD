# Preview.8 — доводка 15 частичных замечаний первого пакета

Исходный коммит: 293d21dedc6e204ddf6bf995a201df7b46c51c3f. Этапы 6–10 не начаты, кроме диагностических hooks в рамках UI-REV-032; донор ML, его геометрия и просмотрщики не перерабатывались. Исправительный checkpoint, отдельный [ci fast] для Core/App. Build/Lint/UI и device acceptance ещё не выполнены. Не считать 15/15 PASS по наличию кода.

| ID | Доработка | Оставшееся доказательство |
|---|---|---|
| 004 | Нумерация частей, сортировка последовательного цикла без выбора сезона, нейтральные названия в bulk/import/export; обе структуры используют исходный navigation query с season+episode. | Room 5→6 и реальное автоматическое следующее видео в обеих структурах. |
| 005 | Live export phase/current file/byte delta rate; collapsible pending/finished/problems; сводки партий. | Core/App, host UI, измерение export throughput. |
| 006 | Измерение копируемых байтов, ограничение публикации UI progress до 250 ms, сохранение SHA-256 и readback. | Device benchmark, не обещать ускорение. |
| 007 | Долговечные pending conflicts разрешаются до claim следующего; автоматический отказ останавливает worker; тесты KEEP_BOTH после ASK override и отказ SKIP без проверенного кандидата. | Core/App result. |
| 008 | Read-only metadata inspection и точные коды отказов, порядковый номер в batch; никакого изменения маршрута удаления/проверок. | MediaStore/SAF native batch acceptance, включая частичный отказ. |
| 012 | Automatic MOVE вынесен из экрана очереди в foreground owner; повторный export confirmation заменён явной кнопкой продолжения переноса и предупреждением. OS grant и authorization remain. | Host/UI и device lifecycle. |
| 013 | SOURCE_CHECK/COPYING/VERIFYING/PUBLICATION_CHECK/REMOVING, фактический readback, export runtime events. | Core/App, UI, native progress. |
| 014 | Различение metadata/identity/hash/private proof/permission failures и ordinal. | Воспроизвести 21-file MOVE на disposable data, причину старого отказа не считать доказанной. |
| 015 | Явное resume повторно выдаёт scoped foreground authorization для выбранной MOVE партии. Unknown attempts не повторяются. | Core/App, native process interruption. |
| 016 | Общий журнал агрегирует полные партии до фильтрации/limit, active/history и расширяемый список, не меняется retention или cleanup. | Новый Room test и host UI. |
| 018 | Opaque queue state в ViewModel, выбранная партия сохраняется при recreation; не сохраняются URI, имена или permits. | Rotation/back/lock/process-death native. |
| 022 | Один проход runtime media → notifications → original metadata → MANAGE_MEDIA → battery settings; FULL/SELECTED/NONE, без циклов при denial; foreground gate. | Проверка API26–35 и OEM permission UI. |
| 024 | Preflight использует тот же read-only MediaStore revision route, сверяет размер/MIME, отдельные SAF write/delete flags; не выдаёт право удаления. | Native grants/unsupported provider/mounted volumes. |
| 031 | Фильтры подсистемы и операции, доступ ко всему сохранённому bounded журналу порциями. | Host UI и тесты экспорта. |
| 032 | Typed events: UI destination, session gate, lock, viewer open/chrome/ready/error, thumbnail decode, export phases, source proof; no media identifiers/paths/PIN. | Проверить события на реальных сценариях; детальные timings/ошибки дополнить по фактическим результатам. |

## Проверки текущего изменения
- Delta от packet1: 27 файлов до добавления этой документации, 23 production-файла.
- Проверены все 23 production-файла regex UI-001 и duplicate imports; совпадений нет. AppSlider byte-for-byte unchanged. Это статическая сверка, не полный UI-001 runner.
- Новые регрессии ImportServiceTest (prior conflicts, blocked automatic skip), ExportCopyTest (readback progress), OperationJournalDaoTest (aggregate before limit). Не запускались локально: SDK/Gradle отсутствуют.
- Сохранён старый copyToNewExport API, новый observed overload отдельного имени. Не менялись signing/applicationId/version/CI workflow/ML.
- Для целевого CI использована изолированная QA ветка arcanum/preview8-packet1-qa на том же SHA; arcanum/ui-v4 остаётся на CI147.

## Ручная приёмка после итогового APK (только disposable data)
1. Два цикла: сезонный с переходом между сезонами, последовательный с 3+ частями; update поверх preview.7, без uninstall; сравнить старые связи и progress.
2. COPY/MOVE/EXPORT для 21+ файлов разных размеров и 1 дубликата; заранее выбрать SKIP/KEEP_BOTH/ASK; проверить paused/reopen/rotation, итог whole batch и байты, скорость на нескольких больших видео.
3. MOVE MediaStore и локальный SAF: full/selected/denied access, права метаданных, MANAGE_MEDIA, отказ системного grant, изменение исходника между proof и delete. Несовпадающие или неопределённые исходники должны остаться; не replay unknown.
4. Back, HOME, lock, process death: копирование по подтверждённому scoped permit; deletion only live authorized route, explicit resume; проверить состояние журнала и файл после прерывания.
5. MD/JSON export, filters, crash/reopen, очищение: проверить отсутствие paths/names/PIN/keys, точность события и ordinal без чувствительных идентификаторов.
