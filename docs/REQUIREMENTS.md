# Матрица требований 1.0

Статус на старте: ни одна функция не реализована и не проверена. «Согласовано» описывает спецификацию, а не готовность кода. Подробные критерии — docs/reference/Требования к продукту.md.

| FR | Сценарий | Этап реализации | Автоматически / устройство | Статус |
|---|---|---|---|---|
| 01 | галерея/SAF/share, массовый выбор | 3,4 | URI grants, выбор / launcher и share | Не реализовано |
| 02 | move default, copy, отказ удаления | 3 | delete ordering / MediaStore confirmation | Не реализовано |
| 03 | bytes, поток, восстановление очереди | 3 | store:22 Robolectric tests API26/35; queue/reboot/>4GiB ещё не проверены | Частично: файловый компонент, без UI/очереди |
| 04 | сетка/лента/PDF, сохранение контекста | 4,7,8 | query/state / pinch, rotation | Не реализовано |
| 05 | боковое меню A04 | 2,10 | navigation / реальные gestures | Не реализовано |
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
| 16 | четыре режима защиты/изоляция | 3,10 | 36 policy-тестов API26/35; настоящий prompt/поверхности ещё не проверены | Частично: ядро, без UI-интеграции |
| 17 | storage/cache | 9 | unique counts/prune / ENOSPC | Не реализовано |
| 18 | onboarding/errors/queue states | 10 | state tests / реальный entry point | Не реализовано |
| 19 | русские словоформы | сквозное | plurals boundaries / font scale | Не реализовано |
| 20 | settings/permissions/log | 9,10 | defaults/log retention / permission revoke | Не реализовано |

## Общие ворота выпуска
- [ ] Отсутствует INTERNET в слитом release manifest.
- [ ] Backup исключён; приватные файлы не индексируются и не выдаются без явного share/export.
- [ ] Миграции/обновление с сохранением каталога и файлов.
- [ ] Данные сохраняются при сбоях импорта/экспорта и недостатке места.
- [ ] 100–500+ GiB, 50000+ записей, >4 GiB измерены на устройстве.
- [ ] Нет заглушек вместо обещанных функций.
- [ ] Подписываемый локально unsigned release, устанавливаемый debug test APK; итоговый релиз не опубликован.
