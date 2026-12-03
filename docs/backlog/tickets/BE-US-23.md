# BE-US-23 — List operator notifications

- Type: `feature`
- Parent story: `US-23`
- Bounded context: `Reporting & Follow-up`
- Context type: `Supporting`
- Sprint: `UNASSIGNED`
- Status: `IN_REVIEW`
- Assignee: `Jean-AT`
- Estimate: `5` points (planning baseline; refine with delivery team)

## Objective

Operators retrieve an isolated inbox of assignment, corrective, and synchronization notifications.

## Acceptance criteria

- [x] AC-01: An operator receives notifications only for that recipient and resources the recipient may currently access.
- [x] AC-02: Typed events identify the permitted obligation or corrective-action reference and a stable reason code.
- [x] AC-03: Read/unread state and timestamps are maintained independently per recipient.
- [x] AC-04: Cursor pagination and unread counts use identical recipient and visibility filters.
- [x] AC-05: Synchronization notifications use a type and fields distinct from Compliance Results.
- [x] AC-06: Reassignment prevents the former assignee from retrieving protected details while retaining only explicitly permitted historical notification metadata.

## Dependencies

| Ticket or contract | Required state | Evidence |
| --- | --- | --- |
| `BE-US-16` | `MERGED` | Merge `35de303` is an ancestor of this branch |
| `BE-US-08` | `MERGED` | Merge `827d342` is an ancestor of this branch |
| `BE-US-25` | `MERGED` | Merge `8553661` is an ancestor of this branch |
| `BE-US-21` | `MERGED` | Merge `5308f4a` is an ancestor of this branch |

Cross-cutting contracts in [the draft contract pack](../contracts.md) require approval wherever applicable.

## Verification

- Recipient isolation tests
- Read-state tests
- Pagination/count reconciliation
- Event typing test
- Reassignment privacy tests
- Applicable backend Definition of Done in [the backlog index](../README.md).

## Progress evidence

- Status: `IN_REVIEW`; readiness: `READY` under approved contract decision 19.
- Commits: `NONE`
- Checks: focused operator inbox and supervisor alert integration suites pass; complete H2
  regression passes `154` tests with `17` PostgreSQL-only tests skipped; all `17` PostgreSQL
  migration tests pass against PostgreSQL 16, including V28 upgrade, checksum, uniqueness, and
  payload constraints; `git diff --check` passes.
- Blockers: `NONE_LOCAL`; notification inbox contract approved as decision 19.
- Next action: Review the verified diff, then commit on request.
- Source: Bundled `$opervia` backend ticket catalog; this is a planning baseline, not implementation evidence.
