#!/usr/bin/env bash
# Explicit scope: never infer a complete stage from the final commit's diff.
set -euo pipefail
python3 tools/check_slider_policy.py
tier="${1:-preview}"
scope="${2:-all}"
mode="${3:-standalone}"
gradle=(./gradlew --no-daemon --build-cache --parallel --max-workers=2)
if [[ "$mode" != standalone && "$mode" != tests-only ]]; then
  echo "Unknown verification mode: $mode" >&2; exit 2
fi
if [[ "$tier" == build ]]; then
  test "$scope" = all
  "${gradle[@]}" :app:assembleDebug :app:assembleRelease lintDebug
  exit
fi
tasks=()
suite=all
build_apks=false
case "$tier" in
  fast)
    tasks=(:app:compileDebugKotlin)
    suite=logic
    case "$scope" in
      all) tasks+=(:core:model:test testDebugUnitTest) ;;
      app) tasks+=(:app:testDebugUnitTest) ;;
      model) tasks+=(:core:model:test) ;;
      database|designsystem|storage|security|pdf) tasks+=(":core:$scope:testDebugUnitTest") ;;
      *) echo "Unknown fast scope: $scope" >&2; exit 2 ;;
    esac
    ;;
  preview)
    test "$scope" = all
    tasks=(:core:model:test testDebugUnitTest)
    suite=logic
    build_apks=true
    ;;
  ui)
    tasks=(:app:testDebugUnitTest)
    case "$scope" in
      all) suite=ui ;;
      import-ui) suite=ui-import ;;
      wake-ui) suite=ui-wake ;;
      *) echo "Unknown UI scope: $scope" >&2; exit 2 ;;
    esac
    ;;
  integration|full)
    test "$scope" = all
    tasks=(:core:model:test testDebugUnitTest)
    build_apks=true
    ;;
  visual)
    test "$scope" = all
    tasks=(:app:assembleDebug)
    ;;
  *) echo "Unknown CI tier: $tier" >&2; exit 2 ;;
esac
printf 'Verification tier=%s scope=%s appSuite=%s\n' "$tier" "$scope" "$suite"
python3 -m unittest discover -s tools/tests -v
# Standalone use retains the build requirement. CI packages and checks privacy
# in earlier steps, then passes tests-only to avoid duplicate builds.
if "$build_apks" && [[ "$mode" == standalone ]]; then
  "${gradle[@]}" :app:assembleDebug :app:assembleRelease lintDebug
fi
"${gradle[@]}" "-ParcanumTestSuite=$suite" "${tasks[@]}"
