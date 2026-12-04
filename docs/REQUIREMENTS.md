# Матрица требований 1.0

Состояние ночного продолжения2/2:265 локальных проверок, native gate ещё открыт: реализация частичная. «Согласовано» описывает спецификацию, а не готовность кода. Пустые разделы не считаются реализацией функций. Подробные критерии — docs/reference/Требования к продукту.md.

| FR | Сценарий | Этап реализации | Автоматически / устройство | Статус |
|---|---|---|---|---|
| 01 | галерея/SAF/share, массовый выбор | 3,4 | CI23: source/picker/Inbox tests; реальные entry points, providers и regrant ещё не подключены | Частично: адаптеры/Compose picker и подтверждение, без установленного ingress |
| 02 | move default, copy, отказ удаления | 3 | Диалог MOVE default/COPY, MOVE заканчивается SOURCE_RETAINED; docs/SOURCE_REMOVAL.md | Частично: безопасное сохранение исходника; delete не активирован, Full/provider QA предстоит |
| 03 | bytes, поток, восстановление очереди | 3 | Storage54/database35/coordinator32 в локальном226; выбранная партия/LOW_SPACE и parent durability; реальные interruption/provider/>4GiB предстоят | Частично: store, Room v2/миграция, coordinator/recovery; внутренний foreground service проверен host, UI/progress/regrant и реальная process-death/provider приёмка и UI/progress/regrant предстоят |
| 04 | сетка/лента/PDF, сохранение контекста | 4,7,8 | query/state / pinch, rotation | Не реализовано |
| 05 | боковое меню A04 | 2,10 | Full29 реальный launcher/drawer/About пройдены; HOME gate failure исправлен локально, ожидает Full | Частично: drawer/маршруты/Settings/About; многие разделы пока пустые |
| 06 | поиск по всем полям, filters/sort | 4 | AND/OR/NOT, е/ё / 50000 записей | Не реализовано |
| 07 | info/edit/bulk/series | 5 | transactions / формы и отмена | Не реализовано |
| 08 | категории/коллекции/сериалы | 5,6 | graph/links/order / переходы | Не реализовано |
| 09 | теги/aliases/merge | 5 | normalization/merge / UI | Не реализовано |
| 10 | люди/портреты/производные связи | 5,6 | relation counts / UI | Не реализовано |
| 11 | видео/метки/фрагменты | 6 | marker/time rules / реальный playback | Не реализовано |
| 12 | photo gestures/GIF/WebP | 7 | paging/decode / gestures/large image | Не реализовано |
| 13 | PDF/text/search/outline/bookmarks | 8 | document fixtures / large/password/scanned | Не реализовано |
| 14 | favourites/resume/next episode | 5–8 | progress/ordering / lifecycle | Не реализовано |
| 15 | trash/restore/export | 9 | cutoff/hash/fault injection / SAF | Не реализовано |
| 16 | четыре режима защиты/изоляция | 3,10 | Ядро/VM/Compose,5 MainActivity+4 permission Activity+6 default session host cases; Full33:226 tests, actual own-permission false lock исправлен локально; native/биометрия/OEM не приняты | Частично: UI-интеграция есть, native/device/fallback/privacy приёмка открыта |
| 17 | storage/cache | 9 | unique counts/prune / ENOSPC | Не реализовано |
| 18 | onboarding/errors/queue states | 10 | SetupStore/SecuritySurface, SQL progress/pages и LOW_SPACE pause tests; реальные UI/queue сценарии предстоят | Частично: мастер/защита, остальные error/progress сценарии не завершены |
| 19 | русские словоформы | сквозное | Границы счётчиков/локаль тестируются, импортные ресурсы RU; font scale и полная визуальная приёмка предстоят | Частично: реализованные экраны на русском; весь продукт не завершён |
| 20 | settings/permissions/log | 9,10 | Защита/таймер/приватность и setup permissions есть в коде; native revoke/системные диалоги не приняты | Частично: security settings; журнал и общие настройки не реализованы |

## Общие ворота выпуска
- [ ] Отсутствует INTERNET в слитом release manifest.
- [ ] Backup исключён; приватные файлы не индексируются и не выдаются без явного share/export.
- [ ] Миграции/обновление с сохранением каталога и файлов.
- [ ] Данные сохраняются при сбоях импорта/экспорта и недостатке места.
- [ ] 100–500+ GiB, 50000+ записей, >4 GiB измерены на устройстве.
- [ ] Нет заглушек вместо обещанных функций.
- [ ] Подписываемый локально unsigned release, устанавливаемый debug test APK; итоговый релиз не опубликован.

## Границы доказательств
- CI23 Fast: 183/183, включает76 import tests. Локальный исходный checkpoint повторно подтвердил183/183 (8m27s после восстановления среды).
- CI25 Full на936fe5e остановился в lint GalleryPickerScreen ProduceStateDoesNotAssignValue, до APK/privacy/emulator. Подготовленное расширение PIN QA пока не выполнилось. Skipped не успех.
- Дополнительные тесты MainActivityGateTest (3) используют настоящие Activity/AccessManager/SetupStore/Room; CatalogDurabilityTest (6) — native SQLite и дисковый journal в Robolectric. Это не физическое устройство, не power-cut и не реальный файл5GiB. Совместный локальный прогон192/192, lint0errors и обе сборки прошли; повторный Full с native QA ещё требуется.
- Визуальная доводка отложена, свежих принятых PNG нет. Файл >4GiB, 100–500GiB/50000 записей и восстановление после аппаратного сбоя не измерены.

## Проверка после shared-session
Полный локальный прогон204/204, lint и обе сборки прошли3m12s; release privacy/unsigned проверены.4 новых app-session регрессии воспроизведены RED→GREEN. CI27 подтвердил192/192 предыдущего app-кода2a2e870, но native QA не стартовал из-за построчного shell dispatch. Новый Full обязателен; FR16 не закрыт. Внешние входы импорта и delete ещё выключены.
