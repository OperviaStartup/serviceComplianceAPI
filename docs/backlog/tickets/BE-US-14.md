# BE-US-14 — Retrieve the complete Compliance Case timeline

- Type: `feature`
- Parent story: `US-14`
- Bounded context: `Compliance Management`
- Context type: `Core Domain`
- Sprint: `UNASSIGNED`
- Status: `IN_REVIEW`
- Assignee: `Jean-AT`
- Estimate: `8` points (planning baseline; refine with delivery team)

## Objective

Supervisors reconstruct an entire case through an authorized, ordered, immutable timeline.

## Acceptance criteria

- [x] AC-01: The timeline includes obligation, Execution, Evidence references, Exceptions, Compliance Results, observations/amendments, corrective actions, submissions, returns, and verification events.
- [x] AC-02: Every event has a stable ID, versioned event type, actor, authoritative timestamp, and permitted resource references.
- [x] AC-03: Ordering uses timestamp plus a stable documented tie-breaker.
- [x] AC-04: Closing a corrective action leaves every original and superseded Compliance Result visible.
- [x] AC-05: Cursor navigation over the stable order omits and duplicates no event.
- [x] AC-06: Only authorized scoped supervisors can retrieve the case or its protected references.

## Dependencies

| Ticket or contract | Required state | Evidence |
| --- | --- | --- |
| `BE-US-11` | `MERGED` | Merge `ddca9f4` is an ancestor of the branch base |
| `BE-US-12` | `MERGED` | Merge `2e0fdae` is an ancestor of the branch base |
| `BE-US-13` | `MERGED` | Merge `0079370` is the branch base |
| `BE-US-21` | `MERGED` | Merge `5308f4a` is an ancestor of the branch base |

Cross-cutting contracts in [the draft contract pack](../contracts.md) require approval wherever applicable.

## Verification

- Full timeline fixture
- Equal-timestamp ordering test
- Cursor pagination test
- Original-result preservation test
- Authorization tests
- Applicable backend Definition of Done in [the backlog index](../README.md).

## Progress evidence

- Status: `IN_REVIEW`; readiness: `READY` under approved contract decision 16.
- Commits: `NONE`
- Checks: focused H2 and PostgreSQL integration tests pass `3/3`; complete H2 regression
  discovered `144` tests, executed `129`, skipped `15` PostgreSQL-only tests, and reported
  `0` failures.
- Migration: `NOT_APPLICABLE`; the timeline is a bounded read projection over indexed audit sources.
- Blockers: `NONE_LOCAL`
- Next action: Review the diff and create the requested Conventional Commit before push/PR.
- Source: Bundled `$opervia` backend ticket catalog; this is a planning baseline, not implementation evidence.
