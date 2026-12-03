# Продолжение 3c6: безопасность импорта и native gate QA

> Выполняется последовательно в текущей задаче через executing-plans; повторное проектирование продукта не требуется.

Цель: получить доказательства работы реального входа перед подключением импорта. Основа: A05/A18/A19/A20, docs/IMPORT.md и docs/CI_WORKFLOW.md; HEAD d1c35c6 (код 6287b264), CI23 Fast success.

## Ограничения
- Только VD, ветка arcanum/security-ui-prep, expected SHA при отправке. ML только чтение, ключ/пароли не читать. Сверять отсутствие новых remote коммитов.
- Пока нет Full и настоящего provider QA, никакие вызовы удаления оригиналов не подключать. MOVE остаётся SOURCE_RETAINED, конфликтные копии сохраняются.
- Тесты используют одноразовую пустую установку и синтетический PIN; без adb run-as, подмены preferences, снятия FLAG_SECURE или имитации системного biometric success.
- Отдельная визуальная доводка отложена. XML и диагностика не являются визуальной приёмкой или испытанием телефона.

## Шаг 1 — реальный gate
- [ ] Проверить локальный исходный checkpoint (компиляция + 183 unit/Robolectric tests).
- [ ] В tools/qa_ui.py выделить поиск разрешённого app UI-контрола и password-поля по фактическому XML. Сначала тесты: чужой package, disabled ancestor, пустые bounds, merged label, вложенная метка EditText, неоднозначные поля.
- [ ] Расширить tools/qa_bootstrap.py реальным сценарным вводом: NONE onboarding → settings PIN6 → ручная блокировка → неправильный/правильный PIN → rotation → HOME/возврат → screen-off → холодный запуск → повторная авторизация изменения → 5 ошибок/сохранение throttling после перезапуска. Не выдавать этот сценарий за проверку биометрического сенсора.
- [ ] При failure сохранять system/event logcat, dumpsys activity lastanr/window/meminfo; не скрывать ANR Arcanum. Прежний CI14 содержит системный Quickstep ANR, причина зависания launcher пока не доказана.
- [ ] Python tests/syntax + локальные Android checks; checkpoint через коннектор, [ci full] ровно один раз на группе. Проверить фактический SHA, результат и XML артефакта, обновить Сводку.

## Шаг 2 — безопасное удаление (подготовка, выключено)
- [ ] Документировать Android26–28 legacy grants, Android29 RecoverableSecurityException, Android30+ MediaStore.createDeleteRequest (сам выполняет удаление после согласия), SAF write grant + FLAG_SUPPORTS_DELETE; READ не даёт DELETE, Share READ не даёт DELETE.
- [ ] Ввести проверяемую политику: MOVE + durable catalog + повторно проверенные private/source fingerprint + соответствующая идентичность + отсутствие конфликтов/отмены/unknown outcome. Никаких внешних delete в этой точке.
- [ ] Для реальной активации отдельно сохранить durable intent до side effect и outcome после, запретить автоматический replay неизвестного результата; повтор после системного UI требует новой проверки копии/источника там, где API позволяет.
- [ ] Перед активацией Full и реальный disposable-provider QA: MOVE по умолчанию, файл >4GiB, отказ разрешения, изменение источника, interruption/resume в авиарежиме. Не объявлять отсутствующие проверки успешными.

## Шаг 3 — входы и очередь
После подтверждённого gate: ActivityResult/manifest/SAF/Share + Activity-scoped Inbox; повторная авторизация после системного выбора; worker/progress/pause/regrant. Сначала COPY и честный MOVE с сохранённым оригиналом. Отдельно решить неоднозначные дубликаты с владельцем. Integration на завершении функционального этапа, Full на критической границе.

## Независимая подготовка очереди, пока Full30 проверяет gate
- [x] Добавить агрегированное SQL progress и ограниченные keyset страницы, без изменения схемы/внешних входов. Database35 тестов/lint и debug compile/assemble успешны, details PROGRESS.md.
- [ ] UI/worker wiring после native gate: агрегат не перечитывать на каждом chunk, опубликованные bytes/неизвестный размер/сохранённый источник показывать отдельно; ограничить refresh.
