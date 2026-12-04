# Возобновляемый staging без второй полной копии

Полный локальный tests+model+lintDebug+assembleDebug BUILD SUCCESSFUL2m58s (283 задачи,39 выполнены).265/265,0 failures/errors/skipped; lint0 ошибок/22 предупреждения. Storage54/54 включает18 новых API26/35;16 сначала RED,2 concurrent-idempotence сохранены GREEN. Это seeded filesystem states/fake freeBytes budget, не Android process kill или настоящий полный диск/power-cut.

PrivateFileStore сериализует import, стабильный staging по canonical target name (id/id.bin один путь). Существующий префикс потоком сравнивается с источником перед append; два8KiB буфера, Long lengths. Место требуется только под остаток; готовая unpublished копия может завершиться без места под новую полную копию (metadata/Room ещё могут требовать место). Финальная повторная SHA/размер/fd.sync/rename/root+parent sync сохранены. Новый временный файл при обычной отмене очищается как раньше; прежний orphan при ошибке/отмене/недоступном или изменённом источнике сохраняется. Симлинки/необычные paths отклоняются. Не сканирует/не удаляет неизвестные старые random temp-файлы. STAGING_SOURCE_CONFLICT отдельный код без публикации/удаления источника. Schema2 не менялась.

Full36 на5968ca6: https://github.com/DomEnota-hub/VD/actions/runs/47263520234 failure на screen-off re-unlock.247 XML/0 ошибок, build13m2s/lint/APKs/privacy passed. Native actual: OS service non-exported denied(exit255), PIN6 onboarding+два отказа OS permissions без ложного lock, Room0/menu/About, rotation, manual/wrong/correct PIN, HOME/return и его повторный PIN прошли. Screen-off скрывает каталог, но после quick Dozing→Awake PIN не открывает UI. Лог sleep04:19:19.915/wake04:19:20.102 без нового MainActivity.onResume; экран locked, поле ввода пустое/active, crash/ANR не указаны как причина. Нельзя считать cold/reauth/throttle пройденными: не исполнялись после этой точки. Artifact15809050795: https://github.com/DomEnota-hub/VD/actions/runs/47263520234/artifacts/15809050795 .

Подтверждённый следующий дефект: screenOff ставит foreground=false, восстановление толькоonStart/onResume; quick screen cycle может их не дать. Нужна regression реальной Activity+power broadcasts без pause/resume: wake восстанавливает интерактивность, не авторизацию; background/stopped Activity не становится foreground от broadcast. До исправления новый Full не запускать. Этот промежуточный storage шаг — Fast; следующая critical gate группа — Full.

---

# Долговечность собственных каталогов

PrivateFileStore до публикации синхронизирует app-data и files/ при первом использовании; затем прежний порядок fd.sync → повторное чтение/SHA → rename → fsync private root. Ошибку parent sync нельзя считать готовой копией, повтор не пропускает проверку. Room onOpen дополнительно синхронизирует databases/ и его app-data parent после проверенной synchronous=EXTRA политики. Нет destructive migration/удаления источника.

Новые6 storage и2 database теста API26/35 используют настоящие POSIX permission faults, сначала падают без исправления, проходят с ним. Storage36 и database29 проходят вместе; chmod возвращается в finally, источник/сохранённая строка проверяются после восстановления. Это host filesystem/native SQLite, не аппаратный power-cut.

[Linux fsync: directory entry needs directory synchronization](https://man7.org/linux/man-pages/man2/fsync.2.html). Устройства/ФС Android требуют отдельной проверки Full/provider/обновления.

---

# Файловый компонент — контрольная точка 3a

Источник: ML PrivateFileStore/PrivateFileStoreTest, commit7f72377bd6c7be8d2264d8825a19350246047de5. ML не изменён.

## Реализовано
- Закрытый filesDir/private-media, безопасные ASCII-ID, запрет обхода пути, чужих URI и симлинков.
- Потоковые буферы8KiB, Long-счётчики, отменяемые циклы; ожидаемый размер необязателен.
- SHA256 входного потока и независимое повторное чтение временной копии. Размер/хэш должны совпасть до публикации.
- fd.sync файла, атомарный rename в той же директории, force каталога перед возвратом VerifiedFile(uri,sizeBytes,sha256).
- Защита от перезаписи ID с другими байтами. Повтор с теми же байтами проверяет существующий файл без второй физической копии, в том числе при отсутствии места для ещё одной копии.
- Консервативный резерв32MiB на текущую копию; повторная проверка свободного места по мере записи. Ошибки записи/проверки/отмены не удаляют источник; временная копия очищается.
- Явное удаление допускается только для собственного приватного пути; отсутствующий файл обрабатывается идемпотентно. Удаление внешнего источника вообще не входит в этот компонент.

## Проверки
22 теста на API26 и35 в Robolectric (11 сценариев на каждом): исходные байты/эталонная SHA256, повтор без свободного места, конфликт ID, traversal/чужой URI, symlink, отсутствующий источник, неверный размер, нехватка места, отмена, подмена временных байтов, идемпотентное удаление приватной копии.
Вместе с фундаментом31 тест; полный Gradle test/lint/assembleDebug/assembleRelease: BUILD SUCCESSFUL (51s). Lint storage0 errors /2 одинаковых UsableSpace warnings. Используется реальное свободное место, без принудительного вытеснения чужих кэшей.

## Что это ещё не означает
Это библиотечный компонент, пока не подключённый к импорту в UI. Устойчивая Room-очередь, авторизация, SAF/MediaStore, удаление исходника после фиксации каталога, восстановление после смерти процесса и проверяемый экспорт ещё впереди.
При ошибке sync каталога уже опубликованный файл может остаться сиротой; источник не удаляется. Следующий этап должен сверять такие состояния с журналом/очередью, не удаляя неизвестные оригиналы.
Robolectric использует файловую систему хоста; это не доказательство Android power-loss durability и не испытание файла>4GiB или библиотеки500GiB на физическом устройстве.

## Реальная граница повторной проверки (ночная точка после2a2e870)
PublishedVerificationTest добавляет8 проверок API26/35 поверх22 прежних: правильный SHA-256 abc, повреждение того же размера, усечение/исчезновение приватного файла, legacy storage name, недопустимые ID/size/hash, traversal/URI вместо имени и симлинк наружу. Используются настоящие PrivateFileStore.importFile/verifyPublished/verifyStorageName и тестовые файлы файловой системы; источник abc сохраняется. Не fake-ответ координатора.
Полный storage-модуль:30/30,0 failures/errors/skipped, BUILD SUCCESSFUL23s. В первом запуске исправлена опечатка объявления теста до успешного прогона; это не product regression/RED→GREEN. Production-код и APK этим дополнением не меняются. Совокупные XML с предыдущим полным прогоном192 дают200 тестов без ошибок, но новый единый общий прогон200 не запускался. Full27 проверяет неизменённый app-код2a2e870; Android/provider/физический файл>4GiB/нагрузка не подтверждены.
