# 05.12.2026 — device-first iteration (owner decision; supersedes earlier mandatory CI gates for private previews)

Until the app is working on the owner's phone, ordinary development uses only [ci build] (or workflow_dispatch tier=build, scope=all, now default). One Build job assembles unsigned release only; no debug build, host QA, UI-001, lintVitalRelease, Lint/Core/App/UI, Robolectric SDK, emulator or post-build release audit. Plan only selects scope; Gradle's required compilation/packaging tasks remain. Plain checkpoints do not run Android jobs; PRs no longer trigger integration automatically; standalone UI policy is manual only. Explicit full/integration and other targeted tiers retain their previous test behavior and release audit; tests and production authorization, integrity checks, file operation guards remain unchanged.

Private device APK may be signed after successful exact-SHA Build without full CI: keep existing applicationId/key, verify artifact provenance, version, zipalign and signature/certificate locally; no secrets to CI. Mark it assembly-only, not fully accepted. Use disposable files; do not treat successful signing/assembly as security or functional acceptance. After real-device functionality is accepted, run full acceptance on the final candidate and resolve outstanding failures before final release. No automatic full runs during this phase. This explicit rule overrides previous five-green requirements for private iteration only.

---

# Preview.1 подписан — 04.12.2026

Владелец явно разрешил на постоянной основе использование существующего ключа/паролей Арканума для подписания его APK в текущей облачной рабочей среде. Не переносить секреты в GitHub, CI, отчёты, сообщения или артефакты. Подпись выполняется только для подтверждённых сборок Арканума; не менять ключ, applicationId, доступ к исходным секретам. Секреты переданы непосредственно дочернему apksigner через ограниченные переменные окружения, без их вывода. Использованы ранее доступные локальные копии ключа и сертификата, исходные файлы не изменены. Android Build Tools 35.0.0 из предоставленного архива build-tools_r35_linux.zip, SHA256 bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88. Исходный CI64 success, SHA 07336335d640fac2e16b3befdb441b61589f6011, artifact15839708099, 403/403. Unsigned SHA256 8392ccac57e6d2dc0fe4cc3a7842711f54f108efd352fff77ba73fcb7e26a426. Signed Arcanum-0.1.0-preview.1.apk, 16445519 bytes, SHA256 6b2e42e06946941e00965db4d9405f4841529a1f231cc30b7aa0cf4f3969639b, versionCode2, applicationId com.domenota.arcanum, minSdk26 target35. apksigner verify v2/v3 PASS, one RSA4096 signer, certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, matches existing public PEM and recorded fingerprint. zipalign -c -P16 PASS, ZIP payload SHA256 per original entry identical, manifest no INTERNET, backup disabled. APK delivered for private preview, not published and not yet installed/accepted. No new build. Next signed build versionCode>=3, same certificate, update without uninstall. Manual device acceptance remains pending; use disposable small COPY samples, MOVE external deletion OFF, no unique originals or permanent library. No change to production code/CI.

---

# Частная приёмка 0.1.0-preview.1

Статус: подготовка кандидата, не готовый выпуск. versionCode2, applicationId com.domenota.arcanum, постоянный сертификат из ранее созданного ключа. Не менять applicationId/ключ между тестовыми обновлениями; каждую доставленную следующую сборку выпускать с большим versionCode. Не считать текущий код установленным.

## Перед передачей
- CI Integration на точном SHA: все XML тесты (ожидается403), lintDebug, debug и unsigned release, privacy/signature PASS. Не выдавать неудачную сборку за принятую.
- Получить unsigned APK из этого запуска. Сверить SHA, versionCode/versionName, applicationId, manifest, отсутствие INTERNET и backup, non-exported ImportService. Не подписывать прежний артефакт вместо текущего.
- Подпись в доверенной локальной среде по docs/LOCAL_SIGNING.md: zipalign, apksigner sign существующим ключом, verify --verbose --print-certs, сверка с доверенным публичным сертификатом. Секреты не помещать в CI/репозиторий/отчёт. В журнале только SHA коммита, versionCode/name, SHA256 unsigned и signed APK, публичный fingerprint, результат проверок. Не публиковать.
- Если установлен debug .debug, это другое приложение, данные не переносятся автоматически. Не удалять его с единственными копиями данных.

## Что проверяет владелец
На небольших ненужных материалах, с сохранёнными оригиналами. Выбрать явное «Копировать» только для теста просмотрщиков, не для массовой медиатеки. MOVE в этом кандидате не освобождает память; останавливается после первого незавершённого файла. Реальное удаление, экспорт и физический purge не подключены. Не хранить единственные копии в приложении до безопасной обратной выдачи/приёмки.

1. Установить APK, выбрать PIN/биометрию, проверить ручную блокировку, HOME/возврат, выключение/включение экрана, неверный PIN, поворот. Снимки защищённых экранов не требуются.
2. Добавить тестовые JPEG/PNG, короткое MP4 и PDF через системный пикер; проверить очередь, понятность ошибок/прогресса, сохранность оригиналов. Проверить галерею и Share.
3. Открыть фото, масштабировать и перемещать; видео запустить/поставить на паузу/перемотать/закрыть и открыть; PDF пролистать, проверить счётчик страниц. Проверить отсутствие воспроизведения после ухода/блокировки.
4. Проверить сетку 2/3/4 столбца, поиск, сортировку, избранное, карточку информации, логическую корзину/восстановление.
5. Зафиксировать неудобства, ошибки, зависания, шаги воспроизведения и тип файла. Без передачи личных материалов или PIN.
6. При следующей подписанной сборке проверить update без uninstall: сохранение настроек/PIN, файлов, записей и избранного.

## Следующий критический этап
Подключить завершение MOVE через foreground owner, точное WRITE разрешение/системное подтверждение и durable outcome. Проверить только на одноразовых данных, включая реальные >4GiB/отказ/прерывание/повторный доступ/авиарежим; Full обязателен на destructive boundary. Реальное освобождение места должно быть подтверждено. После MOVE и безопасного обратного извлечения — основная медиатека, затем организация и расширенные функции.

## Preview.13 device acceptance (094–106)
Update over code13 with existing key; use disposable media for all new imports. Check common sliders in video and cover at several positions and orientations; unused filter across pages; wrapped tag cards/menu; opening/rotation/switch/retry videos with no pre-frame icons; random cover is draft until Save, discard/reset; notices readable over arbitrary thumbnails and close not occluded; round logo; centered protection status and correct subsystem selection. Verify MOVE/COPY with group assignments, cancel picker/confirm, paused/retried/duplicate/failed items, old DB links after 7→8, PDF-only tag behavior and deleted assignment target (no source deletion). Check full organization layout and stable search geometry. Test dynamic video preview and export diagnostic report if it fails; root cause remains open. Automated preview result and physical acceptance separate.

## Preview.14 handset checks
Update signed code14 to code15 without uninstall. Use disposable fixtures. Check mass preview prepare, already prepared skip, cancel/resume, low space, lock/pause, delete prepared and keep originals, cache eviction independent; verify new and old tag dates and sorting/filter/paging; single/bulk undo expiry and manual close, red purge icon; independently restore main tabs, directory/detail/season/list positions and filters after navigation/return, including delayed pages and removed anchor; avatars in all people assignment paths; verify series autoplay on/off/end. No claim of device acceptance from CI alone.

## Preview.15 handset checks
Update signed code15 to code16 without uninstall. Full edit information: selected first and one large list; switch all four tabs repeatedly with changed draft, save and reopen; search/create existing and new entries including aliases, 100 tag boundary, retain uncommitted tag query, explicit discard and cancel; single category, multiple people/collections, avatars, long names, >50 rows, no lost existing series membership; PDF only title/description/tags; IME, portrait/landscape, short viewport, fixed footer, no unauthorized content. Check unrelated assignment dialogs remain unchanged. Assembly-only by owner, full UI not verified.

## Preview.16 handset checks
Update signed code16 to code17 without uninstall. Import copy/move: open people/tags/collection, verify large scrollable list, counter, selected-first, avatar, search/clear, select/deselect, cancel/done; preserve one collection and 100 item limit, existing-only and PDF restrictions. Existing-material group actions: add/remove modes, selection reset when switching mode, multiple links, creation in add mode only, apply/cancel; verify actual catalog links and original files unchanged. Portrait/landscape and keyboard, stable footer, no unauthorized display. Full MetadataEditor remains unchanged from accepted Preview.15. Assembly-only by owner, no runtime regression suite.
