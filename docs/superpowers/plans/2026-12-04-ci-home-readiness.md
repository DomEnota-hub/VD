# Full30: готовность среды до ввода

Техническое продолжение без повторного проектирования.
1. [x] Сверить remote1522dd7/актуальные Drive docs/Макеты/CI v2.
2. [x] Разобрать system/XML/job logs: системный ANR до старта Arcanum, input82 до focused HOME. Сохранить точные timestamps и scope непроведённого QA.
3. [x] Readiness tests5: RED missing API → GREEN. Собственный KVM lifecycle, никаких touch/key до focused HOME, fail на ANR.21 Python tests/syntax/YAML green.
4. [ ] Малый checkpoint expected SHA, один Full; Сводка с SHA/run.
5. [ ] Получить фактический native outcome/артефакты. Gate не ослаблять, source deletion не включать; независимые queue steps допустимы.

Pinned runner source reviewed: https://github.com/ReactiveCircus/android-emulator-runner/blob/4c44018e59b437e86cdfc41da381398f93ed8808/src/emulator-manager.ts

Full32 outcome: helper timeout без установки APK; неверно выбран windows-only report. Исправление полного WindowManager report, регрессия RED→GREEN. Logs/220 XML/artifact подтверждены. Следующий Full — на этом исправлении и проверенной selected-batch/space группе.
