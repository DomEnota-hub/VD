# Матрица требований Arcanum 1.0

Актуально04.12.2026: функциональный код ed93f88434788c079a54dcd6f19efd2ce15d7c74 подтверждён локально361/361 +lint0errors/24warnings +debug APK. Аудит и машинный отчёт — docs/audits/2026-12-04-handoff.md. Проверки host/Robolectric не являются приёмкой телефона или нагрузки. Наличие маршрута, иконки или неработающей функции не означает реализацию.

| FR | Требование | Реализовано / подтверждено | Осталось / статус |
|---|---|---|---|
| 01 | Gallery/SAF/Share, массовый выбор | Адаптеры, selection, opaque inbox, подтверждение, launchers/manifest, история и regrant подключены; helper/Room tests входят в361 | Частично: actual Activity/FGS/provider/grant-lifetime и native импорт ещё принимаются |
| 02 | MOVE default / COPY / права удаления | MOVE default в диалоге, COPY; проверенная копия + SOURCE_RETAINED; source-removal journal v3 fail-closed | Частично: внешнее удаление выключено; MOVE не считается успешным перемещением при оставшемся оригинале |
| 03 | Потоки, проверка байтов, фон, восстановление | Stable staging,8KiB buffers/Long, prefix resume/SHA/fsync, durable queue/recovery, private FGS, scoped pause/resume/retry; storage68/Room/coordinator host tests | Частично: отмена остатка, скорость/ETA, grant cleanup, OS/provider/process-death/offline/>4ГБ/нехватка места на устройстве |
| 04 | Сетка2/3/4, лента, превью, контекст | Первый Room Paging browser, default3 и2/3/4; базовые фильтры/сортировка | Частично: иконки вместо миниатюр, лента/жесты/настройки/сохранение контекста и визуальная приёмка |
| 05 | Боковое меню A04 | Compose drawer/маршруты/Settings/About; Full40 фактический launcher/drawer/About на прежней базе | Частично: организация/статистика и новые маршруты не завершены; native после нового UI ещё требуется |
| 06 | Поиск/фильтры/сортировка A09 | Bound literal SQL по названию/оригиналу/описанию/категории/тегу; scope/kind/basic sorts; SQL regressions | Частично: Unicode е/ё/case, все поля/aliases/markers, AND/OR/NOT, расширенные фильтры/настройки/нагрузка |
| 07 | Информация/редактирование/массовые действия | Начальная карточка свойств, избранное, логическая корзина/restore | Частично: полноценная карточка/единый editor, bulk, нумерация серий/связи/предпросмотр |
| 08 | Категории/коллекции/сериалы | Базовые категории/теги/связи в Room | Частично: пользовательские экраны и полная модель коллекций/сериалов/иерархия не реализованы |
| 09 | Справочник тегов/псевдонимы/объединение | Базовые Room сущности и связи | Частично: UI/aliases/merge/подсказки/массовые действия |
| 10 | Люди/портреты/связи через метки | Требования сохранены | Не реализовано |
| 11 | Видео/метки/фрагменты | Проверенный ML выбран донором, без переноса лишнего загрузчика | Не реализовано: Media3 viewer/жесты/метки/прогресс/следующая серия |
| 12 | Фото/GIF/WebP/жесты | ML ZoomablePhoto adapted: real private bitmap/Fit/zoom/pan/tap/secure dialog, thumbnail320;6 native-graphics+1 UI/Room/service host tests | Частично: actual picker/устройство/визуальная приёмка ожидаются; multi-photo context/GIF/WebP animation/details/temporary rotation ещё не завершены |
| 13 | PDF/текст/закладки | PDF принимается как оригинальный файл импорта | Частично: локальный движок/просмотр/поиск/TOC/закладки ещё не реализованы |
| 14 | Избранное/продолжение | Избранное и начальный CONTINUE SQL/маршрут | Частично: позиции viewer,95%/ручной статус/эпизоды/PDF context не реализованы |
| 15 | Корзина/экспорт | Logical trash/restore/links/retention preview и copy-export integrity foundation; host tests в341/361 | Частично: stale undo generation, destination/queue/UI экспорта и политика конфликтов; physical purge и destructive MOVE выключены |
| 16 | PIN/биометрия/автоблокировка/приватность | Ядро/VM/Compose/Activity tests; Full40 на75d8f71: PIN6, denial, rotation, HOME/screen-off/cold/reauth/throttle/airplane PASS | Частично: сенсор/OS fallback/OEM recents/телефон; новый Share/FGS boundary ещё требует Full. Не ослаблять принятый gate |
| 17 | Статистика/очистка кэша | Catalog storage/trash SQL totals | Частично: реальные filesystem totals/UI/безопасная очистка восстановимого кэша |
| 18 | Onboarding/empty/errors/progress | Мастер/сохранение setup, SQL progress + compact/expanded queue, generic errors/LOW_SPACE, auth surfaces | Частично: все сценарии ошибок/недостатка места/частичного результата и полная UI приёмка |
| 19 | Русские словоформы/локализация | RU strings/plurals на реализованных экранах, граничные числительные тестируются | Частично: оставшиеся экраны/все счётчики/fontScale/визуальная приёмка |
| 20 | Настройки/права/журнал | Защита/таймер/приватность, setup/gallery permissions, durable import history | Частично: общие настройки, реальные permission management/grant cleanup, operation log30дней/filters/export/errors |

## Принятые автоматические базы

- Full40: https://github.com/DomEnota-hub/VD/actions/runs/47290705711,75d8f7163359a8957f9cb6272e2be984d1ba4a93,275/275 +lint/debug/unsigned/privacy/native Android35. Не проверял последующие Room v3 и новый ingress.
- Integration44 attempt2: https://github.com/DomEnota-hub/VD/actions/runs/47293714585,b805de4afe05d8b6a34422b6c65c735fffe96511,341/341 +lint/debug. Один повтор после HTTP429; release/privacy/native по tier пропущены.
- Локально ed93f88:361/361, schema3 bytes/hash совпали, lint/debug прошли11m36s. Дополнительно6 Activity и4 actual Paging regressions проходят отдельно;2 READ cases RED→GREEN. Полный новый ожидаемый набор371 ещё не выполнялся. Приоритет следующего checkpoint — PHOTO_VERTICAL.md. Новая release сборка и фактическая установка этого debug APK не заявляются.

## Открытые ворота выпуска

- [ ] Full после новых external entry/FGS/file-operation границ; сохранение прежних security сценариев.
- [ ] Реальный сенсор/резервный системный вход/телефон/OEM surfaces.
- [ ] Провайдеры, grant denial/regrant/lifetime, offline, restart/interruption/process-death/low-space и безопасные результаты.
- [ ] >4ГБ,100–500ГБ,50k+ записей, реальное потребление памяти/скорость/ETA.
- [ ] Обновление APK/миграции/файлы/связи на устройстве; release privacy и сохранение данных.
- [ ] Завершить обязательные функции без заглушек; соответствие A01–A20, принятые реальные скриншоты, обе ориентации/fontScale/жесты.
- [ ] Тестовый устанавливаемый debug APK и unsigned release для будущей локальной подписи; финальный release только после итоговой приёмки.

Ключ/пароли не читать; ML только для чтения; без INTERNET/сервера/аналитики/рекламы/полного backup. Матрица описывает фактическую частичную реализацию, а не сокращает согласованные требования.
