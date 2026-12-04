# Остановка по лимиту — 04.12.2026, ночная сессия 2/2

Рабочая ветка arcanum/security-ui-prep. Последняя проверенная функциональная группа: 184ab693c62e4729fc369c5498b57f69c71fa193 (stable staging resume).
Fast №37 завершён success: https://github.com/DomEnota-hub/VD/actions/runs/47267436954 . Native/privacy/release шаги в Fast пропущены согласно CI v2; это не Full.

Локальная предыдущая группа: 265 тестов, 0 failures/errors/skipped, lintDebug 0 ошибок/22 предупреждения, assembleDebug успешен. Full №36 на 5968ca64d0a10ecdf892fa34c541183ebe283b26: build/tests247/lint/APK/privacy прошли; native сценарии дошли до screen-off и остановились. Реальный отказ внешнему запуску ImportService, onboarding PIN+отказ двух OS разрешений, rotation/manual/wrong/correct PIN, HOME/return прошли. Screen-off скрывает каталог, но после быстрого wake без lifecycle pause/resume ввод PIN остаётся заблокирован. Последующие cold/reauth/throttle не выполнены.
https://github.com/DomEnota-hub/VD/actions/runs/47263520234

## Сохранённая воспроизводящая регрессия

MainActivityWakeGateTest.kt.txt — исходник ещё RED, намеренно хранится вне test source set; не является исправлением и не выключает существующий gate. В этой контрольной точке production код не меняется. После возобновления перенести его в app/src/test/java/com/domenota/arcanum/MainActivityWakeGateTest.kt перед исправлением.

Запуск :app:testDebugUnitTest --tests com.domenota.arcanum.MainActivityWakeGateTest на текущем production коде: 6 tests, 4 failures, 0 errors/skipped, 1m1s. API26 и API35:
- quickWakeWithoutPauseOrResumeRestoresPinInputButNotAuthorization: RED на foreground readiness (строка104);
- wakeBehindDeviceKeyguardWaitsForUserPresentAndStillRequiresAppPin: RED на USER_PRESENT readiness (строка120);
- powerBroadcastCannotPromoteStoppedActivityEvenDuringUnlockedGrace: PASS на обеих API.
Первый технический запуск не компилировался из-за suspend write в fixture; fixture исправлен, приведённый выше результат — полноценный запуск шести тестов. Симулированные системные broadcasts и Power/Keyguard shadow — host regression, не реальное устройство.

Причина: screenOff переводит SecurityViewModel.foreground=false, а восстановление сейчас привязано к onStart/onResume. Full36 зафиксировал Dozing→Awake без этих callback. Ввод PIN требует foreground, хотя Activity уже видима. Авторизация не раскрывается.

## Точный следующий шаг

1. Восстановить сохранённый test source и внести минимальное восстановление готовности ввода при SCREEN_ON/USER_PRESENT/возвращении window focus. Требовать RESUMED + window focus + interactive + снятый системный keyguard. Только foreground readiness: PIN Arcanum остаётся обязательным; остановленную Activity broadcast не должен продвигать.
2. Получить GREEN всех шести регрессий, затем штатные tests/model/lint/debug/unsigned/privacy. Не ослаблять Full и не добавлять искусственную задержку quick sleep для обхода бага.
3. Проверенный отдельный коммит, один обоснованный Full согласно docs/CI_WORKFLOW.md, изучить actual UI/log/XML; оставшиеся native сценарии не считать пройденными заранее.
4. Продолжить связку реального входа импорта с очередью/ImportService и прогрессом по согласованному плану. Внешнее удаление остаётся выключенным до отдельного durable delete journal, Full и QA на одноразовом >4ГБ/offline/denial/interruption.

Новый этап, сборка и Full после сигнала11% не запускались; уже завершившийся Fast не отменялся. Реальное устройство, визуальная приёмка и >4ГБ не проверены. ML, ключ и пароли не трогались; подписи/публикации нет. Автоматического возобновления нет.
