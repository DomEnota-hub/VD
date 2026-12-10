# 10.12.2026 — source-links-ui
Build + affected App tests only, for the full-screen file info follow-up. Core passed CI302 on identical core source; retain that evidence. Private exact-SHA APK delivery fallback enabled. No emulator or full CI.

---

# 10.12.2026 — source-links tier (prepared, not dispatched)
Targeted Build/Core/App profile for current unreleased 1.1.7 link changes. Core covers new source-link storage, rule matching/preview/undo, import and organization queries, PDF copy route and all existing migration fixtures; App covers new controls and affected import/assignment routes. Private fallback retained. No full/emulator run. Dispatch only on owner instruction.

---

# 10.12.2026 — library-ui-fixes
Explicit targeted device feedback tier for 1.1.7: independent Build (release APK and existing privacy/dependency audit) and App (GalleryScrollProgressTest, LibraryFastScrollUiTest, DirectoryDisplayPreferencesTest, LibraryToolbarLayoutTest, LibraryFilterCountTest). Exact-SHA private delivery fallback retained. No Core rerun or full UI suite; existing other tiers unchanged.

---

# 10.12.2026 — catalog-controls targeted recovery
CI298 Build/Core passed; only one of 77 App tests failed (40dp catalog rule toggle instead of required 48dp). New explicit catalog-controls tier runs Build (unsigned release and existing APK audit) and App (CatalogRuleControlsTest only) independently, retaining the exact-SHA private artifact fallback. Core and unrelated App/UI suites are not repeated for this isolated presentation fix. No change to full, pdf-catalog, or ordinary build coverage. Old results are not relabeled as passing on a different commit.

---

# 10.12.2026 — combined PDF/catalog candidate qualification
The existing explicit pdf-catalog tier retains independent Build/Core/App only. Core now includes the new smart rule/Room rewrite tests, durable storage recovery and core/pdf writer fixtures; App adds page-plan/output verification, thumbnail request gates, PDF crop/toolbar regressions and compact catalog rule control tests. core/pdf uses the same prepared API35 Robolectric SDK. Release audit checks the resolved PDFBox and pinned Bouncy Castle family in the packaged inventory in addition to existing privacy, notices, alignment and unsigned checks. No change to ordinary build/full/UI policy, no intermediate Android runner requested.

---

# 08.12.2026 — PDF edit private delivery fallback
CI270 verified compilation and release audit but artifact quota prevented APK retrieval. Explicit pdf-edit-preview selects Build, database migration tests and PDF viewport tests only. Standard artifact first; if Build succeeds but upload fails, exact-run/SHA cache carries ZIP with scope and checksums to a separate private-delivery job after all selected checks pass. Only that job receives contents:write; private repo verified before creating a draft release. No publish, tag promotion or signing in CI. Fallback failure remains a failed workflow; no signed APK without exact-SHA verified archive. Keep cache/normal artifact upload limits distinct. No external credentials.

---

# 05.12.2026 — device-first iteration (owner decision; supersedes earlier mandatory CI gates for private previews)

Until the app is working on the owner's phone, ordinary development uses only [ci build] (or workflow_dispatch tier=build, scope=all, now default). One Build job assembles unsigned release only; no debug build, host QA, UI-001, lintVitalRelease, Lint/Core/App/UI, Robolectric SDK, emulator or post-build release audit. Plan only selects scope; Gradle's required compilation/packaging tasks remain. Plain checkpoints do not run Android jobs; PRs no longer trigger integration automatically; standalone UI policy is manual only. Explicit full/integration and other targeted tiers retain their previous test behavior and release audit; tests and production authorization, integrity checks, file operation guards remain unchanged.

Private device APK may be signed after successful exact-SHA Build without full CI: keep existing applicationId/key, verify artifact provenance, version, zipalign and signature/certificate locally; no secrets to CI. Mark it assembly-only, not fully accepted. Use disposable files; do not treat successful signing/assembly as security or functional acceptance. After real-device functionality is accepted, run full acceptance on the final candidate and resolve outstanding failures before final release. No automatic full runs during this phase. This explicit rule overrides previous five-green requirements for private iteration only.

---

# CI v4 — 05.12.2026: независимые проверки, ручная приёмка Android

CI150 recovery: Core/App failed on external SDK resolution (App HTTP 429); UI executed 42 invocations, 4 failed. Three import failures used a removed display title; use the existing queue back semantics and preserve all transfer assertions. Wake fixture now uses the real keypad and separately waits for authenticated foreground before requiring the library item; no production authorization change, root cause of the one timeout not yet proven. Shared SDK preparation resolves the pinned API26/35 jars once, caches them by exact SDK revisions, and publishes them for the independent test jobs. Build/Lint do not consume the SDK and remain eligible even if preparation fails (matrix starts after preparation). Core/App/UI run with the offline resolver and verify local jars; no test retry or bypass. Failed-job retries can restore an artifact from the same run. New SHA still requires five checks for a signable candidate.

Владелец утвердил пять независимых заданий Build / Lint / Core / App / UI, matrix fail-fast=false. UI-001 и Python regressions обязательны перед запуском. Каждый этап сохраняет отчёты и фактический SHA независимо от остальных. Повтор failed jobs того же run не повторяет успешные задания. Новый commit не наследует зелёные статусы без доказательства неизменности входов; Gradle build cache используется штатно, попадания в cache не гарантируются. Не менять assertions или отключать тесты ради экономии.

- [ci full] / [ci integration]: все пять этапов, включая прежние host Compose tests. Full больше НЕ запускает эмулятор. Preview — Build/Lint/Core/App, UI deferred. Fast — Core/App, manual scope для отдельного модуля. [ci build], [ci lint], [ci core], [ci app], [ci ui], [ci ui-import], [ci ui-wake] — независимый запуск конкретного этапа. Plain push сохраняет работу без Android runner. PR к arcanum/develop: integration. Ручной visual сохраняет старые emulator scripts; только workflow_dispatch, не является обязательным gate.
- Build: Debug + unsigned Release, затем actual APK privacy/no INTERNET/backup/signature/notices/64-bit ELF alignment. Lint: lintDebug всех модулей, release vital lint также в assembleRelease. Core: все core model/database/storage/security/designsystem/pdf tests. App: logic; UI: host Compose, вместе App+UI покрывают исходный полный набор. Параллельные jobs не зависят друг от друга после mandatory preflight, ошибка одного не отменяет остальные.
- Разовый [ci resume] для recovery run 47430829006: на 5e955d7 уже прошли generateThirdPartyNotices, compileDebugKotlin, assembleDebug, compileReleaseKotlin/Java. Упал generateReleaseLintVitalReportModel из-за implicit dependency. Только конфигурация CI/Gradle и docs могут отличаться от base, проверяется git diff. Новый Build запрашивает только assembleRelease, не assembleDebug. Gradle при необходимости пересобирает транзитивные входы; прошлый failed runner нельзя восстановить как рабочую директорию, его cache мог не сохраниться. Lint/Core/App/UI ещё не выполнялись на функциональном пакете, выполняются все. Debug из старого run — историческое доказательство, не кандидат подписи. Новый unsigned release и обязательные результаты должны совпадать по SHA. После завершения разового recovery обычные selective/full markers.
- Native/device: не является обязательной автоматической проверкой по решению владельца; сценарии сохранены, фактическое системное поведение не объявляется проверенным. После успешных пяти автоматических этапов допускается private signed preview прежним ключом для ручной приёмки на телефоне. Проверять update без uninstall, PIN/HOME/recents, системные permissions, SAF/MediaStore реальный MOVE, фоновые import/export, purge и восстановление только на disposable fixtures; важные данные не использовать до успешной ручной приёмки. Не считать signed preview публичным финальным release.
- Артефакты: arcanum-TIER-STAGE-SHA; Build содержит APK, остальные свои отчёты. Не подписывать APK от failed Build или с незавершёнными обязательными Core/App/UI/Lint. Не передавать ключи/пароли в CI. Новый Full не нужен только для retry отдельного failed job; при кодовом изменении проверить зависимые этапы и точную привязку итоговых результатов.

CI151: Build/Lint/Core/App and shared SDK preparation passed; UI 32/42, all ten WakeGate invocations timed out on the newly introduced raw VM predicate before lifecycle assertions. Restore established editable PIN route and synchronized semantics polling in WakeGate, retain lifecycle checks, add main-thread state assertions and non-secret diagnostic state on timeout. Add separate keypad component regression (not part of wake-only scope). No production security change. Targeted UI wake run first; new keypad regression and full UI acceptance remain required before release.

CI152 targeted wake verification: success on abf02c2e21569263954ab6b427687cc3cd3da66a (run 47547069467), shared SDK preparation and UI Wake passed; UI policy 57 also passed. No production authorization change in the recovery. New keypad component regression still requires complete UI suite. Final candidate gate: Build/Lint/Core/App/UI on one SHA, then private signing with the existing key and manual device acceptance. This checkpoint changes documentation only; run full acceptance rather than repeat wake-only diagnosis.

---

# UI-001 mandatory preflight

Перед Android SDK и любым Gradle compile/test/assemble действует жёсткий запрет вертикального бегунка. См. docs/UI_POLICY.md. Проверка завершает работу ненулевым кодом при запрещённом API или изменении утверждённого AppSlider; никакой CI tier не освобождается от неё.

---

# CI v3 — разделение быстрой разработки и полной приёмки, 04.12.2026

Владелец потребовал пересобрать проверки после CI78/79 и не тратить 15–20 минут на каждый сбой. Новый порядок заменяет прежний routine workflow, сохраняет все существующие тесты и критерии критической приёмки.

- [ci fast]: compileDebugKotlin + логические/не-Compose тесты (all или ручной module scope). Без APK/Lint.
- [ci preview]: обычный частный APK для телефона. Debug/unsigned Release + Lint сначала, затем штатная privacy/signature, затем все core:model/database/storage/security/designsystem и app tests кроме строго перечисленных 8 тяжёлых Compose классов (36 тестовых invocations в CI79). Для частной UI/metadata приёмки, только если все обязательные проверки этого профиля GREEN. Не считать deferred UI пройденным; при критических изменениях авторизации/файловых гарантий не использовать Preview вместо Full.
- [ci ui]: только app host Compose (8 классов), без пересборки release, без повторного запуска core тестов/Lint. [ci ui-import] — четыре класса import/share/reauth/photo; [ci ui-wake] — MainActivityWakeGateTest. Manual UI scope all/import-ui/wake-ui. Отдельный диагноз одного теста локально: ./gradlew :app:testDebugUnitTest --tests 'com.domenota.arcanum.MainActivityImportGateTest'. Полный набор UI остаётся обязательным для Integration/Full. Не подавлять ошибки/не менять assertions ради зелёного статуса.
- [ci integration]: все прежние unit/host tests + debug/unsigned release/Lint/privacy; контроль завершения функционального этапа и PR. [ci full]: то же + actual emulator/native QA для критических границ и финального релиза. Visual только по запросу.
- В обычном цикле Preview вместо повторных Integration; UI отдельно только по необходимости. Plain commit не запускает runner. Один маркер на push. Приоритет full > integration > preview > visual > ui > fast; ui subgroups выбираются только с одним маркером. Manual scope all для preview/integration/full/visual. Scope reports explicitly APP_UI_SUITE=deferred/selected/all/not run.
- Gradle --parallel с существующим max-workers=2, сохранены --build-cache/SDK/JDK pins и forkEvery=1 (не отменять изоляцию SQLite/Compose без доказательства). Порядок build/lint/privacy before tests даёт раннюю ошибку компиляции и сохраняет артефакты даже при последующем падении теста. Фактическое ускорение измерить первым запуском; никаких обещаний фиксированного времени. APK при failed required check не считается принятым. Подпись прежним ключом только после принятого прогона и сверки SHA. Внешнее удаление OFF.
- CI78: one wrong-thread failure in host Compose; CI79: 185/189 app, четыре AppNotIdle в MainActivityImportGateTest (266.876s этот класс, 15m46 общий). Новый отдельный коммит 8fc0e16 вернул default collectAsState и перенёс publication успешного PIN в caller context с recheck revision; это изменение ядра защиты и собственная регрессия. Full80 уже запущен на точном SHA 8fc0e165256edcebdfab2c55372a96ea410218c4 (47358528149). Не отменять, не заменять Preview, не накладывать повторно. Нынешний коммит только CI/docs; не запускает ещё один runner. Не считать исходную нестабильность устранённой до результата. Реальные device tests сохраняются. No tests deleted; no new tests added in this CI restructuring.

---

# Preview.1 подписан — 04.12.2026

Владелец явно разрешил на постоянной основе использование существующего ключа/паролей Арканума для подписания его APK в текущей облачной рабочей среде. Не переносить секреты в GitHub, CI, отчёты, сообщения или артефакты. Подпись выполняется только для подтверждённых сборок Арканума; не менять ключ, applicationId, доступ к исходным секретам. Секреты переданы непосредственно дочернему apksigner через ограниченные переменные окружения, без их вывода. Использованы ранее доступные локальные копии ключа и сертификата, исходные файлы не изменены. Android Build Tools 35.0.0 из предоставленного архива build-tools_r35_linux.zip, SHA256 bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88. Исходный CI64 success, SHA 07336335d640fac2e16b3befdb441b61589f6011, artifact15839708099, 403/403. Unsigned SHA256 8392ccac57e6d2dc0fe4cc3a7842711f54f108efd352fff77ba73fcb7e26a426. Signed Arcanum-0.1.0-preview.1.apk, 16445519 bytes, SHA256 6b2e42e06946941e00965db4d9405f4841529a1f231cc30b7aa0cf4f3969639b, versionCode2, applicationId com.domenota.arcanum, minSdk26 target35. apksigner verify v2/v3 PASS, one RSA4096 signer, certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, matches existing public PEM and recorded fingerprint. zipalign -c -P16 PASS, ZIP payload SHA256 per original entry identical, manifest no INTERNET, backup disabled. APK delivered for private preview, not published and not yet installed/accepted. No new build. Next signed build versionCode>=3, same certificate, update without uninstall. Manual device acceptance remains pending; use disposable small COPY samples, MOVE external deletion OFF, no unique originals or permanent library. No change to production code/CI.

---

# Актуальный порядок: частная подписанная приёмка на телефоне — 04.12.2026

Владелец согласовал ручную приёмку интерфейса, удобства, просмотрщиков, скорости и реального lifecycle на своём Android вместо регулярных Visual/эмуляторных прогонов для обычных функциональных изменений. Integration теперь включает прежние tests/model/lintDebug/assembleDebug и дополнительно assembleRelease + штатную проверку unsigned release privacy/signature. Full сохраняет весь объём, включая native API35, обязателен для критических изменений gate, необратимых файловых операций и финальной приёмки. Никакие тесты не исключаются. Visual — только по необходимости. Failed/skipped не считается успехом, ручной отзыв не заменяет проверку целостности или автоматические регрессии. На одноразовых файлах проверять перенос до допуска важных данных.

Владелец будет устанавливать частные signed preview APK с постоянным applicationId com.domenota.arcanum и существующим постоянным release сертификатом. CI хранит только unsigned release APK + debug test APK, ключи/пароли не передаются runner. Подпись на доверенном локальном устройстве по docs/LOCAL_SIGNING.md; перед каждой новой доставленной сборкой увеличить versionCode относительно последней установленной (текущий исходный code=1, версия 0.1.0; не считать фактически доставленной). Сверить APK SHA256/manifest/сертификат, проверить update без uninstall, фиксировать SHA/versionCode/versionName/cert fingerprint и результаты. Не удалять приложение для обновления. Подписанный preview не публичный релиз; не публиковать. Не открывать ключ/пароль в чатах, логах или GitHub. Debug .debug имеет отдельное хранилище; перенос данных из debug не происходит автоматически.

Действующий Integration60 (47320123778, ada17f3) запущен до изменения workflow; не обещать release APK от этого запуска. Новая конфигурация сохранена без CI marker, будет проверена следующим обоснованным Integration/Full. Не запускать новый CI только ради docs. Full55 failed before emulator; пять AppNotIdle tests остаются открыты. Внешнее удаление OFF до отдельного Full/provider/device acceptance.

---

# Full: первая фото-вертикаль

04.12.2026: Full сохраняет Full40 security sequence и добавляет actual SAF→explicit COPY→queue→thumbnail→private photo viewer→SECURE/HOME/source hash. CI-only generated MediaStore Downloads fixture, без Room/auth injection. Python26/26. До результата native QA не считается пройденным. Подробности PROGRESS.md/PHOTO_VERTICAL.md.

---

# Исправление собственного permission departure:247 локально

Полный локальный testDebugUnitTest+core:model:test+lintDebug+assembleDebug+assembleRelease: BUILD SUCCESSFUL3m23s,482 задачи (28 выполнены/454 up-to-date).247/247,0 failures/errors/skipped. Lint0 ошибок/22 предупреждения; actual unsigned release/private dataSync/no INTERNET/backup/package проверка passed. Python22/22 и syntax warnings-as-errors PASS. Debug временно подписан стандартным test сертификатом, release без подписи. Service/activity-ingress UI всё ещё не подключены.

Full33 attempt2 реально показал userLeaving=true для собственного GrantPermissionsActivity и ложный lock после двух отказов. MainActivity теперь ожидает только один hint непосредственно перед фактическим RequestMultiplePermissions launch. Он потребляется один раз; очищается на callback/resume/stop/ошибке/пустом запросе. Обычный HOME, onStop, screen-off/manual gate сохранены. Политика screenshot/recents не менялась, никакого blanket-ignore пока permissionInFlight.

Регрессия собственного hint API26/35 сначала RED (после корректировки host AndroidX signature permission fixture), затем GREEN. Отдельный MainActivityPermissionGateTest создаёт настоящий unfinished SetupStore через acceptWelcome/protectionConfigured;4 case own-hint/no-hint + следующий обычный HOME. Не меняет prefs завершённого live store, как первая нестабильная фикстура. Все старые5 MainActivityGate и6 default ApplicationSession также проходят;15 targeted, затем общий247. Native устройство это не заменяет.

В native QA добавлена отдельная реальная OS boundary проверка: shell start-foreground-service обязан получить именно not-exported, а не просто отказ недействительного nonce. stdout+stderr/exit сохраняются; действительный permit/файлы не вводятся. Подготовлено, ещё не выполнено. Форма отказа сверена с Android15 AOSP ActivityManagerShellCommand/ActiveServices. Новый Full один раз на проверенной группе service+gate. Не считать прежние failed runs успешными.

---

# Исправление ожидания HOME после Full32

Full32:220/220 XML/build/lint/APK/privacy passed, но helper не устанавливал APK:300s readiness timeout. System log HOME focused03:05:51.209, ANR отсутствует; windows-only dump не содержит mCurrentFocus. Читается полный dumpsys window, новая регрессия RED→GREEN, Python22/22. Нельзя считать отсутствие ANR либо успешный boot приёмкой gate. Следующий Full проверяет actual APK. SDK emulator package устанавливается явно.

---

# Ночное возобновление2/2: диагностика Full30

Remote1522dd7 и все текущие Drive requirements/approvals сверены, совпадают с сохранёнными текстами; Макеты — только прежняя иконка. ML/секреты не читались для этой группы.

Full30 https://github.com/DomEnota-hub/VD/actions/runs/47228865110 наd830a33: failure native. Build/tests/lint/APK/privacy прошли (Gradle12m17s). Артефакт15786901914: https://github.com/DomEnota-hub/VD/actions/runs/47228865110/artifacts/15786901914 . Quickstep ANR в23:51:10.138, до START Arcanum23:51:15.029 и создания его процесса23:51:16.608. Activity-final: Arcanum topResumed, focus=Application Not Responding com.android.launcher3; crash-final пустой. Четыре XML содержат точный системный alertTitle Quickstep isn't responding. Остановка при подтверждении PIN в мастере: ни PIN setup completion, ни OS denial, ни HOME/screen-off/cold/reauth/throttle не засчитываются.

Подтверждённый дефект harness: pinned emulator-runner вводит KEYCODE_MENU82 сразу после sys.boot_completed (joblog23:51:02.443), пока HOME ещё проходит первоначальный переход и не имеет focused window. Не доказана общая неисправность Android/приложения или причина всех прежних ANR. Вместо этой action: собственный одноразовый KVM launcher на том же API35/default/x86_64/pixel2; до ввода ждёт два последовательных focused HOME после boot, сохраняет dumpsys и fail при любом обнаруженном ANR. Начальный synthetic key82 убран; wm dismiss-keyguard не вводит клавишу. Нет изменений gate/FLAG_SECURE/данных защиты. Процесс эмулятора и временный AVD завершаются в finally. Локального KVM нет, реальный запуск ожидает CI.

Новые5 readiness regressions (null focus, launcher ready, Full30 system ANR, app ANR, чужое окно): сначала отсутствующий API RED, затем GREEN; Python всего21/21, syntax warnings-as-errors/YAML parse PASS. Это проверка подготовки harness, не successful native Android. Production app остаётся1522dd7, его database35/lint/debug уже проверены; новый полный Android набор220 ещё должен подтвердить CI.

Следующий Full запускается один раз на исправленной подготовке среды. Не повтор старого Full вслепую. Import read APIs готовы, entry points/worker/delete выключены. Параллельно допустимы независимые обратимые шаги по очереди; активация внешнего удаления запрещена до отдельных Full/provider/device gates.

---

# Уточнение Full native QA после29

Full29 действительно установил APK: launcher/Room0/drawer/About/PIN settings/rotation/manual/wrong/correct PIN прошли; затем HOME вернулся без onStop и каталог остался открыт. Run failure, последующие security cases не выполнены. Новый checkpoint исправляет userLeaveHint и усиливает Full: PIN6 через первоначальную настройку → реальный отказ OS permissions без ложной блокировки → остальные security cases. Visual остаётся отдельным NONE-путём, не визуальной приёмкой Full. Python helpers16/16; фактический новый Full ещё ожидается.

---

# CI v2 — Arcanum
Утверждено владельцем 03.12.2026. Применяется после проверки новой конфигурации.

## Запуск
- Обычные коммиты в arcanum/** сохраняют код. Runner не выделяется, job skipped НЕ означает пройденные тесты.
- Последний коммит контрольной точки содержит один маркер: `[ci fast]`, `[ci integration]`, `[ci full]`, `[ci visual]`. Если маркеров несколько, приоритет full > integration > visual > fast.
- Fast по push проверяет компиляцию app (с транзитивными зависимостями) и все unit tests, но без lint/APK/эмулятора. Это безопасный default для пакетов из нескольких коммитов: не выводить список изменённых модулей только из последнего diff.
- Ручной workflow_dispatch поддерживает fast scope all/app/model/database/designsystem/storage/security; Integration и Full всегда all. Ручной выбор доступен после попадания этого workflow в default branch arcanum/develop. До этого использовать маркеры. GitHub-коннектор не поддерживает dispatch.
- PR к arcanum/develop (не draft) — Integration. Не дублировать без причины с push-маркером. Не принимать skipped job за доказательство успешного CI; перед объединением проверять фактический SHA и артефакты. Существующие правила защиты ветки не менять.
- Integration — полный набор unit tests, lintDebug, debug APK.
- Full — Integration + unsigned release APK, merged manifest/signature/privacy, реальный Android 35 emulator QA. Обязателен на границах безопасности, destructive file operations, перед релизом и после изменения runtime gate.
- Если несколько запусков ожидают один concurrency group, GitHub может заменить pending run. Не считать отменённые/пропущенные проверки успешными. Проверять нужный SHA, не плодить очередь.

## Рабочие контрольные точки
1. Фундамент и защита.
2. Импорт и файловые операции.
3. Медиатека, поиск и фильтрация.
4. Категории, коллекции, теги и люди.
5. Видео, метки и прогресс просмотра.
6. Фото и PDF.
7. Корзина, экспорт, хранилище.
8. Настройки и доводка.
9. Финальная приёмка и релиз.
Внутри этапа локальные проверки, частые сохранения без CI, Fast для группы изменений. Integration на выходе этапа, Full на указанных критических границах. При ожидании CI можно вести независимый код, не объединять неподтверждённые критические изменения. Work с локальным SDK выполняет проверки там; обычный чат использует Actions. Не работать одновременно в одной ветке.

## Производительность и доказательства
Сохраняются pin SHA Actions, JDK17, SDK35, build-tools35.0.0, кэш Gradle зависимостей; добавлен --build-cache, установка SDK только если нужные файлы отсутствуют. Не отключать TLS, тесты, privacy, lint или native QA в Full. Время оценивать по фактическим запускам; цели Fast 2–5, Integration 5–10 мин не гарантированы. Артефакты содержат tier/SHA/scope и статус до upload; окончательный статус сверять в Actions.
CI13 (fa90f82) build/tests/lint/debug/unsigned release/privacy успешны, native QA упал на некорректном XML до первого действия мастера. Добавлена ограниченная повторная попытка свежего XML с диагностикой. Не подавлять ANR/падения Arcanum. Native PIN, реальный сенсор и резервный системный способ входа всё ещё требуют проверки. Не считать этап3b2 полностью закрытым. CI14 Full (99e9c89) build/tests/lint/APK/privacy success, native QA failed on persistent Quickstep ANR at permissions wizard; separate runtime gate acceptance remains mandatory before enabling imports.

## CI Visual — визуальная приёмка отдельной группы экранов
Опциональный маркер `[ci visual]` (или manual tier visual после интеграции workflow в default branch). Только debug APK + реальный API35 emulator; без повторного полного набора unit tests/lint/release. Не заменяет Integration/Full. Не запускается автоматически при каждом коммите. Снимки и XML в docs/qa/visual артефакта arcanum-visual-SHA, review.txt означает сбор материалов, НЕ согласование дизайна.
Первый сценарий: существующий мастер NONE на чистом одноразовом GitHub-hosted emulator, настройки приватности, пустая медиатека, боковое меню, About. Скриншоты разрешаются и обратно запрещаются штатным переключателем в UI; сохранены FLAG_SECURE и gate, release/настройки по умолчанию не ослабляются. Запрещены личные файлы, секреты, adb run-as/инъекция preferences, снимки защищённых экранов. Проверка отклоняет неэмулятор/не CI. Защищённые экраны оцениваются отдельно на синтетических Compose fixtures, которые ещё предстоит добавить. Quickstep ANR может блокировать запуск, не подавлять ошибки. При сбое disposable runner не используется повторно.
На каждом готовом наборе экранов: сравнение фактических PNG с согласованным Axx; палитра, геометрия, переносы, обрезка, зоны касания, пустое/заполненное состояние, длинные имена, массовый выбор, ошибки. Отдельно размеры/ориентация/fontScale и ручной тест жестов на телефоне. Расхождения исправлять в общих Compose-компонентах, затем повторять только Visual для группы. Заполненный каталог и импортные экраны будут добавлены после реализации; сейчас сценарии не выполнялись, PNG не получены. Не объявлять автоматически пройденную сборку визуальной приёмкой.

## Актуальное применение на 04.12.2026
CI23 Fast: https://github.com/DomEnota-hub/VD/actions/runs/47202770316, SHA 6287b264fd6a7b8f01effc3641399ef2057a2ae8, job 144598644274, artifact 15774021217. XML: 183 tests, 0 failures/errors/skipped, 76 import tests (44 previous +32 new). Gradle 1m34s; 148 tasks, 69 executed,79 from cache. Scope all. Lint/APK/privacy/native QA intentionally skipped. No actual provider, worker, source deletion, physical device, or visual acceptance evidence.
CI18 Fast на 54957de: 151/151, Gradle 5m13s. Разница с Full не является сравнением одинакового объёма проверки. Visual подготовлен, но владелец отложил визуальную доводку: не запускать сейчас без необходимости. Функциональные Compose экраны продолжаем. Приоритет full > integration > visual > fast; Visual не заменяет тесты. Документальные коммиты без маркера не требуют runner. Тесты новых функций писать вместе с кодом; при баге добавлять регрессионный сценарий, проверять негативные пути/отмену/потерю прав. Fast на группе изменений, Integration при завершении этапа, Full до включения destructive operations и изменения gate, перед релизом. Не считать unit/Robolectric тесты подтверждением устройства. Порядок не меняет согласованные критерии приёмки FR/Axx.

## Ночное продолжение: native PIN QA перед wiring импорта
Сверены три актуальных документа и Макеты на Диске, ветка d1c35c6 и CI23 success. Локальная копия восстановлена из GitHub с проверкой blob SHA, без повторного наложения 3b2/3c1–3c6. Подготовлен реальный UI-сценарий PIN6/неверный/верный/ручная блокировка/rotation/HOME/screen-off/cold start/повторная авторизация/5 ошибок и сохранение ограничения после force-stop. Python selector tests8/8 и синтаксис проходят; это не результат Android-сценария. Full должен выполнить его на фактическом APK. В Visual PIN-сценарий не запускается; отдельная доводка по снимкам остаётся отложенной.
CI14 artifact15770425810 подтверждает android:id/alertTitle=Quickstep isn't responding, focus окна ANR com.android.launcher3; Arcanum RESUMED, crash-final пуст. Корневая причина зависания launcher не доказана, защиту не ослабляем. Для следующего сбоя добавлены all-buffer logcat, lastanr/window/meminfo. Никакие внешние delete/Activity import ingress не активированы.

## Изоляция Android unit test harness
В app Test.forkEvery=1: все классы выполняются, но в отдельных JVM. Смешанный legacy/native SQLite в одном worker воспроизводил Compose1.7.4 preflight AppNotIdle до тела теста; отдельный класс проходил. С изоляцией полный локальный набор192/192, lint и обе сборки прошли5m33s. Это не исключение тестов, scope all сохраняется. Следить за фактическим временем Fast/Full; не отменять изоляцию ради скорости без воспроизведения и доказательства стабильности.

## Native dispatcher: ошибка CI27 и проверка
CI27 Full: test/lint/debug/unsigned/privacy passed, Gradle15m19s. Emulator booted, Python QA не запускался: pinned emulator-runner исполняет script построчно, многострочный if/else получал expecting fi. Теперь script — одна команда python3 tools/ci_native_qa.py, внутри Python без shell формируется Full/Visual argv.13 Python tests; реальный gate по-прежнему требует нового Full. Не считать boot доказательством установки/запуска APK.

## UI dependency recovery (05.12.2026)
Run 47457760447: Build/Core/App/Lint passed; attempts 2 and 3 of UI failed all 36 tests in Robolectric MavenArtifactFetcher before test logic. First attempt also had Maven Central HTTP 429 on nativeruntime-dist-compat. UI now prepares the pinned API26/API35 instrumented SDK jars through Gradle's normal Maven Central/cache before running the unchanged suite, with bounded retries only for preparation. The test JVMs use that directory offline. Missing jars fail the job, not skip tests. Versions follow Robolectric 4.14.1 DefaultSdkProvider (revision i7). Only UI is rerun; no app sources, security policy, version or release dependencies are changed.

UI run 47495577716: local SDK preparation succeeded, 35/36 tests passed; the remaining photo import flow failed on the old text selector for the file source. Use stable semantics tags for file source and queue navigation; preserve the real image decode, action bar, secure window, lock, Room and file-integrity assertions. No tests removed.

## App dependency recovery (05.12.2026)
Run 47517176279 (CI145): Core passed; App 184 invocations, 153 failures all at Robolectric MavenArtifactFetcher before test logic. The SDK preparation previously applied only to UI. App and UI now share bounded preparation and run with the pinned local Robolectric SDK directory offline. Do not retry failed assertions or exclude tests. Retry only preparation; unavailable dependencies fail explicitly before executing the suite. No production changes. Retry App only; Core remains evidence for the unchanged core tree.

## Explicit import-preview scope (Preview.17)
[ci import-preview] or manual tier import-preview/all: release Build and existing release privacy/audit plus App selected import classes only (listed in tools/ci_stage.sh), shared SDK, UI-001 and host QA. For an explicitly requested narrow import-state iteration; no full Lint/Core/UI/emulator. Does not change [ci build], [ci preview], [ci app], [ci integration] or [ci full] coverage. Report exact scope and distinguish from full acceptance.
