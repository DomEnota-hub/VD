# Закреплённая сборочная база
AGP 8.7.3 / Gradle 8.9 / Kotlin+Compose compiler 2.0.21, compileSdk/targetSdk 35, minSdk 26. JVM запуска Gradle 17, bytecode 17. Compose BOM 2024.10.00, Room 2.6.1+kapt, Paging 3.3.2, Lifecycle 2.8.7. Это сознательно стабильная исходная база ML, а не обещание последних версий.

Подтверждение совместимости AGP: https://developer.android.com/build/releases/agp-8-7-0-release-notes (API35, Gradle8.9, минимум JDK17). Room2.6.1: https://developer.android.com/jetpack/androidx/releases/room#2.6.1. Реальная совместимость подтверждается только сборкой и тестами VD.

PDF: MuPDF не добавлен — требуется AGPL или коммерческая лицензия (https://mupdf.readthedocs.io/en/latest/guide/using-with-android.html). Рассматривается PdfiumAndroidKt с Apache2, API24+: https://github.com/johngray1965/PdfiumAndroidKt и https://central.sonatype.com/artifact/io.legere/pdfiumandroid/1.0.33. Версия1.0.33 требует Kotlin2.2, поэтому не подключать без проверки/изолированной смены совместимого набора. Рендер, текстовый поиск, outline, password и 16KiB page compatibility должны быть проверены до выбора. На этом этапе движок ещё не подключён.

Gradle wrapper взят из ML; distribution SHA256 d725d707bfabd4dfdc958c624003b3c80accc03f7037b5122c4b1d0ef15cecab проверен при локальной загрузке. SDK и Gradle находятся вне VD и не коммитятся. Настройки прокси среды не в исходниках.

applicationId базы: com.domenota.arcanum; тестовые debug APK имеют суффикс .debug и не обновляют будущую release-установку. До первой локальной release-подписи сверить идентификатор и постоянный сертификат. Релизный ключ в этой задаче не читается.

## Physical PDF writer candidate (09.12.2026)
Apache-2.0 PDFBox-Android 2.0.27.0 with Bouncy Castle jdk15to18 1.87 (bcprov/bcpkix/bcutil explicitly selected). Sources: https://github.com/TomRoush/PdfBox-Android/tree/v2.0.27.0 ; https://pdfbox.apache.org/security.html ; https://central.sonatype.com/artifact/org.bouncycastle/bcprov-jdk15to18 . Only private staged snapshots, fail-closed page/catalog allowlists, independent PDFium verification. Candidate now connected to the journaled source-level replace/extract routes, but not qualified or released. Dependency/license/build and malformed-input isolation, recovery, database remap and device validation remain mandatory before acceptance. The release audit requires the exact resolved writer and three pinned Bouncy Castle artifacts in the packaged dependency inventory. No attachment extraction, no encryption rewrite. The dependency is not a security guarantee.
