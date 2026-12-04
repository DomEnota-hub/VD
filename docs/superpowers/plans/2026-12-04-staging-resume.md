# Стабильный staging: продолжение текущего storage шага

1. [x] Воспроизвести orphan/место только под остаток/готовая копия без copy space/изменённый источник/симлинк/отмена/alias/concurrency.18 tests API26/35,16 RED.
2. [x] Stable canonical staging, import Mutex, потоковая сверка префикса до append. Сохранить прежние bytes при unknown/conflict, никаких scan-delete чужих/legacy temp. SHA/fd/root/parent sync и новые-cancel cleanup не ослаблять.
3. [x] Storage54 и общий265/lint/debug green. Не приёмка Android process death/power-cut/>4GiB.
4. [ ] Checkpoint/Fast и Сводка. Новый Full совместить со следующей подтверждённой runtime gate regression после Full36.
5. [ ] Быстрый screen-off/wake без onResume, затем UI ingress/progress и disposable provider acceptance. Source delete выключен.
