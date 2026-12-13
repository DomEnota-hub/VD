#!/usr/bin/env python3
"""CI v4: explicit scope, no diff guessing, one narrowly guarded recovery run."""
import json
import os
import subprocess

RESUME_BASE = "5e955d7ca1f8ec6f8099a89d614142b03792461e"
RESUME_ALLOWED = {
    "app/build.gradle.kts", ".github/workflows/android.yml",
    "tools/ci_plan.py", "tools/ci_stage.sh", "tools/tests/test_ci_plan.py",
    "docs/CI_WORKFLOW.md", "docs/PROGRESS.md", "docs/LOCAL_SIGNING.md",
}
ALL = ["Build", "Lint", "Core", "App", "UI"]
CORE_SCOPES = {"model", "database", "storage", "security", "designsystem", "pdf"}

def select(event, message="", requested_tier="", requested_scope=""):
    scope = "all"
    if event == "workflow_dispatch":
        tier, scope = requested_tier, requested_scope or "all"
    elif event == "pull_request":
        tier = "integration"
    elif event == "push":
        markers = ("full", "integration", "resume", "preview", "import-preview", "documents-preview", "people-preview", "people-ui-retry", "playback-import", "pdf-edit-preview", "device-fixes", "pdf-catalog", "pdf-handles", "catalog-controls", "library-ui-fixes", "source-links", "source-links-ui", "maintenance-110", "maintenance-110-retry", "integrity-preview", "build", "lint",
                   "core", "app", "ui-import", "ui-wake", "ui", "fast")
        tier = next((name for name in markers if "[ci " + name + "]" in message), None)
        if tier in ("ui-import", "ui-wake"):
            scope, tier = ("import-ui" if tier == "ui-import" else "wake-ui"), "ui"
    else:
        raise ValueError("Unsupported event")
    if tier in ("full", "integration", "resume"):
        stages = ALL.copy()
    elif tier == "preview":
        stages = ALL[:-1]
    elif tier in ("import-preview", "documents-preview", "people-ui-retry", "device-fixes", "pdf-handles", "catalog-controls", "library-ui-fixes", "source-links-ui", "integrity-preview") and scope == "all":
        stages = ["Build", "App"]
    elif tier == "maintenance-110-retry" and scope == "all":
        stages = ["Build", "Core"]
    elif tier in ("people-preview", "playback-import", "pdf-edit-preview", "pdf-catalog", "source-links", "maintenance-110") and scope == "all":
        stages = ["Build", "Core", "App"]
    elif tier == "fast":
        if scope == "all":
            stages = ["Core", "App"]
        elif scope == "app":
            stages = ["App"]
        elif scope in CORE_SCOPES:
            stages = ["Core"]
        else:
            raise ValueError("Invalid fast scope")
    elif tier == "ui" and scope in ("all", "import-ui", "wake-ui"):
        stages = ["UI"]
    elif tier == "core" and (scope == "all" or scope in CORE_SCOPES):
        stages = ["Core"]
    elif tier in ("build", "lint", "app") and scope == "all":
        stages = [tier.title()]
    elif tier == "visual" and event == "workflow_dispatch" and scope == "all":
        stages = ["Visual"]
    else:
        raise ValueError("Invalid tier/scope or non-manual visual")
    if tier in ("full", "integration", "resume", "preview") and scope != "all":
        raise ValueError("Complete tier requires all")
    if tier == "resume" and event != "push":
        raise ValueError("Resume is only the exact authorized recovery push")
    return tier, scope, stages

def validate_resume(base, changed):
    if base != RESUME_BASE or not set(changed) <= RESUME_ALLOWED:
        raise ValueError("Resume may only change build wiring, CI and documentation")

def main():
    tier, scope, stages = select(os.environ["GITHUB_EVENT_NAME"], os.environ.get("HEAD_MESSAGE", ""),
                                 os.environ.get("REQUESTED_TIER", ""), os.environ.get("REQUESTED_SCOPE", ""))
    if tier == "resume":
        subprocess.run(["git", "merge-base", "--is-ancestor", RESUME_BASE, "HEAD"], check=True)
        changed = subprocess.check_output(["git", "diff", "--name-only", RESUME_BASE, "HEAD"], text=True).splitlines()
        validate_resume(RESUME_BASE, changed)
        # Reuse prior Debug packaging only as historical evidence, not as the new signed artifact.
        # The release artifact and every required test are produced from the new HEAD.
        print("Resuming run 47430829006: Debug APK assembled; release/lint/tests unfinished.")
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as f:
        f.write("tier=" + tier + "\nscope=" + scope + "\nstages=" + json.dumps(stages) + "\n")
    print("Selected", tier, scope, stages)

if __name__ == "__main__":
    main()
