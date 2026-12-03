# Продолжение текущего шага: durable parents и быстрый HOME

Продуктовые согласования не меняются. Техническая зависимость перед подключением внешнего импорта: закрыть воспроизведённый Full29 gate и недостающую долговечность собственных parent entries.

1. [x] Воспроизвести permission-fault parent durability: storage6/database2 RED; добавить fsync owned parents, GREEN с восстановлением без потери источника/каталога.
2. [x] Разобрать system log Full29: quick HOME pause/resume без onStop. Добавить реальную Activity регрессию userLeaveHint/no-stop RED, исправить callback, GREEN5 включая no-hint pause/rotation.
3. [x] Подготовить Full PIN6 onboarding + настоящий OS permission denial;16 Python tests, синтаксис warnings-as-errors. Это подготовка, не Android pass.
4. [x] Полный локальный набор214/214/lint0 ошибок/debug/unsigned/privacy,3m43s. Сохранение через expected SHA, один [ci full], затем Сводка.
5. [ ] Получить действительный Full native outcome и XML/логи. Только после подтверждения gate продолжать wiring из import-safety-continuation. Delete не включать.

Android callback: https://developer.android.com/reference/android/app/Activity#onUserLeaveHint()
fsync directory: https://man7.org/linux/man-pages/man2/fsync.2.html
