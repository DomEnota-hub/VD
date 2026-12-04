#!/usr/bin/env bash
# Independent checks. No emulator unless explicitly selected as manual Visual.
set -euo pipefail
python3 tools/check_slider_policy.py
stage="${1:?stage}"
tier="${2:?tier}"
scope="${3:-all}"
gradle=(./gradlew --no-daemon --build-cache --parallel --max-workers=2)
case "$stage" in
  Build)
    if [[ "$tier" == resume ]]; then
      "${gradle[@]}" :app:assembleRelease
    else
      "${gradle[@]}" :app:assembleDebug :app:assembleRelease
    fi
    ;;
  Lint)
    "${gradle[@]}" lintDebug
    ;;
  Core)
    case "$scope" in
      all) "${gradle[@]}" :core:model:test :core:database:testDebugUnitTest :core:storage:testDebugUnitTest :core:security:testDebugUnitTest :core:designsystem:testDebugUnitTest :core:pdf:testDebugUnitTest ;;
      model) "${gradle[@]}" :core:model:test ;;
      database|storage|security|designsystem|pdf) "${gradle[@]}" ":core:$scope:testDebugUnitTest" ;;
      *) echo "Invalid core scope: $scope" >&2; exit 2 ;;
    esac
    ;;
  App)
    "${gradle[@]}" -ParcanumTestSuite=logic :app:testDebugUnitTest
    ;;
  UI)
    case "$scope" in
      all) suite=ui ;;
      import-ui) suite=ui-import ;;
      wake-ui) suite=ui-wake ;;
      *) echo "Invalid UI scope: $scope" >&2; exit 2 ;;
    esac
    "${gradle[@]}" "-ParcanumTestSuite=$suite" :app:testDebugUnitTest
    ;;
  Visual)
    test "$tier" = visual
    test "$GITHUB_EVENT_NAME" = workflow_dispatch
    "${gradle[@]}" :app:assembleDebug
    ;;
  *) echo "Invalid stage: $stage" >&2; exit 2 ;;
esac
