## Code Review Rules

Read REVIEW.md and apply its review policy.

Review each implementation against spec.md, plan.md,
the applicable milestone plan and design/DESIGN.md.

- Identify violations of data integrity and privacy.
- Examine negative paths and invalid inputs.
- Trace assumptions across architectural boundaries.
- Check whether tests exercise the claimed behavior.
- Distinguish compiled tests from executed tests.
- Identify missing acceptance criteria.
- Check for unintended scope expansion.
- Preserve historical data and migration compatibility.
- Report concrete, reproducible failure scenarios.
- Do not assume passing CI establishes correctness.
- Do not manufacture findings to satisfy a quota.