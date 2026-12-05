# Реальные Android-маршруты MOVE — подготовлены, не активированы

Добавлены AndroidMoveSources и MoveCompletion. Первая ограниченная применимость: MediaStore API30+ exact mounted images/video item URI, системный createDeleteRequest для одного проверенного файла; SAF local com.android.externalstorage.documents exact document URI, persisted READ+WRITE, FLAG_SUPPORTS_DELETE. Остальные провайдеры/старые API пока не поддержаны, запрещено угадывать URI или переходить к raw paths. Перед intent — повторная независимая private SHA/size, source SHA/size, metadata revision before/after (MediaStore generation/version), authorized foreground, durable journal. OS result correlated RESULT_OK + private reverify → atomic COMPLETED; canceled/false/unknown remain retained. System delete is not followed by resolver.delete. SAF provider true is documented result, not independently measured freed capacity. No atomic compare-delete across external mutations; minimize window and explicitly disclose. Journal one attempt per item, unknown never replayed. Backpressure already blocks next file in MOVE until prior unresolved outcome is cleared. Actual ActivityResult owner/foreground write regrant/confirmation, recovery and UI integration still needed. Do not enable until Full/provider/device acceptance. 4 new host tests ×2 APIs with actual Room/private bytes and synthetic source reader/OS result only. No actual provider deletion executed. Existing import picker remains read-only. Source references https://developer.android.com/reference/android/provider/MediaStore#createDeleteRequest(android.content.ContentResolver,java.util.Collection) and https://developer.android.com/reference/android/provider/DocumentsContract#deleteDocument(android.content.ContentResolver,android.net.Uri).

---

# Контрольная точка: журнал попыток (код, проверки ожидаются)

Room v3 добавляет source_removal_attempts и MIGRATION_2_3, не переписывает существующие данные. SourceRemovalDao — только persistence, без Android delete, без wiring в coordinator/Activity/service. Начало: SOURCE_RETAINED/SOURCE_DELETE_NOT_ENABLED, MOVE, READY, совпадающий committed active media и входные свежие fingerprints. Только один intent на item; при recovery REQUESTED становится UNKNOWN, поздний результат не заменяет terminal. REMOVED/RETAINED/UNKNOWN фиксируются отдельно; очередь и каталог не изменяются до согласованной reconciliation. Запись доказательств не проверяет реальные bytes, provider identity, READ/WRITE, live gate и consent — это обязанности будущего coordinator. Явный retry/unknown reconciliation, concurrent mutation locking, journal retention/cleanup, safe provider adapters, platform QA ещё нужны. Unique itemId deliberately prevents replay; FK RESTRICT protects queue history, future cleanup policy must account for it. Экспорт Room 3.json должен быть получен из compiler artifact следующего успешного CI; не угадывать identity hash. 9 DAO +1 migration tests API26/35 (20 запусков), прежний v1 fixture теперь проверяет переход 1→2→3. Пока не запускались. Не активировать внешнее удаление.

## Аудит донора ML (только чтение)
ML main 7f72377bd6c7be8d2264d8825a19350246047de5: data/privatevault/PrivateMediaOperations.kt — move persists privateSourceUri before cleanup, restore publishes then saves then removes private, delete removes private then row; useful ordering, but no durable attempt journal, verified outcome/reconciliation or same-byte conditional delete. PrivateFileStore.kt treats zero-row provider query as definitely missing and uses DownloadManager for certain authorities; do NOT transplant this into general MediaStore/SAF/Share deletion: absent, revoked access, unavailable volume and provider behavior are distinct. PrivateMoveSession.kt and data/catalog/FileBatch.kt — independent owner and sequential dedup/counts, cancellation propagation; reuse concept, not replace existing durable queue. ui/screens/TrashScreen.kt — selection + restore/delete confirmation; UI reference only, Arcanum uses logical trashedAt and retains links. DownloadCatalogRepository.kt uses transactional folder/favorite assignments; no direct replacement for Arcanum catalog. ML not modified. Export and trash execution require separate durable plans, not direct copy of ML restore/delete.

---

# Дополнение к воротам долговечности

До будущего удаления источник защищается также синхронизацией собственных parent-directory entries: app-data/files/private-media и databases/app-data. Только file fsync либо SQLite synchronous не доказывают сохранность имени вновь созданного контейнера. Ошибка sync остаётся ошибкой без удаления; новые8 fault regressions API26/35 проверяют отказ и восстановление. Аппаратный power-cut ещё не проверен. Внешнее удаление по-прежнему выключено, delete-attempt journal не реализован.

---

# Безопасное удаление исходника при MOVE — технический контракт 3c7

Статус: подготовка. В приложении **нет вызовов удаления внешних оригиналов**. TransferCoordinator заканчивает MOVE как SOURCE_RETAINED / SOURCE_DELETE_NOT_ENABLED. Дубликаты DUPLICATE_PENDING не разрешаются автоматически. Этот документ не активирует side effects и не закрывает FR02.

## Порядок
1. Явное подтверждение MOVE (значение по умолчанию A05), актуальная авторизация и отсутствие отмены/паузы/конфликта.
2. Потоковая запись приватного файла, Long размер, SHA-256 входа и повторного чтения копии; fd.sync + атомарное опубликование + sync родительского каталога. Ошибка оставляет оригинал.
3. Атомарная запись media + queue checkpoint в Room, синхронная долговечность каталога. Не путать возвращённый ID/успешную транзакцию с гарантией синхронизации накопителя. Конфигурация SQLite должна проверяться при каждом открытии. Дальнейшие запросы удаления запрещены при ошибке каталога.
4. Повторная проверка фактической приватной копии и текущего источника (SHA-256, Long размер, идентичность provider item). Изменение, недоступность, отсутствие разрешения и неподтверждённый дубликат сохраняют оригинал. Не доверять одному имени, размеру или старому хэшу из БД.
5. Сохранить долговечное намерение с уникальным attempt ID, source URI/identity, fingerprint и типом API **до** side effect/запуска системного UI. Затем проверка авторизации/отмены и согласия; пользовательский отказ не является ошибкой копирования.
6. Записать проверяемый результат отдельно от сохранения копии. Не сообщать «перемещено», когда оригинал сохранён либо результат неизвестен. Ошибка записи результата после side effect остаётся UNKNOWN на восстановлении; никакого автоматического повторного удаления.

Запись намерения/результата потребует отдельной миграции, тестов и wiring. Текущая схема v2 не содержит delete-attempt journal; нельзя изображать такую защиту одним временным флагом в памяти.

## Матрица Android и источников
| Источник / API | Что требуется перед удалением | Отказ / неопределённость |
|---|---|---|
| MediaStore26–28 | Отдельный WRITE_EXTERNAL_STORAGE для этого API; идентифицированный content URI, актуальное чтение и проверка копии/источника. Никакого удаления по raw path | Сейчас WRITE не запрашивается, оригинал остаётся |
| MediaStore29 | Права конкретного item; RecoverableSecurityException может предложить системное подтверждение. После подтверждения вновь проверяются байты/identity перед отдельной повторной попыткой | Отмена сохраняет оригинал; другая ошибка не трактуется как известный отказ без побочного эффекта |
| MediaStore30+ | createDeleteRequest для конкретного проверенного URI; собственное подтверждение MOVE и durable intent до запуска | PendingIntent выполняет удаление сам после согласия. Нельзя после RESULT_OK ещё раз вызвать resolver.delete. Потерянный callback — reconciliation, не replay |
| SAF | Явно предоставленное WRITE-полномочие для document URI и FLAG_SUPPORTS_DELETE; подтверждение MOVE, повторная проверка документа | READ, persistable READ, возможность открытия файла либо имя не дают права DELETE. deleteDocument=false/exception не означает успех |
| Share/временный URI | Текущий ingress получает только READ. Копирование допустимо при живом grant | Автоматическое удаление не допускается; для будущего перемещения запросить выбор того же документа с нужным правом через штатный SAF, без угадывания эквивалентного URI |

После ручной приёмки preview.7 владелец согласовал необязательное MANAGE_MEDIA (API31+) для сокращения системных запросов на уже подтверждённое перемещение. По-прежнему требуются точные MediaStore createWriteRequest и повторная проверка каждого исходника. MANAGE_EXTERNAL_STORAGE не добавляется без обоснованного отдельного маршрута; raw-path delete запрещён. Никакое разрешение не заменяет авторизацию. Для COPY write/delete не нужны. Не освобождать persisted grants, пока они нужны очереди/повтору; отдельный контроль жизненного цикла grants предстоит.

## Восстановление и границы API
- READY_TO_DELETE не является доказательством выполненной операции. DELETE_REQUESTED без долговечного результата после смерти процесса всегда требует reconciliation. Отмена ожидающего системного диалога не отменяет уже завершённый провайдером side effect.
- Проверка отсутствия URI должна различать реальное отсутствие, потерю READ, недоступный том/провайдер, null cursor и исключение. При недостатке доказательств UNKNOWN; приватная копия и каталог сохраняются.
- Между проверкой и системным подтверждением внешний источник может измениться. Android API не предоставляет общей атомарной операции «удали только если SHA-256 совпадает». Не обещать такой гарантии: минимальное окно, по одному item, повторная проверка где API допускает, тест конкурентного изменения. Нельзя считать долго хранящееся доказательство разрешением на удаление.
- Освобождение временных копий дубликатов — отдельная операция только над доказанными собственными файлами после согласования политики; не смешивать с удалением оригинала.

## Обязательная приёмка до активации
| Сценарий на одноразовых синтетических данных | Ожидаемый исход |
|---|---|
| MOVE выбран по умолчанию / COPY выбран явно | Диалог подтверждает фактический выбор, COPY никогда не запрашивает удаление |
| Реальный файл >4GiB, достаточно места для источника и приватной копии | Потоковая обработка, совпадение SHA-256, Long bytes; оригинал удаляется только после доказанного commit и согласия |
| Отказ READ/WRITE/system delete, частичный доступ Android14 | Сохранить очередь и оригинал, повторный grant без обхода gate |
| Смерть процесса в COPYING/после VERIFIED/после commit/во время system UI/после delete до result commit | Восстановление со стабильным ID; неизвестный delete не повторять автоматически |
| Источник или приватная копия изменены после импорта | Не удалять источник; ошибка/конфликт с сохранением всех доступных данных |
| Пауза, отмена, screen-off, фон и возврат из SAF | Авторизация и безопасная граница текущего файла соблюдаются |
| Отсутствующий том/провайдер, null cursor, исключение post-query | Не выдавать за подтверждённое удаление |
| Авиарежим, прерывание и возобновление | Работает полностью локально, без сети и потери завершённых файлов |

Эти provider/device/нагрузочные сценарии пока не проведены. Unit/Robolectric тесты, успешная компиляция и пустой каталог их не заменяют. Full обязателен до активации; биометрия/системный fallback и аппаратная проверка остаются отдельными воротами.

## Источники платформы
- [Android: shared media, removal and consent](https://developer.android.com/training/data-storage/shared/media#remove-item)
- [MediaStore.createDeleteRequest](https://developer.android.com/reference/android/provider/MediaStore#createDeleteRequest(android.content.ContentResolver,java.util.Collection%3Candroid.net.Uri%3E))
- [DocumentsContract.deleteDocument](https://developer.android.com/reference/android/provider/DocumentsContract#deleteDocument(android.content.ContentResolver,android.net.Uri))
- [SQLite synchronous and durability](https://www.sqlite.org/pragma.html#pragma_synchronous)
- [Android SQLite connection/WAL behavior](https://developer.android.com/reference/android/database/sqlite/SQLiteDatabase#enableWriteAheadLogging())
