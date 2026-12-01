# Notification inbox

BE-US-23 exposes one recipient-owned inbox in `Reporting & Follow-up`. It projects identifiers and
safe metadata from source contexts; it does not take ownership of obligations, corrective actions,
offline synchronization, or Compliance Results.

## API

- `GET /api/v1/notifications?type=&read=&cursor=&limit=20` lists the authenticated recipient's
  entries. `limit` is 1–100. The opaque cursor is bound to recipient, role, company, site, filters,
  and the first page's `asOf`.
- `PATCH /api/v1/notifications/{id}` with `{"read":true}` or `{"read":false}` changes only that
  recipient's state. Repeating the desired state is safe. Foreign IDs return `404`.

The page's `unreadCount` uses the same type, read-state, recipient, scope, and `asOf` filters as its
items. Supervisor alert IDs use the `alert:` prefix; direct operator notification IDs use
`operator:`. Clients must treat IDs and cursors as opaque strings.

## Operator event contract

| Type | Stable reason | Permitted reference |
| --- | --- | --- |
| `OBLIGATION_ASSIGNED` | `ASSIGNED_TO_OPERATOR` | Current obligation only |
| `OBLIGATION_REASSIGNED` | `REASSIGNED_TO_OPERATOR` | Current obligation only |
| `CORRECTIVE_ACTION_ASSIGNED` | `ACTION_ASSIGNED` | Current corrective action only |
| `CORRECTIVE_ACTION_RETURNED` | `ACTION_RETURNED` | Current corrective action only |
| `SYNC_REQUIRES_ATTENTION` | Offline sync `resultCode` | No business-resource reference |

Synchronization entries instead return `clientOperationId` and `operationType`. They are never a
Compliance Result. Human assignment reasons, corrective descriptions and return reasons, evidence,
storage keys, and tokens are excluded.

## Recovery and privacy

The scheduled projector starts at the V27 activation timestamp, reads immutable assignment history,
corrective lifecycle events, and retained offline operations, and uses recipient/source uniqueness
to recover safely after retries or concurrent runs. It does not backfill earlier events.

Reassignment does not delete the former operator's historical entry or read state. The inbox keeps
its generic type, stable reason, and timestamps but returns no resource reference after current
ownership is lost. New assignees receive a different deduplicated entry.
