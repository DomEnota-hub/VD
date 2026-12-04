#!/usr/bin/env bash
# Explicit scope: never infer a complete stage from the final commit's diff.
set -euo pipefail
python3 -m unittest discover -s tools/tests -v
tier="${1:-integration}"
scope="${2:-all}"
tasks=()
case "$tier" in
  fast)
    tasks=(:app:compileDebugKotlin)
    case "$scope" in
      all) tasks+=(:core:model:test testDebugUnitTest) ;;
      app) tasks+=(:app:testDebugUnitTest) ;;
      model) tasks+=(:core:model:test) ;;
      database|designsystem|storage|security) tasks+=(":core:$scope:testDebugUnitTest") ;;
      *) echo "Unknown fast scope: $scope" >&2; exit 2 ;;
    esac
    ;;
  integration) tasks=(:core:model:test testDebugUnitTest lintDebug assembleDebug assembleRelease) ;;
  full) tasks=(:core:model:test testDebugUnitTest lintDebug assembleDebug assembleRelease) ;;
  visual) tasks=(:app:assembleDebug) ;;
  *) echo "Unknown CI tier: $tier" >&2; exit 2 ;;
esac
printf 'Verification tier=%s scope=%s\n' "$tier" "$scope"
# Use Gradle's task cache in addition to the existing dependency cache.
./gradlew --no-daemon --build-cache "${tasks[@]}"
