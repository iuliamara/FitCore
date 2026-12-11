# Administrator data and synchronization

`GET /api/admin/users` and `GET /api/admin/dashboard` require ADMIN at both the
HTTP and service boundaries. Responses are uncached, selected DTOs; account
credentials, fitness profiles and Stripe identifiers are absent.

The Users page lists all registered roles, searches names/emails locally without
polling, and combines search with a role filter. Member status uses the existing
membership eligibility rules. Membership names come from purchased snapshots,
including expired/history records. Trainer totals count distinct accepted clients
and pending request rows.

Dashboard totals include all accounts, members with currently valid memberships,
registered trainers and classes strictly after the current business time. Date
boundaries use the existing application Clock and its configured zone (by default
Europe/Chisinau).

Revenue and subscriptions purchased this month use only the immutable verified
Stripe initial/renewal fulfillment records linked to STRIPE memberships. Amounts
come from `amount_paid`, not present offer prices or simulated membership amounts.
Payment timestamps are filtered over the half-open current calendar month in the
business zone. A renewal is one paid subscription period in the purchase total.
Existing payment uniqueness/idempotency guarantees remain; cross-table payment
identities are also excluded from repeat counting. Ending a subscription or editing
an offer does not erase historical revenue. The integration currently accepts only
sandbox payments; the dashboard explicitly labels its revenue as test money.

The existing SSE observer now emits an ADMIN-only `admin-changed` refresh signal
following committed account registration/profile, coaching or membership changes.
Verified Stripe fulfillment already publishes the membership event used by this
observer. Local membership changes also invalidate their owner and administrator
views. Class changes retain their existing signal. No private member/trainer
payload is sent to administrator streams, and member/trainer streams do not receive
`admin-changed`. Existing reconnect/focus reconciliation and shared connections
remain unchanged.

The reported coaching decision failure was not reproduced in the current branch.
`CoachingSessionSynchronizationTest` verifies real HTTP/SSE using independent
cookie stores for a member, two trainers and an unrelated member. A headless browser
check also passed with four independent authenticated contexts (member, two trainers,
administrator), through the actual frontend proxy: pending rejection, acceptance,
competing-request removal and later rejection of an accepted collaboration all
updated the member without focus changes or reloads. Administrator counts refreshed
and each page retained one active SSE connection. Existing member delivery was
preserved and is covered by these additional regressions.

Focused coverage: `AdminPanelTest`, `CoachingSessionSynchronizationTest`,
`AdminPanel.test.jsx` and the existing realtime/Stripe suites. No schema migration,
dependency or plan/coaching API contract change was required.
