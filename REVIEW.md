# Code Review Guidelines

## Priorities & Severity
- **Important (Must Fix):** Broken logic, race conditions, data loss, security or secret leaks, missing auth/permission checks, and migrations or changes that block a safe rollback.
- **Nit (Optional):** Naming, minor readability improvements, and small refactors.
- **Cap Nits:** Report at most 5 Nits per review. Rank by impact and drop the rest.

## Evidence Standard
- Any claim about broken behavior, edge cases, or nullability must cite the exact `file:line` and trace the input or execution path. Do not guess behavior from function names alone.
- If context outside the diff is needed to verify a claim, state what is missing instead of assuming a bug.

## Always Check
- **Authorization & Scoping:** All reads and writes enforce authentication and are scoped to the authorized user/tenant.
- **Data & Logs:** No secrets, tokens, passwords, or PII (emails, raw request bodies) are written to logs or error messages.
- **Reliability:** External network calls and background jobs handle timeouts, retries, and idempotency safely.
- **Backward Compatibility:** Database migrations and public API changes remain compatible with the previous app version during rollout and rollback.
- **Tests:** New endpoints, bug fixes, and critical logic paths include corresponding unit or integration tests.

## Do Not Report (Skip)
- Formatting, import sorting, lint rules, or type errors already enforced by CI.
- Generated files, build artifacts, and lockfiles (`*.lock`, `package-lock.json`, `**/generated/**`).
- Intentional rule-breaking inside test fixtures or mock data (`tests/fixtures/**`).
- General praise, summaries of unchanged code, or speculative refactoring of code outside the PR diff.
