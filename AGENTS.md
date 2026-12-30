## Development and verification environment

Pulse's preferred implementation environment is a Linux-native checkout in WSL2 with a working JDK, Android SDK, Gradle wrapper, and native Linux Codex. GitHub Actions CI remains the authoritative verification gate.

### Environment preflight

Before implementing a milestone or addressing PR feedback:

- Confirm the assigned checkout or worktree with `pwd -P`, `git rev-parse --show-toplevel`, `git status --short --branch`, and the repository's Git remote.
- WSL workers must use the explicitly assigned Linux-native checkout or worktree. Do not silently switch to another checkout or a Windows-mounted repository (for example, under `/mnt/c`). If the assigned checkout is missing or the environment does not match the delegation, stop and report the blocker.
- Confirm the expected Linux tools and required GitHub access when the task calls for them. For interactive local-only edits, do not invoke GitHub CLI unless needed or requested.
- Keep the configured sandbox and approval policy intact. Do not disable sandboxing or install, repair, or reconfigure the Android toolchain without explicit authorization. Do not change build configuration solely to accommodate a deficient environment.
- If a sandbox, toolchain, authentication, or network error prevents a required operation, report the exact command and relevant error. Request an appropriate approval once when available; do not repeatedly retry the same blocked operation or fall back to another environment.

### Local verification

For implementation work on a configured WSL checkout, run these checks from the repository root before opening the draft PR, and again after substantive review fixes:

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebugAndroidTest
```

Run targeted tests while developing, then the full command above on the intended revision. Resolve implementation-related failures locally before handing off. If the failure is an infrastructure blocker, stop and report it rather than treating it as a code defect or spending an unbounded number of retries.

For explicitly authorized development on an environment without working Android tooling, perform available static checks, document which checks are deferred, and open a draft PR for CI. The optional-local-build guidance in older plans applies to such environments, not to the configured WSL workflow.

`:app:assembleDebugAndroidTest` compiles the instrumentation APK; it does not execute instrumentation tests. Run `:app:connectedDebugAndroidTest` when the applicable plan requires it and a suitable device or emulator is available; otherwise record it as deferred to CI or device verification. Use synthetic data for all verification.

### PR handoff and CI

- Open implementation PRs as drafts. Record the local verification command, result, and any deferred checks in the PR description.
- Check CI on the latest PR head SHA before declaring verification complete or requesting review. Local success does not replace required CI or device checks.
- If CI fails, distinguish implementation/test failures from infrastructure failures. Inspect the failing job and relevant error, address code failures within scope, and verify the new head. Report unresolved or infrastructure failures to the delegating agent or user instead of repeatedly rerunning CI.
- For autonomous delegated work, notify the delegating agent when the PR is ready for review or a blocker requires intervention. Include the PR link, head SHA when available, local/CI results, and any unresolved checks.
- Do not merge the PR or begin the next milestone without authorization. Never report unexecuted checks as passing.

## Code Review Rules

Pulse is an offline-first Android application storing
sensitive personal observations.

Review changes against spec.md, plan.md and the applicable
milestone document under plans/.

### Data integrity

- Flag any path that silently loses, duplicates, overwrites
  or misattributes an observation.
- Partial check-ins must preserve null ratings.
  A missing rating must never become zero.
- Historical observations must retain their recorded
  local date, time zone and offset unless explicitly edited.

### Privacy

- Flag sensitive observations exposed through logs,
  analytics, notifications, backups or network requests.
- Verify privacy guarantees across Android lifecycle events.

### Acceptance criteria

- Identify behavioral contradictions with the specification.
- Check that tests exercise the actual failure scenario.
- Distinguish compiled tests from executed tests.
- Do not require functionality assigned to a later milestone.

### Reporting

- Cite the relevant file and line.
- Describe a concrete triggering scenario and consequence.
- Explain the smallest reasonable correction.
- Do not invent findings or report cosmetic preferences.