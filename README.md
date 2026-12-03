# Arcanum

Нативная автономная Android-медиатека для фотографий, видео и PDF на Kotlin и Jetpack Compose.

## Состояние
03.12.2026: сохранены аудит и план; реализован начальный сборочный фундамент, базовая модель и Room-каталог. Полноценные импорт, защита, просмотрщики и организация ещё в разработке. Это ранняя тестовая сборка, не готовая медиатека.

Рабочая ветка: `arcanum/develop`. ML используется только для чтения.

- [План](docs/superpowers/plans/2026-12-03-arcanum.md)
- [Аудит компонентов ML](docs/AUDIT.md)
- [Матрица требований](docs/REQUIREMENTS.md)
- [Результаты проверок и типы APK](docs/VALIDATION.md)
- [Журнал и следующий шаг](docs/PROGRESS.md)
- [Локальная подпись](docs/LOCAL_SIGNING.md)

## Сборка
Требуются полный JDK17 и Android SDK API35 / build-tools35.0.0.

```sh
./gradlew --no-daemon :core:model:test testDebugUnitTest lintDebug assembleDebug assembleRelease
python3 tools/check_release.py app/build/outputs/apk/release/app-release-unsigned.apk
```

При явно настроенном прокси среды можно использовать `python3 tools/gradle_local.py` вместо `./gradlew`.
CI выполняет те же проверки и сохраняет debug test APK и unsigned release APK. Ключ подписи и пароли в GitHub/CI не передаются; release-подпись только локально.
