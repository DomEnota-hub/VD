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
