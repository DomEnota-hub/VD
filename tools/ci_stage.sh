#!/usr/bin/env bash
# Independent checks. No emulator unless explicitly selected as manual Visual.
set -euo pipefail
stage="${1:?stage}"
tier="${2:?tier}"
scope="${3:-all}"
if [[ "$tier" != build ]]; then python3 tools/check_slider_policy.py; fi
gradle=(./gradlew --no-daemon --build-cache --parallel --max-workers=2)
prepare_robolectric_sdk() {
  # Resolve SDK jars once, before forking Robolectric's per-class JVMs.
  # Retry only dependency preparation; never retry or hide failing tests here.
  if [[ "${ARCANUM_SHARED_ROBOLECTRIC:-false}" == true ]]; then
    # The common job published pinned jars; Gradle verifies them before tests.
    return
  fi
  sdk_ready=false
  for attempt in 1 2 3; do
    if "${gradle[@]}" :app:prepareRobolectricSdk; then
      sdk_ready=true
      break
    fi
    if [[ "$attempt" != 3 ]]; then sleep "$((attempt * 15))"; fi
  done
  if [[ "$sdk_ready" != true ]]; then
    echo "::error::Robolectric SDK dependency preparation failed; Core/App/UI tests not executed"
    exit 1
  fi
}
case "$stage" in
  Build)
    if [[ "$tier" == build ]]; then
      # Private device iterations: only the installable release variant.
      # Do not change global lint configuration or explicit full acceptance.
      "${gradle[@]}" :app:assembleRelease -x :app:lintVitalRelease
    elif [[ "$tier" == resume ]]; then
      "${gradle[@]}" :app:assembleRelease
    else
      "${gradle[@]}" :app:assembleDebug :app:assembleRelease
    fi
    ;;
  Lint)
    "${gradle[@]}" lintDebug
    ;;
  Core)
    if [[ "$scope" != model ]]; then prepare_robolectric_sdk; fi
    local_sdk=(-ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true)
    case "$scope" in
      all) "${gradle[@]}" "${local_sdk[@]}" :core:model:test :core:database:testDebugUnitTest :core:storage:testDebugUnitTest :core:security:testDebugUnitTest :core:designsystem:testDebugUnitTest :core:pdf:testDebugUnitTest ;;
      model) "${gradle[@]}" :core:model:test ;;
      database|storage|security|designsystem|pdf) "${gradle[@]}" "${local_sdk[@]}" ":core:$scope:testDebugUnitTest" ;;
      *) echo "Invalid core scope: $scope" >&2; exit 2 ;;
    esac
    ;;
  App)
    prepare_robolectric_sdk
    "${gradle[@]}" -ParcanumTestSuite=logic -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest
    ;;
  UI)
    case "$scope" in
      all) suite=ui ;;
      import-ui) suite=ui-import ;;
      wake-ui) suite=ui-wake ;;
      *) echo "Invalid UI scope: $scope" >&2; exit 2 ;;
    esac
    prepare_robolectric_sdk
    "${gradle[@]}" "-ParcanumTestSuite=$suite" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest
    ;;
  Visual)
    test "$tier" = visual
    test "$GITHUB_EVENT_NAME" = workflow_dispatch
    "${gradle[@]}" :app:assembleDebug
    ;;
  *) echo "Invalid stage: $stage" >&2; exit 2 ;;
esac
