# CI.2 · Android instrumentation testing

Add a dedicated emulator job to Pulse’s Android CI workflow. The job must boot an Android 14 emulator, install the app and test APKs through Gradle, and execute the instrumentation suite. CI.1 already compiles the test APK in its `verify` job. Keep that job and its artifacts.

Open one infrastructure PR against `main` as `[CI.2] Run Android instrumentation tests in CI` from `implement/CI.2-android-instrumentation`. CI.1 has merged. Fetch the latest `main`, look for an existing CI.2 PR or branch, and start in a clean worktree. Keep the PR limited to this plan, `.github/workflows/android-ci.yml`, and a proposed helper at `.github/scripts/run-android-instrumentation.sh`. Use this plan path in the PR’s `sdlc-plan` marker and `CI.2` in its `sdlc-step` marker. App code, fixtures, test assertions, and repository settings are outside scope.

## 1. Configure the emulator job

Add an independent `instrumentation` job named `Android instrumentation (API 34)` under the existing workflow triggers. Use the standard GitHub-hosted `ubuntu-24.04` runner and a 30-minute job timeout. Mirror the existing pinned checkout, Temurin 21, Gradle caching, and SDK installation steps. Keep PR caches read-only and retain the workflow’s read-only permissions. The app still compiles against SDK 37.2. The emulator image is a separate runtime dependency.

Before launching an AVD, enable KVM access for the runner account using the upstream Linux udev recipe. Reload the rules, trigger them for KVM, and wait for udev to settle. Fail with a clear error if `/dev/kvm` is missing or inaccessible. Require the emulator’s acceleration check to report usable KVM in the job logs. Keep hardware acceleration enabled and fail setup if it is unavailable. This avoids a slow software-accelerated run masking a runner configuration problem.

Pin the emulator action by full commit SHA. The following pin and input names were checked while drafting the plan.

~~~yaml
- name: Run Android instrumentation tests
  uses: ReactiveCircus/android-emulator-runner@a421e43855164a8197daf9d8d40fe71c6996bb0d # v2.38.0
  with:
    api-level: 34
    target: google_apis
    arch: x86_64
    disable-linux-hw-accel: false
    emulator-boot-timeout: 600
    script: bash .github/scripts/run-android-instrumentation.sh
~~~

Use a fresh AVD with snapshots disabled. Use only existing synthetic fixtures and app state created by the tests. The runner should start without personal accounts, device backups, signing credentials, or data imported from another device.

## 2. Run the suite and retain evidence

- In the helper, enable Bash error handling with `set -euo pipefail`. Before Gradle, record `adb devices -l` and the output of `adb shell getprop ro.build.version.sdk` and `adb shell getprop ro.product.cpu.abi`. Require SDK `34` and ABI `x86_64`. Then run `./gradlew :app:connectedDebugAndroidTest --no-daemon --stacktrace`.
- Install an exit trap before running ADB or Gradle. On failure, capture emulator state and `adb logcat -d` into a dedicated directory such as `build/ci/instrumentation-diagnostics/` while the emulator is still alive. Bound diagnostic commands with a short timeout and let their failures be best-effort. Exit with the original nonzero status. If boot fails before the helper starts, use the emulator action’s job logs and collect any available host-side emulator logs.
- Add an artifact upload step with the same pinned upload action as `verify`. Run it on success or failure with `if: ${{ !cancelled() }}`. Upload `app/build/reports/androidTests/connected/`, `app/build/outputs/androidTest-results/connected/`, and the diagnostic directory, with seven-day retention. Use a distinct name such as `android-instrumentation-results`. Missing files can be reported as a warning after a boot failure. Keep Gradle and the emulator action subject to the normal job failure rules.
- After a successful Gradle exit, parse the connected-test JUnit XML files under `app/build/outputs/androidTest-results/connected/` with Python’s standard library. Fail if there are no reports, no executed test cases, or any failures or errors. Count actual non-skipped `testcase` elements and log the total. A green compile or an empty suite cannot satisfy this check.

## 3. Prove CI.2 on GitHub

| Check | Required evidence |
| --- | --- |
| Runner and device | The PR job logs show a GitHub-hosted Linux runner, usable KVM, API 34 and x86_64. |
| Test execution | The job logs show `:app:connectedDebugAndroidTest` executing. Open the uploaded connected-test report and verify an executed result for `com.blkfinch.pulse.TodayLaunchTest.launchesIntoToday` from `app/src/androidTest/java/com/blkfinch/pulse/TodayLaunchTest.kt`. It opens the app and checks the Today title and empty state. Record the executed test count and any skipped tests. |
| Failure propagation | Verify the helper preserves a failing Gradle exit even if diagnostic collection fails, and that the artifact step runs after failure. Exercise this locally with stub Gradle and ADB commands in a temporary directory. Check that a missing or all-skipped XML report also fails. The final PR revision must pass with the real suite. |
| Scope | Run `bash -n .github/scripts/run-android-instrumentation.sh`, `git diff --check`, and actionlint if available. Verify the PR diff contains only the scoped infrastructure files. Confirm both CI jobs pass on the current PR revision. |

Open the PR as a draft while verifying. Record the tested revision, workflow run, executed test count, and artifact links before marking it ready. Report emulator boot, device connection, or empty-suite failures with the first actionable log message. Physical Galaxy S24 checks remain covered by the product plan.

- [Android emulator runner setup and KVM guide](https://github.com/ReactiveCircus/android-emulator-runner)
- [Pinned emulator runner release](https://github.com/ReactiveCircus/android-emulator-runner/releases/tag/v2.38.0)
- [Android tests from the command line](https://developer.android.com/studio/test/command-line)
