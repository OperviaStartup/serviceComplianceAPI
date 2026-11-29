# Supervisor alerts

BE-US-16 creates durable supervisor alerts from authoritative operational and compliance records.
It belongs to `Reporting & Follow-up`; source contexts remain owners of their records.

## Rule API

Only active company administrators may use:

- `POST /api/v1/alert-rules` to create a company-wide or site rule;
- `GET /api/v1/alert-rules` to list rules from their company;
- `PATCH /api/v1/alert-rules/{id}` to update delivery, lead time, or active state with
  `expectedVersion`.

`UPCOMING` accepts `leadMinutes` from 1 through 10080 and defaults to 1440. Other event types must
omit it. One rule exists per company, optional site, and event type. Reactivation sets a new
`activeFrom`, so events produced while the rule was disabled are not backfilled.

## Occurrence and recipient identity

The scheduled scanner derives qualifying occurrences for `UPCOMING`, `OVERDUE`,
`SUBMITTED_FOR_REVIEW`, `EXCEPTION`, `CORRECTIVE_ASSIGNED`, `CORRECTIVE_SUBMITTED`, and
`CORRECTIVE_OVERDUE`. It does not copy descriptions or evidence.

The first successful discovery stores a unique rule/resource/occurrence record and snapshots all
active supervisors in the occurrence company and site. Concurrent or later scans cannot duplicate
the occurrence, and a supervisor who gains scope afterward does not receive historical alerts.
Stale submitted obligations and closed or submitted corrective actions do not qualify for deadline
alerts.

## Delivery and recovery

The alert row is the durable in-app notification that BE-US-23 will expose. When email is enabled,
the same transaction creates an outbox delivery. The delivery worker rechecks the current recipient
role, active state, company, and site before calling Resend.

Resend receives the stable idempotency key `alert/{alertId}`. Failures retry after 1, 5, 30, 120,
and 720 minutes; a failed initial attempt plus five retries becomes terminal. No other recipient is
automatically escalated, and the in-app alert remains intact.

Delivery content is limited to safe title, event type, resource type/ID, and occurrence timestamp.
Logs contain delivery, rule, and recipient identifiers only.
