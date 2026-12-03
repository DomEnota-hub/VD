# Application session перед внешними входами 3c8

Основа: A07/A18 (защита всего приложения, ручная/немедленная блокировка, холодный запуск), план import-safety-continuation. Не проектирование экранов заново.

## Наблюдение
Default SecurityViewModel создаёт свой AccessManager. Два стандартных ViewModelProvider дают независимые unlocked состояния; первая авторизация не видна второму контроллеру. Регрессионный тест с настоящим PBKDF2 на API26/35 падает. Это важно перед Share/новыми Activity: блокировка должна отзывать весь app-session.

## Изменение и проверки
- [x] ApplicationSecuritySessionTest: два настоящих default factory controller; вход первым → второй наблюдает общую сессию; ручная блокировка вторым → оба закрыты. Никаких поддельных biometric callbacks.
- [x] Отдельно: выбран15мин timeout, контроллер ушёл в фон и уничтожен (его coroutine timeout отменён). Сохранённая process-local сессия должна закрыться; не оставлять её бессрочно unlocked.
- [x] ArcanumApplication: lazy общий AccessManager и SetupStore, без открытия каталога до gate. SecurityViewModel default factory использует их; injected constructors тестов сохраняются.
- [x] onCleared закрывает сессию/ревокирует challenge/permit, отменяет transient jobs. Rotation сохраняет ViewModel и сессию; существующий MainActivityGateTest.recreation проверяет отсутствие ложного lock.
- [ ] Target RED→GREEN, затем app suite, lint/debug/unsigned release; Full на группе безопасности, не принимать один лишь Fast. Native gate/биометрия/provider/внешние entry points ещё требуют фактического QA.

Следом: единственный MainActivity route для внешнего импорта, opaque Inbox до авторизации, повторная проверка перед enqueue/read, manifest/launchers только после native gate, очередь/progress/regrant. Ни source delete, ни разрешение дубликатов не активировать этим изменением. Worker должен отдельно соблюдать политику явно авторизованной фоновой операции.

Регрессии4/4 воспроизведены до исправления наAPI26/35; затем4/4 и MainActivityGateTest3 прошли51s. Manifest singleTask обеспечивает один навигационный Activity/таймер перед будущим Share; это не добавляет intent filters и не читает входящие URI. Общий прогон и Full ещё требуются.
