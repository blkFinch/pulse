# Pulse Android CI

This standalone infrastructure plan has one implementation PR, CI.1. Run it independently of the numbered product roadmap. The goal is to verify Pulse on a standard GitHub-hosted Linux runner and give the reviewer a downloadable debug APK. The Windows sandbox has failed during Gradle startup, before compilation.

## CI.1 · Build and verify Android PRs

**Repository** [blkFinch/pulse](https://github.com/blkFinch/pulse) · **Base** `main` · **Branch** `implement/CI.1-android-ci` · **PR title** `[CI.1] Build and verify Android PRs`

### 1. Start from a clean base

- Fetch origin, confirm the default branch and check all PR states for the branch and `sdlc-step: CI.1`. Return the existing PR if open or merged. Stop on a closed-unmerged PR or conflicting branch. Reserve the branch at the latest main SHA with a create-only operation.
- The original checkout may be on step 1.2 with this plan untracked. Keep that checkout intact. After reserving the branch, run the following from the original repo. Choose an unused sibling path if necessary.

~~~powershell
git fetch origin
git worktree add --track -b implement/CI.1-android-ci ../pulse-ci origin/implement/CI.1-android-ci
Set-Location ../pulse-ci
git status --short --branch
git rev-parse HEAD origin/main
~~~

Confirm the two SHAs match and the worktree is clean. Copy this plan into `plans/ci.md` in the new worktree if absent. Limit the PR to that file and `.github/workflows/android-ci.yml`. Keep app code, global skills, repository settings and the product roadmap outside this PR.

### 2. Write the workflow

Use this skeleton. Resolve each ACTION_SHA placeholder to the full commit SHA of a current stable release from the named upstream repository. Record its release tag in a YAML comment. Verify every placeholder is gone before pushing.

~~~yaml
name: Android CI
on:
  pull_request:
    branches: [main]
    types: [opened, synchronize, reopened, ready_for_review]
  push:
    branches: [main]
  workflow_dispatch:

permissions:
  contents: read

concurrency:
  group: android-ci-${{ github.event.pull_request.number || github.ref }}
  cancel-in-progress: true

jobs:
  verify:
    name: Debug APK, unit tests and lint
    runs-on: ubuntu-24.04
    timeout-minutes: 30
    steps:
      - uses: actions/checkout@ACTION_SHA
        with:
          persist-credentials: false
      - uses: actions/setup-java@ACTION_SHA
        with:
          distribution: temurin
          java-version: '21'
      - uses: gradle/actions/setup-gradle@ACTION_SHA
        with:
          cache-read-only: ${{ github.ref != 'refs/heads/main' }}
      - name: Install Android SDK packages
        run: |
          "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" \
            "platforms;android-37.2" "build-tools;36.0.0" "platform-tools"
      - name: Build, test and lint
        run: |
          ./gradlew --no-daemon --stacktrace \
            :app:assembleDebug :app:testDebugUnitTest :app:lintDebug \
            :app:assembleDebugAndroidTest
      - name: Save diagnostic reports
        if: ${{ !cancelled() }}
        uses: actions/upload-artifact@ACTION_SHA
        with:
          name: android-reports
          path: |
            app/build/reports/tests/testDebugUnitTest/
            app/build/test-results/testDebugUnitTest/
            app/build/reports/lint-results-debug.*
          if-no-files-found: warn
          retention-days: 7
      - name: Save debug APK
        uses: actions/upload-artifact@ACTION_SHA
        with:
          name: pulse-debug
          path: app/build/outputs/apk/debug/app-debug.apk
          if-no-files-found: error
          retention-days: 7
~~~

- Check the current build files before choosing SDK packages. The checked-in executable wrapper pins Gradle 9.6.0. AGP 9.4.0 defaults to Build Tools 36.0.0. The app requests compile SDK 37 minor 2, target 37 and minimum 34. If SDK setup fails, inspect the runner's SDK location and `sdkmanager --list`. Preserve the requested compile SDK.
- Use only setup-gradle for Gradle caching. Keep PR runs read-only for caches. Use ordinary `pull_request` with no secrets or release credentials. Use synthetic data throughout.
- The instrumentation APK task compiles device tests. Record connected tests and Galaxy S24 checks separately as pending until run. Manual compilation cannot satisfy the CI gate.

### 3. Prove CI.1 on GitHub

1. Inspect the staged diff, run `git diff --cached --check`, and check the YAML with actionlint if available. Verify the wrapper is tracked as 100755. Commit only the scoped files, push and compare the remote diff against main. If GitHub denies workflow writes, report the exact error and preserve the local commit.
2. Open a draft PR with the title above, summary, verification status, deviations and both markers below. Verify the PR URL. Use GitHub integration or authenticated GitHub CLI where available.

~~~html
<!-- sdlc-step: CI.1 -->
<!-- sdlc-plan: plans/ci.md -->
~~~

3. Monitor the PR's Android CI check through completion. Confirm the run belongs to the current PR revision. Inspect failed step logs, fix workflow errors on the same branch and verify the new run. If a project build error remains, report the failing task and first actionable exception in the draft. Keep the checks enabled.
4. Confirm a green job, a downloadable `pulse-debug` artifact containing a nonempty `app-debug.apk`, and lint output. Record the run link, tested revision and task outcomes in the PR. On the initial shell, unit tests may report `NO-SOURCE`. Report that accurately. Mark CI.1 ready only after verification. Stop for human review and merge.

## After CI.1 merges · Verify the existing storage PR

Treat this as a separate follow-up. At planning time [PR #4](https://github.com/blkFinch/pulse/pull/4) was a draft on `implement/1.2-database-and-repository`. Recheck its state and head before taking action. If already merged, use the main run containing the storage changes.

If still open, check whether the branch includes the workflow. With authorization to update that branch, use GitHub's Update branch action or merge current main into the PR branch without force-pushing. A new PR synchronization event should trigger Android CI. Resolve conflicts only within authorized scope. Confirm the check actually runs on the updated revision.

Verify the four ObservationTime tests ran and passed, lint succeeded, and both APKs compiled. Record the run and artifact links on the PR. Keep step 1.2 in draft while its connected database test remains pending under the existing plan. Leave step 1.3 for a later invocation.

## References

- [GitHub workflow events](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows)
- [Gradle setup and caching](https://github.com/gradle/actions/blob/main/docs/setup-gradle.md)
- [Android SDK package manager](https://developer.android.com/tools/sdkmanager)
- [AGP 9.4 compatibility](https://developer.android.com/build/releases/agp-9-4-0-release-notes)
