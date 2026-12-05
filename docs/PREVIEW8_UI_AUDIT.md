# Preview.8 — статический аудит обратной связи и размеров
05.12.2026 · SHA 60afbc48c2b668a6da6880cc18ca20d715e5ac01
Область: все 88 Kotlin-файлов app/src/main; поиск вызовов AlertDialog/Dialog/Toast/Snackbar/NotificationManager, result/error/notice/message и ограничений размеров, затем чтение ключевых маршрутов. Не является native audit или доказательством всех runtime веток. Никаких изменений production source и CI run.

## Инвентарь результатов и ошибок
| Участок | Файл / ориентир | Текущее поведение | Предложение |
|---|---|---|---|
| Экспорт диагностики | MainActivity 269–271,377–379,461 | Модальный «Отчёт сохранён», ошибка сохранения, недоступен picker | Неблокирующее сообщение успеха/ошибки; не скрывать незавершённое действие |
| MOVE | MoveOwner 39–43; MainActivity 333,339,533,550,589–599; ImportQueueScreen 220–223 | Модальный результат/отказ, иногда карточка в очереди; повтор выбора с правом записи | Итог в очереди, короткое уведомление; необходимое действие остаётся доступным |
| Закладки | AnnotationHub 44,49,118 | Модальная ошибка загрузки/действия | Inline load/retry либо неблокирующий error |
| Продолжить цикл | LibraryBrowser 304 | Android Toast: все серии просмотрены или нет видео | Единый in-app feedback |
| Массовые операции | BulkActions 65–66,132 | Inline partial failure, счётчик удалённых/незавершённых | Краткий feedback и доступный подробный итог |
| Медиатека | LibraryBrowser 278,488–510 | Inline error, подтверждения trash/purge, undo | Не менять подтверждения; унифицировать feedback и undo |
| Корзина | TrashOptions 84,117,140,151–153 | Inline save/check/purge results | Feedback + persistent incomplete count |
| Журнал операций | OperationJournal 60,89,93,136,139 | Inline очистка/ошибка/результат | Feedback + обновлённый список; ошибки загрузки inline |
| Хранилище | CatalogSettings 173,177,186,192,245 | Inline размер очищенного кэша, статистика, ошибки | Feedback после действия; статистика остаётся inline |
| Метаданные | MetadataRefresh 90–97 | Inline повтор в очереди/ошибка | Feedback, состояние очереди сохраняется |
| Категории/теги/люди/коллекции | CatalogDirectoryScreen 143,274,315,338,394; DirectoryMerge; OrganizationScreen | Inline ошибки чтения/сохранения, подтверждения потери изменений и удаления | Ошибки полей inline; успех закрывает форму, при необходимости краткий feedback |
| Импорт/экспорт | ImportQueueScreen, ExportScreen, IncomingImportScreen, ImportRegrantScreen | Progress/status/failed/retained/skip/cancel/duplicate decisions | Сохранить progress и persistent outcomes, не превращать их в toast; унифицировать уведомления |
| PDF | PdfDocumentViewer 163,231; PdfViewerPanels 77,101,120,158 | Inline ошибки открытия/чтения/закладки; диалоги ввода и удаления | Inline/retry, подтверждения сохраняются |
| Фото/видео | ArcanumMediaViewer 224,317; MlViewerCore; SeekFeedbackState | Ошибка открытия/повтор, сведения, track/time dialogs, краткая обратная связь перемотки | Сохранить специфические overlays, унифицировать operation result без перекрытия controls |
| Фото человека, выбор материалов, нумерация | PersonPortrait 105; DirectoryMaterialPicker 79; SeriesNumbering 131 | Inline ошибки | Inline near action, no modal result |
| Сведения о сборке | AboutScreen 77 | Копирование в clipboard | Не дублировать системное clipboard feedback; при необходимости компактное сообщение |
| Безопасность | SecuritySettingsScreen, SecuritySurface, SecurityViewModel | Авторизация, ошибки/ограничения PIN, смена доступа | Не заменять security challenge или обязательные предупреждения transient feedback |
| Системные уведомления | ImportService 47–48, ExportService 32–33 | Foreground service channels | Сохранить системные уведомления фоновых операций |
| Разрешения и подтверждения | AdditionalSettings, DiagnosticScreen, MoveOwner, BulkActions, ImportQueueScreen, OperationJournal, LibraryBrowser, TrashOptions, CatalogDirectoryScreen, AnnotationHub, PdfViewerPanels | Input/choice/permission/irreversible confirmations | Не удалять как «уведомления результата» |

## Геометрия
- AssignmentDialog.kt: fixed max 560dp and weighted body; CatalogDirectoryScreen reuses for all directory editors; simple tag needs content wrap. AssignmentResults fixed 180dp is intentional for stable search geometry; do not remove wholesale.
- Review other bounded dialog bodies in GalleryPickerScreen (480), DirectoryMerge (160), PersonPortrait (300), CatalogDirectoryScreen cover grid (300), SeriesNumbering (230), ArcanumMediaViewer info (400), PdfViewerPanels (360/480/380/420/400), PdfDocumentViewer thumbs (520), LibraryFiltersSheet (680/180/240), GalleryViewerV10Chrome (bounded menus). Max-height alone is not proof of wasted space. Check actual measured geometry, keyboard, small screens and overflow.
- SecuritySettingsScreen and SecuritySurface: preserve keypad geometry and touch targets. Fullscreen ArcanumMediaViewer/PdfDocumentViewer, DirectoryMaterialPicker, player surfaces: intentional large viewports; investigate actual insets, not blindly compact.
- ArcanumEmptyState centering already UI-REV-058; trash bottom actions UI-REV-055. Drawer colors and logo UI-REV-060/061.
- Proposed general rule: simple forms fit content, long forms bounded scrolling, searchable assignment fixed result area only when needed; no unnecessary blank weighted space. Native check of every changed surface, both themes, IME, portrait/landscape where applicable.
