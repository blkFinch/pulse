## Build and verification environment

GitHub Actions CI is the authoritative environment for Android builds, linting, unit tests, and instrumented/device tests.

Local development environments are not required to have a working JDK, Android SDK, Gradle installation, or emulator.

Agents must:

- Perform available local static checks and review their changes against the implementation plan.
- Never install, repair, or reconfigure the local Android toolchain without explicit authorization.
- Never modify build configuration solely to accommodate a deficient local environment.
- Commit implementation changes and open a draft PR even when Android verification cannot run locally.
- Explicitly document which checks were deferred to CI.
- Inspect CI results before declaring implementation verified or ready for review.

Missing local Android tooling is not an implementation blocker. Failing required CI checks are a verification blocker.

Never report unexecuted tests as passing.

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