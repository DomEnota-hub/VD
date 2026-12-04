# Фоновый импорт: выбранная партия и реальный вход

Продолжение A05/A18/A19, без нового проектирования. Пока Full32 проверяет gate, допустимы независимые обратимые изменения ядра очереди; внешнее удаление выключено.

1. [x] Ограничить drain/recovery/claim/committed выбранной batchId. Старые незавершённые партии не должны начинаться от разрешения новой партии. Регрессии с настоящим Room, отдельно COPYING/COMMITTED другой партии, затем все прежние queue tests.
2. [x] Нехватка места должна приостанавливать выбранную партию, сохранять текущую ошибку/исходник и остальные QUEUED. Не превращать весь остаток в ошибки и не освобождать корзину. Повтор текущего файла только после явного действия.
3. Одноразовый process-local permit запуска связан с batchId и выдаётся только из авторизованного foreground UI после долговечного enqueue/подтверждения. Разблокировка UI и разрешение уже начатого импорта — разные состояния: A18 разрешает ему продолжаться после блокировки интерфейса. Потеря процесса не создаёт новый permit: очередь остаётся, пользователь входит и выбирает продолжение. Non-exported service, START_NOT_STICKY, никаких BOOT_COMPLETED автозапусков.
4. Foreground dataSync service с общим уведомлением без имён/URI, один consumer, bounded drain32. Учитывать отказ FGS start, OS timeout/onDestroy/cancel; завершённые checkpoints сохраняются, никаких автоматических source delete. Android35 onTimeout должен вовремя stopSelf, остаток восстанавливается после входа.
5. После native gate: ActivityResult SAF + существующий Inbox/GalleryPicker, явное подтверждение MOVE default/COPY; consume inbox только после enqueue. Не раскрывать metadata до gate и не повторять initial Share при rotation. Новые внешние intent filters — отдельная Full граница, не объявлять её пройденной по unit tests.
6. Настоящий progress panel A19 на главной и расширение: SQL summaries + bounded pages; ограничить частоту aggregate query, текущие chunk bytes отдельно; исходный неизвестный размер не показывать как0/100%. Пауза/продолжение/ошибки, low-space фактические числа, regrant, частичный результат/retained source. UI только после gate, уведомления без закрытого содержимого.
7. Локальные проверки малых групп → checkpoint/Fast; завершённый import stage Integration; реальный вход/service/security/privacy — Full. Provider/device: одноразовый >4GiB, отказ доступа, процесс/экран/фон, offline resume, без source deletion до отдельной приёмки.

Проверенные платформенные источники (04.12.2026):
- https://developer.android.com/develop/background-work/services/fgs/service-types#data-sync — import/export и local processing, тип/permissions; запрет запуска dataSync из BOOT_COMPLETED для target35.
- https://developer.android.com/develop/background-work/services/fgs/timeout — Android35 background budget, onTimeout/stopSelf; реальный OS timeout ещё не проверен.

Выбор foreground service сохраняет длительную потоковую операцию и ручное продолжение после перезапуска; WorkManager/автоповтор не должен обходить процессное разрешение на возобновление. Это техническая последовательность, не сокращение продуктового scope.

Шаги1–2:226 общий локальный набор/lint/debug green4m25s, scope4+space2 новых теста; подробности PROGRESS.md. Service/permit/UI ещё не реализованы.

Промежуточный шаг3: nonce helper и VM foreground gate готовы,14 targeted tests/debug green56s; process restart доказан только новой memory-instance в unit test, не Android death. App singleton/service не подключены. Следующее: non-exported service/operation lifecycle, затем gate/ingress/progress integration и полный набор/Full.

Шаг4 внутренний service подготовлен:243 полный локальный набор/lint/debug/unsigned/privacy PASS4m21s. UI entry ещё не подключён, OS FGS/type/timeout/grants не приняты. Перед UI: исправить подтверждённую ложную блокировку собственного permission dialog из Full33 attempt2; отдельная regression/Full. Orphan staging после process death остаётся следующим storage acceptance item, обычная timeout/cancel cleanup проверена.

Own-permission dependency: confirmed Full33 false-lock исправлен one-shot launch marker; old2 RED→GREEN, итоговые4 API26/35 permission cases с отдельным unfinished fixture. Полный247/lint/debug/unsigned/private manifest green3m23s. Следующий Full должен подтвердить service OS boundary + wizard/gate, затем storage process-death/ingress UI.
