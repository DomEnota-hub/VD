# 05.12.2026 — device-first iteration (owner decision; supersedes earlier mandatory CI gates for private previews)

Until the app is working on the owner's phone, ordinary development uses only [ci build] (or workflow_dispatch tier=build, scope=all, now default). One Build job assembles unsigned release only; no debug build, host QA, UI-001, lintVitalRelease, Lint/Core/App/UI, Robolectric SDK, emulator or post-build release audit. Plan only selects scope; Gradle's required compilation/packaging tasks remain. Plain checkpoints do not run Android jobs; PRs no longer trigger integration automatically; standalone UI policy is manual only. Explicit full/integration and other targeted tiers retain their previous test behavior and release audit; tests and production authorization, integrity checks, file operation guards remain unchanged.

Private device APK may be signed after successful exact-SHA Build without full CI: keep existing applicationId/key, verify artifact provenance, version, zipalign and signature/certificate locally; no secrets to CI. Mark it assembly-only, not fully accepted. Use disposable files; do not treat successful signing/assembly as security or functional acceptance. After real-device functionality is accepted, run full acceptance on the final candidate and resolve outstanding failures before final release. No automatic full runs during this phase. This explicit rule overrides previous five-green requirements for private iteration only.

---

# 05.12.2026 — Arcanum 0.1.0-preview.4 подписан, private device preview

Автоматическая приёмка: run 47434463760, exact 2b62b99165b20d90b491356f03fa177085d7045f — Build/Lint/Core/App PASS. Последующий UI-only run 47438486134 exact 5a3e04392d52d527fac9f5fd031cfe8e9f41bfed PASS, UI policy 47438486249 PASS. Сверен diff 2b62b991...5a3e043: изменены только host test classes/fixture, список UI test classes в app/build.gradle.kts и PROGRESS.md; production source, resources, dependencies, release packaging неизменны. Повторная сборка не выполнялась. Подписан именно ранее принятый unsigned release из Build artifact 15895167114, scope.txt SHA=2b62b991..., STAGE=Build, STATUS_BEFORE_UPLOAD=success.

Unsigned SHA256 da6d58ee1e72551aa2bc9f896d0e95633b04c2c725b7f05392b98f9dabf47b27, 36265242 bytes. Signed Arcanum-0.1.0-preview.4.apk SHA256 23bec4cc6f46d54724d487839e4c273702bf848582f449eca542bfff3e8d3e51, 36279218 bytes. Package com.domenota.arcanum, versionCode5, versionName 0.1.0-preview.4, minSdk26 target35, ABI arm64-v8a/armeabi-v7a/x86/x86_64. Использован прежний приватный ключ, сертификат RSA4096 SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, совпадает с предыдущими версиями. Trusted Android SDK Build Tools 35.0.0, archive SHA256 bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88. apksigner verify v2/v3 PASS, one signer; zipalign -c -P16 PASS. SHA256 каждого из 805 ZIP payload entries идентичен unsigned; CRC PASS; manifest package/version/no INTERNET/backup disabled PASS. Секреты не помещены в GitHub, CI, отчёты или артефакты. Подписанный APK передаётся приватно владельцу, не публичный релиз. Device acceptance остаётся открытой: update поверх preview.3 без uninstall, тестовые disposable files для фактического MOVE/SAF/MediaStore/фоновых операций/purge; нативная проверка не заменяется host CI. Полнота native third-party notices остаётся отдельной сверкой.

---

# Preview.1 подписан — 04.12.2026

Владелец явно разрешил на постоянной основе использование существующего ключа/паролей Арканума для подписания его APK в текущей облачной рабочей среде. Не переносить секреты в GitHub, CI, отчёты, сообщения или артефакты. Подпись выполняется только для подтверждённых сборок Арканума; не менять ключ, applicationId, доступ к исходным секретам. Секреты переданы непосредственно дочернему apksigner через ограниченные переменные окружения, без их вывода. Использованы ранее доступные локальные копии ключа и сертификата, исходные файлы не изменены. Android Build Tools 35.0.0 из предоставленного архива build-tools_r35_linux.zip, SHA256 bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88. Исходный CI64 success, SHA 07336335d640fac2e16b3befdb441b61589f6011, artifact15839708099, 403/403. Unsigned SHA256 8392ccac57e6d2dc0fe4cc3a7842711f54f108efd352fff77ba73fcb7e26a426. Signed Arcanum-0.1.0-preview.1.apk, 16445519 bytes, SHA256 6b2e42e06946941e00965db4d9405f4841529a1f231cc30b7aa0cf4f3969639b, versionCode2, applicationId com.domenota.arcanum, minSdk26 target35. apksigner verify v2/v3 PASS, one RSA4096 signer, certificate SHA256 05c361d2c4a3068711091e0e961c27290da0568f36ad875443ba8f18475a05ff, matches existing public PEM and recorded fingerprint. zipalign -c -P16 PASS, ZIP payload SHA256 per original entry identical, manifest no INTERNET, backup disabled. APK delivered for private preview, not published and not yet installed/accepted. No new build. Next signed build versionCode>=3, same certificate, update without uninstall. Manual device acceptance remains pending; use disposable small COPY samples, MOVE external deletion OFF, no unique originals or permanent library. No change to production code/CI.

---

# Локальная подпись частных тестовых сборок и будущего релиза

С 04.12.2026 пользовательская приёмка ведётся на постоянном release applicationId com.domenota.arcanum. Это private preview, не публикация. Integration/Full создают unsigned APK и выполняют privacy/signature проверки; только после успешных обязательных проверок готовить подписанный APK на доверенном компьютере. Сохранить исходный unsigned SHA256, SHA коммита, versionCode/versionName, SHA256 подписанного APK и публичный отпечаток сертификата в журнале передачи. Каждая новая передаваемая версия имеет versionCode строго больше последней переданной; текущий source code=1, 0.1.0, фактически подписанная/установленная версия пока не подтверждена. Не использовать debug .debug как постоянную медиатеку; если он уже установлен, это отдельное приложение, нельзя обновить его release APK. Перед удалением debug убедиться, что нет единственных копий файлов. Проверять update поверх предыдущей signed версии без потери базы/файлов; не менять ключ или applicationId, не делать uninstall. При несовпадении подписи остановиться. Пароль только интерактивно в доверенной локальной среде; CI/GitHub/чат не получают секреты. Подпись не выполнена в этом сеансе. До настоящей приёмки MOVE использовать исключительно одноразовые файлы, внешнее удаление пока OFF.

---

# Локальная подпись (будущий релиз)
В CI создаются debug test APK с временной стандартной debug-подписью и unsigned release APK без подписи. Это разные пакеты: com.domenota.arcanum.debug и com.domenota.arcanum. Debug APK не предназначен для постоянной пользовательской медиатеки: на другом runner может смениться debug-сертификат. Удаление приложения уничтожает закрытые данные.

1. На доверенном локальном компьютере выполнить ./gradlew --no-daemon assembleRelease.
2. Проверить checksum артефакта, applicationId, versionCode, release manifest и полный отчёт приёмки.
3. Выполнить zipalign -P 16 -f -v 4 app-release-unsigned.apk arcanum-aligned.apk.
4. Выполнить apksigner sign --ks /локальный/путь/arcanum-release.jks --ks-key-alias arcanum --out arcanum-release.apk arcanum-aligned.apk.
5. Пароль вводить только в интерактивный запрос apksigner; не задавать его в аргументах, скриптах, переменных CI или логах.
6. Выполнить apksigner verify --verbose --print-certs arcanum-release.apk и сверить сертификат с ранее проверенным доверенным сертификатом владельца.
7. Перед выпуском проверить обновление поверх предыдущей версии тем же ключом с сохранением файлов и каталога. Не удалять установленное приложение ради установки обновления.

Ключ, пароль и сертификат в рамках этой задачи не открываются. Команда подписи здесь — инструкция, подпись не выполнялась. Финальный релиз не публикуется до итоговой проверки.
