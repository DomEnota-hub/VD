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
    elif [[ "$tier" == resume || "$tier" == import-preview || "$tier" == documents-preview || "$tier" == people-preview || "$tier" == people-ui-retry || "$tier" == playback-import || "$tier" == pdf-edit-preview || "$tier" == device-fixes || "$tier" == pdf-catalog || "$tier" == pdf-handles || "$tier" == catalog-controls || "$tier" == library-ui-fixes || "$tier" == source-links || "$tier" == source-links-ui || "$tier" == maintenance-110 || "$tier" == maintenance-110-retry || "$tier" == integrity-preview ]]; then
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
    if [[ "$tier" == maintenance-110-retry ]]; then
      "${gradle[@]}" "${local_sdk[@]}" :core:database:testDebugUnitTest --tests com.domenota.arcanum.database.SmartCollectionsTest
      exit 0
    fi
    if [[ "$tier" == maintenance-110 ]]; then
      "${gradle[@]}" "${local_sdk[@]}" :core:database:testDebugUnitTest --tests com.domenota.arcanum.database.SmartCollectionsTest --tests com.domenota.arcanum.database.LibraryQueryTest --tests com.domenota.arcanum.database.ImportDaoTest --tests com.domenota.arcanum.database.ImportProgressTest :core:security:testDebugUnitTest --tests com.domenota.arcanum.security.AccessManagerTest
      exit 0
    fi
    if [[ "$tier" == source-links ]]; then
      "${gradle[@]}" "${local_sdk[@]}" :core:database:testDebugUnitTest --tests com.domenota.arcanum.database.MaterialLinksTest --tests com.domenota.arcanum.database.MaterialLinkRulesTest --tests com.domenota.arcanum.database.ImportDaoTest --tests com.domenota.arcanum.database.SmartCollectionsTest --tests com.domenota.arcanum.database.PdfRewriteDaoTest --tests com.domenota.arcanum.database.CatalogDatabaseTest --tests 'com.domenota.arcanum.database.*MigrationTest'
      exit 0
    fi
    if [[ "$tier" == pdf-catalog ]]; then
      "${gradle[@]}" "${local_sdk[@]}" :core:database:testDebugUnitTest --tests com.domenota.arcanum.database.PdfPresentationMigrationTest --tests com.domenota.arcanum.database.PdfReadingMigrationTest --tests com.domenota.arcanum.database.CatalogDatabaseTest --tests com.domenota.arcanum.database.LibraryQueryTest --tests com.domenota.arcanum.database.PersonExtrasMigrationTest --tests com.domenota.arcanum.database.ImportMigrationTest --tests com.domenota.arcanum.database.SourceRemovalMigrationTest --tests com.domenota.arcanum.database.CatalogFeatureMigrationTest --tests com.domenota.arcanum.database.PrivateRemovalMigrationTest --tests com.domenota.arcanum.database.CycleMigrationTest --tests com.domenota.arcanum.database.LibraryPagingTest --tests com.domenota.arcanum.database.SmartCollectionsTest --tests com.domenota.arcanum.database.PdfRewriteDaoTest \
        :core:storage:testDebugUnitTest --tests com.domenota.arcanum.storage.PdfReplacementJournalTest \
        :core:pdf:testDebugUnitTest --tests com.domenota.arcanum.pdf.PdfObjectWriterTest
      exit 0
    fi
    if [[ "$tier" == pdf-edit-preview ]]; then
      "${gradle[@]}" "${local_sdk[@]}" :core:database:testDebugUnitTest --tests com.domenota.arcanum.database.PdfPresentationMigrationTest --tests com.domenota.arcanum.database.PdfReadingMigrationTest --tests com.domenota.arcanum.database.PersonExtrasMigrationTest --tests com.domenota.arcanum.database.ImportMigrationTest --tests com.domenota.arcanum.database.SourceRemovalMigrationTest --tests com.domenota.arcanum.database.CatalogFeatureMigrationTest --tests com.domenota.arcanum.database.PrivateRemovalMigrationTest --tests com.domenota.arcanum.database.CycleMigrationTest
      exit 0
    fi
    if [[ "$tier" == playback-import ]]; then
      "${gradle[@]}" "${local_sdk[@]}" :core:database:testDebugUnitTest --tests com.domenota.arcanum.database.ImportDaoTest --tests com.domenota.arcanum.database.PersonExtrasTest --tests com.domenota.arcanum.database.ImportProgressTest
      exit 0
    fi
    if [[ "$tier" == people-preview ]]; then
      "${gradle[@]}" "${local_sdk[@]}" :core:database:testDebugUnitTest
      exit 0
    fi
    case "$scope" in
      all) "${gradle[@]}" "${local_sdk[@]}" :core:model:test :core:database:testDebugUnitTest :core:storage:testDebugUnitTest :core:security:testDebugUnitTest :core:designsystem:testDebugUnitTest :core:pdf:testDebugUnitTest ;;
      model) "${gradle[@]}" :core:model:test ;;
      database|storage|security|designsystem|pdf) "${gradle[@]}" "${local_sdk[@]}" ":core:$scope:testDebugUnitTest" ;;
      *) echo "Invalid core scope: $scope" >&2; exit 2 ;;
    esac
    ;;
  App)
    prepare_robolectric_sdk
    if [[ "$tier" == integrity-preview ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest --tests com.domenota.arcanum.VideoIntegrityTest --tests com.domenota.arcanum.AssignmentDialogLayoutTest --tests com.domenota.arcanum.ImportServiceTest
    elif [[ "$tier" == maintenance-110 ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest \
        --tests com.domenota.arcanum.SecurityViewModelTest \
        --tests com.domenota.arcanum.SecurityPolicyTest \
        --tests com.domenota.arcanum.MainActivityGateTest \
        --tests com.domenota.arcanum.MainActivityPermissionGateTest \
        --tests com.domenota.arcanum.MainActivityImportGateTest \
        --tests com.domenota.arcanum.AssignmentDialogLayoutTest \
        --tests com.domenota.arcanum.ImportAutoTagSelectionTest \
        --tests com.domenota.arcanum.ImportResultDetailsTest \
        --tests com.domenota.arcanum.ImportServiceTest \
        --tests com.domenota.arcanum.TransferCoordinatorTest \
        --tests com.domenota.arcanum.DiagnosticJournalTest \
        --tests com.domenota.arcanum.DiagnosticReportTest \
        --tests com.domenota.arcanum.PrivatePhotosTest \
        --tests com.domenota.arcanum.Preview14PolicyTest
    elif [[ "$tier" == pdf-catalog ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest --tests com.domenota.arcanum.PdfViewportTest --tests com.domenota.arcanum.AssignmentDialogLayoutTest --tests com.domenota.arcanum.ImportAutoTagSelectionTest --tests com.domenota.arcanum.ImportIngressTest --tests com.domenota.arcanum.ImportSourcesTest --tests com.domenota.arcanum.PrivatePhotosTest --tests com.domenota.arcanum.PdfDocumentPreferencesTest --tests com.domenota.arcanum.GalleryScrollProgressTest --tests com.domenota.arcanum.ThumbnailRequestLocksTest --tests com.domenota.arcanum.PdfPhysicalEditPlanTest --tests com.domenota.arcanum.PdfPageOutputVerificationTest --tests com.domenota.arcanum.PdfCropRoutingUiTest --tests com.domenota.arcanum.PdfReaderToolbarsTest --tests com.domenota.arcanum.CatalogRuleControlsTest --tests com.domenota.arcanum.PdfStagingCleanupTest
    elif [[ "$tier" == source-links || "$tier" == source-links-ui ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest --tests com.domenota.arcanum.BulkLinkControlsTest --tests com.domenota.arcanum.ImportAutoTagSelectionTest --tests com.domenota.arcanum.VideoGesturePolicyTest --tests com.domenota.arcanum.VideoScrubPolicyTest --tests com.domenota.arcanum.Preview12PolicyTest --tests com.domenota.arcanum.ViewerOverlayLayoutTest --tests com.domenota.arcanum.ImportSourcesTest --tests com.domenota.arcanum.ImportServiceTest --tests com.domenota.arcanum.AssignmentDialogLayoutTest
    elif [[ "$tier" == library-ui-fixes ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest --tests com.domenota.arcanum.GalleryScrollProgressTest --tests com.domenota.arcanum.LibraryFastScrollUiTest --tests com.domenota.arcanum.DirectoryDisplayPreferencesTest --tests com.domenota.arcanum.LibraryToolbarLayoutTest --tests com.domenota.arcanum.LibraryFilterCountTest --tests com.domenota.arcanum.CompactLandscapeTest --tests com.domenota.arcanum.AssignmentDialogLayoutTest
    elif [[ "$tier" == catalog-controls ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest --tests com.domenota.arcanum.CatalogRuleControlsTest
    elif [[ "$tier" == pdf-handles ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest --tests com.domenota.arcanum.PdfViewportTest --tests com.domenota.arcanum.PdfCropRoutingUiTest --tests com.domenota.arcanum.PdfReaderToolbarsTest
    elif [[ "$tier" == device-fixes ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest --tests com.domenota.arcanum.PdfViewportTest --tests com.domenota.arcanum.LocalSeekTraceTest --tests com.domenota.arcanum.ImportAutoTagSelectionTest --tests com.domenota.arcanum.ImportResultDetailsTest --tests com.domenota.arcanum.AssignmentDialogLayoutTest --tests com.domenota.arcanum.VideoScrubPolicyTest --tests com.domenota.arcanum.VideoGesturePolicyTest --tests com.domenota.arcanum.DiagnosticJournalTest --tests com.domenota.arcanum.PdfDocumentPreferencesTest
    elif [[ "$tier" == pdf-edit-preview ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest --tests com.domenota.arcanum.PdfViewportTest
    elif [[ "$tier" == playback-import ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest \
        --tests com.domenota.arcanum.PdfViewportTest \
        --tests com.domenota.arcanum.AutomaticThumbnailTimesTest \
        --tests com.domenota.arcanum.DoubleBackExitGateTest \
        --tests com.domenota.arcanum.ImportResultDetailsTest \
        --tests com.domenota.arcanum.ImportIngressTest \
        --tests com.domenota.arcanum.Preview17ImportTest \
        --tests com.domenota.arcanum.TransferCoordinatorTest \
        --tests com.domenota.arcanum.ImportServiceTest \
        --tests com.domenota.arcanum.AssignmentDialogLayoutTest \
        --tests com.domenota.arcanum.ViewerOverlayLayoutTest \
        --tests com.domenota.arcanum.VideoGesturePolicyTest \
        --tests com.domenota.arcanum.VideoScrubPolicyTest
    elif [[ "$tier" == people-preview || "$tier" == people-ui-retry ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest \
        --tests com.domenota.arcanum.ImportServiceTest \
        --tests com.domenota.arcanum.AssignmentDialogLayoutTest
    elif [[ "$tier" == documents-preview ]]; then
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest \
        --tests com.domenota.arcanum.ImportIngressTest
    elif [[ "$tier" == import-preview ]]; then
      # Explicit narrow import iteration, never changes ordinary/full test coverage.
      "${gradle[@]}" -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest \
        --tests com.domenota.arcanum.Preview17ImportTest \
        --tests com.domenota.arcanum.ImportRuntimeTest \
        --tests com.domenota.arcanum.ImportRunPermitsTest \
        --tests com.domenota.arcanum.ImportSourcesTest \
        --tests com.domenota.arcanum.GallerySelectionTest \
        --tests com.domenota.arcanum.ImportIngressTest \
        --tests com.domenota.arcanum.ImportServiceTest \
        --tests com.domenota.arcanum.MainActivityImportGateTest \
        --tests com.domenota.arcanum.MainActivityImportReauthorizationGateTest
    else
      "${gradle[@]}" -ParcanumTestSuite=logic -ParcanumLocalRobolectric=true -ParcanumPreparedRobolectric=true :app:testDebugUnitTest
    fi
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
