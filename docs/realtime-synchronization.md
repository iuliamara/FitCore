# Real-time synchronization

The existing SSE observer now delivers resource invalidations for classes, coaching
and assigned training plans. Events contain only `data:refresh`; clients refetch
through the existing authorized APIs.

| Event | Recipients | Resources refreshed |
| --- | --- | --- |
| `classes-changed` | Authenticated subscribers | Timetable, member reservations/dashboard, trainer classes/dashboard |
| `coaching-changed` | Affected member and trainers | Member coaching state, trainer requests/clients/dashboard and plan client selection |
| `plan-changed` | Assigned member and plan author | Assigned plan/exercises and trainer plan summaries |
| `catalogue-changed` / `membership-changed` | Existing catalogue audience / membership owner | Existing offer and membership resources |

Class creation/editing/deletion and reservation creation/cancellation publish
transactional events from their existing services. Coaching acceptance captures
pending and accepted trainers before rejecting competing requests, including the
previous active trainer. Retries that do not change coaching state send no event.
SSE delivery runs only after a successful transaction commit.

Plan/exercise persistence callbacks observe creation and modification and coalesce
notifications for the same member/trainer within each transaction. This adds no
plan editing API. Active-plan selection uses descending ID to break same-day
creation-date ties, so a refetch can show the latest assignment.

The original `/api/abonamente/tipuri/events` endpoint retains its CLIENT/ADMIN role
contract. `/api/events` exposes the same observer to authenticated members,
trainers and administrators. The frontend uses the original endpoint for members
and administrators and `/api/events` for trainers, sharing one connection among
mounted consumers of the same identity. Private recipients come from server-side
records and the authenticated session. Logout or replacement authentication
revokes old streams before their next delivery.

Native EventSource reconnection and open/focus/visibility reconciliation remain.
`useAsyncResource` continues to cancel stale reads and coalesce refresh bursts.
No polling or dependencies were added.

Focused coverage is in `RealtimeSynchronizationTest.java`,
`useResourceEvents.test.jsx` and `RealtimeSynchronization.test.jsx`. Existing
Stripe, membership, authorization and reservation/coaching integrity suites remain
regression coverage.
