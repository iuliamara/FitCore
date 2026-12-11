# FitCore screenshot gallery

[Project overview](../../README.md) · [Architecture](../../ARCHITECTURE.md)

All 15 captures retain the original Romanian interface. Descriptions are in English. Images illustrate application states; balances, dates and counts are capture-time examples. Stripe amounts shown here are sandbox test amounts, not real revenue.

[Members](#member-functionality) · [Trainers](#trainer-functionality) · [Administrators](#administrator-functionality) · [Authentication](#authentication) · [Privacy review](#privacy-review)

## Member functionality

### Dashboard

Upcoming reservations, profile indicators and quick access to membership, booking and workout pages.

![Member dashboard and quick actions](member_dashboard.png)

### Class schedule

Weekly navigation, selected-day classes, remaining capacity, a full-class state and reservation feedback.

![Member class schedule with availability and reservation controls](member_schedule.png)

### Reservations

Confirmed upcoming class cards with dates, availability and cancellation controls. The page also supports reservation history.

![Member reservation list with cancellation controls](member_bookings.png)

### Membership offers

Offer comparison with exact RON prices, durations, entitlements and selection for Stripe sandbox Hosted Checkout.

![Member membership offer selection](member_subscriptions.png)

### Active membership

Captured membership terms, access dates, benefits, a payment-verification message and the control for cancelling automatic renewal. The screenshot does not establish a new payment executed by the release verification run.

![Member active membership details and recurring-subscription cancellation control](member_active_subscription.png)

### Trainer requests

Trainer discovery, specializations, request feedback and pending-request status.

![Member trainer directory with a pending coaching request](member_trainers.png)

### Assigned workout

The assigned exercise plan with sets/repetitions, followed by static generic workout cards. The generic cards are demonstration content.

![Member assigned workout exercises and generic workout cards](member_workout.png)

## Trainer functionality

### Dashboard

Active-client and pending-request counts, class totals, request decisions and upcoming classes.

![Trainer dashboard with request decisions and class summary](trainer_dashboard.png)

### Clients and requests

Pending requests with acceptance/rejection controls alongside the trainer's active client list.

![Trainer coaching requests and active clients](trainer_clients.png)

### Group classes

Class creation form, scheduled-class capacity/status and deletion controls for owned classes. Class modification also exists in the backend API; an editing form is not shown.

![Trainer group-class creation form and class list](trainer_classes.png)

### Training plans

Plan creation for an assigned client, with editable exercise rows and set/repetition fields. This is a creation form, not an existing-plan editor.

![Trainer exercise-plan creation form](trainer_plans.png)

## Administrator functionality

### Dashboard

Six backend-derived indicators: registered users, members with active access, verified monthly sandbox revenue, paid subscription periods, upcoming classes and registered trainers. Revenue includes verified initial payments and renewals at their historical amounts.

![Administrator dashboard with operational and sandbox billing indicators](admin_dashboard.png)

### Users

Registered accounts, search and role filtering, membership status/type and trainer activity counters. The visible addresses use the `example.test` domain.

![Administrator account table with role and membership information](admin_users.png)

### Membership offers

Offer prices, durations, benefits and availability, with editing, archival/reactivation and offer-creation actions.

![Administrator membership offer management](admin_memberships.png)

The separate Reports and Notifications pages are demonstration-only and are not represented as working features in this gallery.

## Authentication

### Login

Shared session-login screen. The component supplies example-email and masked-dot placeholders; no plaintext password is visible in the capture.

![FitCore session-login screen](login.png)

## Privacy review

All originals were visually inspected without modification. No plaintext passwords, API keys, session/CSRF tokens, card details, browser address bars or developer consoles were visible. No PNG text or EXIF metadata chunks were found.

Account labels are visible throughout. `member_dashboard.png` includes a weight and fitness goal; `trainer_dashboard.png` and `trainer_clients.png` include client names and goals. `member_active_subscription.png` and `admin_users.png` show membership information. Although the captures use test/demo-labelled accounts and the visible administrator-table emails use `example.test`, confirm that the identities and fitness/membership data are synthetic or approved for publication. Test labels alone do not establish consent. Original images have been preserved byte-for-byte; no redaction or deletion was performed.
