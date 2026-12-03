# BE-US-16 — Generate supervisor alerts

- Type: `feature`
- Parent story: `US-16`
- Bounded context: `Reporting & Follow-up`
- Context type: `Supporting`
- Sprint: `UNASSIGNED`
- Status: `IN_REVIEW`
- Assignee: `Jean-AT`
- Estimate: `8` points (planning baseline; refine with delivery team)

## Objective

Relevant operational events generate one durable, authorized alert per recipient and occurrence.

## Acceptance criteria

- [x] AC-01: Configured rules cover upcoming, overdue, submitted-for-review, exception, corrective-assignment, corrective-submission, and corrective-overdue events.
- [x] AC-02: Recipient and organizational scope are resolved at occurrence time under a documented rule.
- [x] AC-03: A qualifying occurrence creates at most one alert per recipient, rule, resource, and occurrence identity.
- [x] AC-04: Non-qualifying or stale state changes generate no alert.
- [x] AC-05: Alert creation is transactional or recoverable across retries and delivery failure can retry without duplicate notifications.
- [x] AC-06: Alert records, logs, and delivery payloads contain only information permitted to the recipient.

## Dependencies

| Ticket or contract | Required state | Evidence |
| --- | --- | --- |
| `BE-US-09` | `MERGED` | Merge `2453a67` is an ancestor of the branch base |
| `BE-US-25` | `MERGED` | Merge `8553661` is an ancestor of the branch base |
| `BE-US-05` | `MERGED` | Merge `b9191de` is an ancestor of the branch base |
| `BE-US-07` | `MERGED` | Merge `b1484e7` is an ancestor of the branch base |
| `BE-US-12` | `MERGED` | Merge `2e0fdae` is an ancestor of the branch base |
| `BE-US-21` | `MERGED` | Merge `5308f4a` is an ancestor of the branch base |

Cross-cutting contracts in [the draft contract pack](../contracts.md) require approval wherever applicable.

## Verification

- Rule boundary tests
- Recipient and authorization tests
- Deduplication and retry tests
- False-positive tests
- Failure-recovery test
- Applicable backend Definition of Done in [the backlog index](../README.md).

## Progress evidence

- Status: `IN_REVIEW`; readiness: `READY` under approved contract decision 17.
- Commits: `NONE`
- Checks: focused H2 and PostgreSQL integration suites pass `5/5` each; PostgreSQL V26 migration
  test passes; complete H2 regression discovered `150` tests, executed `134`, skipped `16`
  PostgreSQL-only tests, and reported `0` failures.
- Blockers: `NONE_LOCAL`
- Next action: Run the full regression, review the diff, then create the requested commit.
- Source: Bundled `$opervia` backend ticket catalog; this is a planning baseline, not implementation evidence.
