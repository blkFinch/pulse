# Pulse

Pulse is a private, offline-first Android application for recording subjective check-ins and everyday activities over time. Built with Kotlin, Jetpack Compose, and Room/SQLite, it treats ratings (defaulting to mood, energy, and libido on a configurable 1–5 scale) as sampled metrics and activities as timestamped events—with no backend, account, telemetry, streaks, or unsolicited judgments.

Missing ratings are stored as `null` rather than zero, and observations retain their original UTC instant, local date/time, time zone, and offset.

## Prerequisites

- **JDK 21** (CI uses Eclipse Temurin 21)
- **Android SDK** (`minSdk` 34, `compileSdk` 37.2, `targetSdk` 37):
  - `platforms;android-37.2`
  - `build-tools;36.0.0`
  - `platform-tools`
- **Gradle wrapper** included in this repository (no global Gradle install required)

See [AGENTS.md](AGENTS.md) for preferred development environment and verification conventions.

## Build and test

Build the debug APK (`com.blkfinch.pulse.debug`, no signing credentials required):

```sh
./gradlew :app:assembleDebug
```

Install on a connected API 34+ device or emulator:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows PowerShell, use `.\gradlew.bat` in place of `./gradlew`.

Run the checks enforced by [Android CI](.github/workflows/android-ci.yml):

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest
```

Run instrumentation tests on a connected API 34+ device or emulator:

```sh
./gradlew :app:connectedDebugAndroidTest
```

Signed release builds (`com.blkfinch.pulse`) require four keystore environment variables; see [docs/install.md](docs/install.md) for setup and upgrade verification steps.

## Documentation

### Product and spec
- [intent.md](intent.md) — product intent, core principles, and primary workflow
- [spec.md](spec.md) — authoritative product behavior, data, privacy, and acceptance criteria

### Design
- [design/DESIGN.md](design/DESIGN.md) — visual design system and layout guidelines
- [design/components.md](design/components.md) — screen states and component interactions
- [design/tokens.json](design/tokens.json) — baseline color palette, spacing, and type tokens
- [design/review-rubric.md](design/review-rubric.md) — device review scenarios and PR checklist
- [design/prototypes/pulse.html](design/prototypes/pulse.html) — offline interactive visual reference

### Build, export, and CI
- [docs/install.md](docs/install.md) — debug install, release signing setup, and signed upgrade verification
- [docs/export-format.md](docs/export-format.md) — ZIP/CSV/JSON export and restore format (v1 and v2)
- [docs/examples/](docs/examples/) — example v1 and v2 export archives
- [ci/test-signing.sh](ci/test-signing.sh) — disposable-keystore release signing verification script
- [.github/workflows/android-ci.yml](.github/workflows/android-ci.yml) — GitHub Actions verification, instrumentation, and signing jobs

### Plans and contributor guidelines
- [plan.md](plan.md) — overall implementation plan, milestones, and contracts
- [plans/01-working-capture.md](plans/01-working-capture.md) — Milestone 1 (working capture)
- [plans/01-7-configurable-metrics.md](plans/01-7-configurable-metrics.md) — configurable metric slots
- [plans/02-4-ui-refinement.md](plans/02-4-ui-refinement.md) — UI refinement and navigation consolidation
- [plans/ci.md](plans/ci.md) — CI setup plan
- [plans/ci-2-android-instrumentation.md](plans/ci-2-android-instrumentation.md) — Android instrumentation CI plan
- [AGENTS.md](AGENTS.md) — development environment, verification, and code review rules
- [REVIEW.md](REVIEW.md) — code review guidelines
