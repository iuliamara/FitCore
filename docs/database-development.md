# FitCore database development

Task 02 keeps SQLite, Spring Data JPA and JOINED user inheritance. Historical
databases are not application inputs. New databases are created only at the
profile-specific locations below, migrated by Flyway, then validated by Hibernate.
There is no historical import, automatic baseline, destructive reset or automatic
reseed on restart.

## Database selection and profiles

| Profile | Default absolute location | Required filename | Demo accounts |
| --- | --- | --- | --- |
| dev (default) | user home/.fitcore/development/fitcore-dev.db | fitcore-dev.db | Never |
| demo (explicit active profile required) | user home/.fitcore/demo/fitcore-demo.db | fitcore-demo.db | Only on initial empty-demo startup |
| test | No default: tests provide temporary absolute paths | fitcore-test.db | Never |

FITCORE_DB_PATH overrides the default directory but must be an absolute path with
the matching filename. Selection does not depend on the launch directory. Exactly
one of dev/demo/test may be selected. The application rejects relative paths,
legacy fitcore.db names, symbolic-link targets, non-files, unversioned populated
databases and databases marked for another environment. A read-only preflight
checks an existing file before constructing the writable pool or running Flyway.
The custom DataSource uses FITCORE_DB_PATH, not legacy spring.datasource.url.

Do not rename, alias or repurpose either historical file. Their original locations
are the project-root fitcore.db and backend/fitcore.db. Both remain unchanged and
are excluded from Git. No application or test command in this task uses them.

## Environment variables

| Variable | Default and purpose |
| --- | --- |
| SPRING_PROFILES_ACTIVE | dev by default; explicitly select demo to permit fixtures |
| FITCORE_DB_PATH | Profile-specific path above; required for test |
| FITCORE_SERVER_PORT | 8081; HTTP remains bound to 127.0.0.1 |
| FITCORE_DB_INITIALIZE | true; false refuses absent or uninitialized databases |
| FITCORE_MIGRATIONS_ENABLED | true; false is only useful with an already migrated, valid database |
| FITCORE_DB_FOREIGN_KEYS | true; false is rejected |
| FITCORE_DB_BUSY_TIMEOUT_MS | 5000; SQLite lock wait |
| FITCORE_DB_CONNECTION_TIMEOUT_MS | 30000; pool acquisition wait |
| FITCORE_DB_POOL_SIZE | 1; configurable from 1 to 8 |
| FITCORE_DB_JOURNAL_MODE | WAL; DELETE also supported |
| FITCORE_DB_SYNCHRONOUS | NORMAL; FULL also supported |
| FITCORE_LOG_LEVEL | INFO |
| FITCORE_SHOW_SQL / FITCORE_SQL_LOG_LEVEL | false / OFF; bind-value logging remains OFF |
| FITCORE_DEMO_PASSWORD | No default; disposable password required for first demo initialization only |
| FITCORE_DEMO_REFERENCE_DATE | Empty uses initialization day; optional ISO date fixes fixture clock |
| FITCORE_DEMO_DAYS | 365; range 1–365, two classes per day |
| FITCORE_TIME_ZONE | Europe/Chisinau; demonstration clock zone |
| FITCORE_LOCAL_MEMBERSHIPS_ENABLED | false in dev/test; explicit demo defaults true; enable only for local membership simulation, never payment-backed operation |

The tracked .env.example is a reference template. Spring Boot does not
automatically load .env files: set variables in PowerShell or your process
environment. Never put real credentials in the template or commit local env files.
Hibernate ddl-auto=validate is intentional and enforced; create/update are refused.
Spring SQL initialization is disabled so schema.sql/data.sql cannot silently run.

## Schema and migrations

Spring Boot 3.2.5 manages Flyway Core 9.22.3, whose JAR includes SQLite support.
The existing Xerial JDBC 3.45.2.0 and Hibernate SQLite dialect 6.4.4.Final are kept.
No Flyway Gradle plugin, external database service or additional test framework is
needed. Sources: [Boot dependency versions](https://docs.spring.io/spring-boot/docs/3.2.5/reference/html/dependency-versions.html)
and [Flyway SQLite reference](https://documentation.red-gate.com/flyway/reference/database-driver-reference/sqlite).

Production migrations live in backend/src/main/resources/db/migration/.
V1__initial_schema.sql creates eleven domain tables plus environment metadata and
a demo seed ledger. Flyway creates flyway_schema_history and records versions,
checksums and outcomes. Migrations run before JPA initializes. Hibernate validates
the resulting mapped tables instead of altering them.

Task 03 adds Java V2 credentials; Task 06 adds Java V3 membership terms; Task 07
adds Java V4 Stripe Checkout. Add V5 or later for new changes; never edit a
migration already applied to a persistent database. Automatic baseline and Flyway
clean are disabled. Migration errors fail startup. Stop other application
instances before migrating a file: Flyway's SQLite integration does not support
concurrent migration locking. No separate migration command is required.

SQLite has limited ALTER TABLE support. Future table rebuilds must explicitly
preserve/copy data and constraints in reviewed migrations. Hibernate validation
checks mapped columns/types, but does not establish every index, trigger, CHECK,
foreign key or cross-table invariant; focused tests verify those separately.

Hibernate's JOINED bulk-query strategy otherwise creates five auxiliary HT/HTE
tables even with schema validation selected. Automatic creation/drop of these
helpers is disabled, and bulk updates/deletes use the inline strategy. Current
entity persistence does not need them and is covered by tests. Future bulk HQL
INSERT operations on JOINED users require an explicitly designed strategy and
migration; they are not used by the current application.

SQLite INTEGER stores signed 64-bit values. Identity and relationship DDL uses
INTEGER explicitly, with Long Java identifiers retained. This also avoids the
Xerial metadata mismatch between declared BIGINT and reported JDBC INTEGER.
Boolean fields use the existing integer converter and 0/1 checks. DATE/TIMESTAMP
columns retain the JPA types; Xerial stores integer milliseconds and Hibernate
JDBC timezone is UTC. Application LocalDateTime values still represent local
wall-clock times, not offset-bearing instants.

## Integrity established now

- Primary keys and required relationship references.
- Foreign keys from subtypes to users and from domain records to the correct
  client/trainer/class/offer/plan tables.
- Case-insensitive ASCII email uniqueness, nonblank account fields and valid roles.
- Subtype insert/update role checks and prevention of incompatible parent role edits.
- Positive durations, capacities, exercise sets/repetitions, bounded available places,
  valid 0/1 flags, recognized status values and membership date ordering.
- Exact integer RON prices, valid membership periods/states and nonoverlapping
  OPEN periods (V3). New purchasable offers require positive prices; legacy zero
  offers are preserved but archived for review. Zero measurements remain compatible with signup.
- Indexes for role, date, owner, status and relationship queries.
- Foreign keys enabled on every pooled connection and checked at pool startup.

Historical invalid records are not copied or used to weaken these constraints.
Deleting referenced records may now be rejected rather than creating orphans.

## Constraint status and deliberately deferred work

| Constraint | Why it needs a later coordinated change |
| --- | --- |
| Unique client/class reservation | Current service decrements capacity separately; a late uniqueness failure needs transactional rollback |
| Membership interval overlap | Resolved in Task 06 by transactional operations and overlap triggers; adjacent future periods remain allowed |
| One accepted coaching relationship | Acceptance updates multiple rows and lacks atomic transitions |
| Unique pending client/trainer request | Request lifecycle, retry behavior and transitions must be defined together |
| One active workout plan | Current creation leaves previous plans active; version/current-plan policy must change first |
| Availability equals capacity minus reservations | Requires coordinated booking, cancellation and capacity changes |
| Every base user must have a subtype at commit | JOINED inserts parent first; SQLite cannot express that conditional deferred assertion directly |
| Further booking/coaching lifecycle policies | Separate later tasks; email normalization and membership validity/entitlements are now implemented |

Child-to-parent integrity and role compatibility are enforced now. Complete
parent/subtype creation is covered by JPA persistence and tests, rather than a
trigger that would reject valid intermediate JOINED inserts. Task 06 replaces
the former Double prices with integer bani and a fixed RON currency.

## Synthetic demonstration data

DemoDataInitializer runs only for an explicit demo profile with fixtures enabled.
It initializes empty domain tables in one transaction and records seed version 1,
reference date and fixture horizon in demo_seed_history. Existing seed history
causes a no-op, even if the supplied clock/password/horizon changes. Nonempty
unseeded domain tables cause a clear failure; no records are replaced.

| Records | Default count |
| --- | ---: |
| Users | 8: five members, two trainers, one administrator; original IDs 1..7 retained |
| Membership offers | 4: Basic 30 days, Full 90 days, VIP Annual 365 days, archived offer |
| Client memberships | 5: three active, one expired, one historical |
| Group classes | 732: two past and two per day for 365 days |
| Reservations | 1097: two past and three per fixture day |
| Coaching relationships | 4: two accepted, one pending, one rejected |
| Workout plans / exercises | 2 assigned plans / 6 exercises |

All accounts and names are synthetic. The account identifiers are:

| Server-assigned role | Account |
| --- | --- |
| CLIENT | member.active@example.test |
| CLIENT | member.pending@example.test |
| CLIENT | member.basic@example.test |
| CLIENT | member.expired@example.test |
| CLIENT | member.none@example.test (fresh Task 06 demos only; no membership) |
| ANTRENOR | trainer.one@example.test |
| ANTRENOR | trainer.two@example.test |
| ADMIN | admin@example.test |

Use the disposable password you supplied during initialization (minimum 12
characters, maximum 72 UTF-8 bytes). Initialization encodes it with BCrypt and
never prints it. Task 03 adds session authentication, CSRF and resource access
checks. V2 upgrades supported V1 databases once, preserving their seed history
and all domain relationships. See [security](security.md) for the migration and
explicit local recovery procedure. Keep development/demo environments local.

Dates derive from the initialization day in the configured zone. Daily fixtures
and annual memberships keep a saved demo useful for up to a year without rewriting
existing activity. Fixed-reference tests use a documented synthetic date. To
refresh a demo beyond its fixture horizon, initialize a NEW disposable directory.

## PowerShell startup commands

Run from the project root with the Task 01 JDK/Node toolchain selected.

Development mode, empty database with no synthetic accounts:

~~~powershell
$env:FITCORE_DB_PATH = Join-Path $PWD.Path '.fitcore-data\development\fitcore-dev.db'
.\backend\gradlew.bat -p backend bootRun --args='--spring.profiles.active=dev'
~~~

Demonstration mode, using a new/previously initialized disposable database:

~~~powershell
$env:FITCORE_DB_PATH = Join-Path $PWD.Path '.fitcore-data\demo\fitcore-demo.db'
$demoSecret = Read-Host 'Disposable local demo password' -AsSecureString
$env:FITCORE_DEMO_PASSWORD = [System.Net.NetworkCredential]::new('', $demoSecret).Password
try {
    .\backend\gradlew.bat -p backend bootRun --args='--spring.profiles.active=demo'
} finally {
    Remove-Item Env:FITCORE_DEMO_PASSWORD -ErrorAction SilentlyContinue
}
~~~

The password is needed only for a fresh demo. Changing it later does not reset
stored accounts. Stop the server with Ctrl+C. Do not start two backends against
the same file at the same time.

In another PowerShell terminal, from the root:

~~~powershell
npm.cmd ci
npm.cmd run dev -- --port 5173 --strictPort
~~~

Open http://localhost:5173. Keep backend port 8081 for the existing same-origin
Vite /api proxy. Task 03 corrected the trainer identity storage-key issue;
some administrative screens still contain demonstration data.

The limited runtime smoke test also confirmed that the existing trainer
classes-today query returns zero while the general timetable contains today's
class. Its SQLite DATE(...) expression does not interpret the existing integer
millisecond timestamp storage correctly. General and upcoming class reads work;
the query correction is deferred rather than changing scheduling logic here.

Optional fixed reference date, before the FIRST initialization of a new demo:

~~~powershell
$env:FITCORE_DEMO_REFERENCE_DATE = '2031-04-05'
~~~

Remove that variable to use the current day on a subsequent NEW initialization.
It controls fixture generation, not the existing business services' system clocks.

## Tests and verification

~~~powershell
# All database tests use JUnit temporary directories and explicit profile paths.
.\backend\gradlew.bat -p backend test --no-daemon

# Full build includes those isolated tests.
.\backend\gradlew.bat -p backend clean build --no-daemon
npm.cmd run lint
npm.cmd run build
~~~

Tests cover fresh migrations, repeatability, successful upgrades, failed-migration
rollback, all repositories, JOINED entities, actual pooled foreign-key settings,
invalid references/emails/numbers/roles, fixed-clock seeding, capacity/ownership
consistency, seed rollback, restart preservation, legacy-name rejection and
cross-profile protection. No test opens either real historical file. Test-only
V90/V91 migration probes stay under src/test/resources and are not packaged.

The optional Python standard-library inspector takes an explicit absolute path
and prints only schema/counts/integrity summaries, never account records:

~~~powershell
# Stop the database-owning application first; live sidecars are rejected.
python .\inspect_db.py "$env:FITCORE_DB_PATH"
~~~

## Safe fresh-demo procedure

No delete/reset command is provided. Stop the application, select a new absolute
directory, and start the explicit demo profile as above. This preserves the old
demo and both historical databases:

~~~powershell
$demoDirectory = Join-Path $PWD.Path ('.fitcore-data\demo-' + [Guid]::NewGuid().ToString('N'))
$env:FITCORE_DB_PATH = Join-Path $demoDirectory 'fitcore-demo.db'
# Then run the demo startup block above WITHOUT replacing this FITCORE_DB_PATH.
~~~

Do not delete a database or its sidecars while a process has it open. No populated
database, private environment file or verification artifact belongs in Git.
Migrations, fixture source, tests, application properties, .env.example and wrapper
files remain trackable.

Task 02 does not add authentication, authorization, transaction/concurrency
policies, payment/reporting/notification features, or UI changes. Referential
constraints may surface existing service defects rather than silently accepting
inconsistent data. These remain later development work.

## V3 membership upgrade and current guarantees

Task 06 transactionally rebuilds only tipuri_abonament and abonamente_clienti,
removes floating-price/active-flag persistence there, and adds offer_entitlements
and membership_entitlements. Integer UTC epoch milliseconds represent access
periods; membership validity no longer uses the old DATE/active-flag query.
Class/plan/date representations elsewhere remain unchanged.

V3 preserves existing IDs, FKs, numeric date instants and AUTOINCREMENT high-water
marks. Decimal-to-bani conversion is HALF_UP. Unknown historical acquisition
amounts remain null; observed legacy terms are explicitly estimated. Unknown
legacy offer tiers receive no inferred benefits and require administrator review.
Conflicting open legacy periods fail safely instead of selecting a winner.
Migration tests verify repeat execution and rollback after table rebuild begins.

Overlap triggers permit adjacent/nonoverlapping future OPEN periods while
rejecting conflicts for the same client. Terms and terminal transitions are
immutable; FKs/code/state/range constraints are tested independently of Hibernate.
Replacement is transactional. Actual concurrent SQLite request tests verify
acquisition, renewal and replacement invariants; booking allocation concurrency
remains outside this change.

Existing demo seed history still prevents reseeding: supported V2 demo copies
upgrade without adding the new no-membership fixture or changing accounts.
Fresh demos append member.none@example.test after the original seven IDs.
Passwords remain encoded. Natural expiry leaves history intact and grants no
current benefits, without a scheduler.

See [membership lifecycle](membership-lifecycle.md) for full field, time,
snapshot, error/API and local activation policies and [Task 06 verification](task06-verification.md)
for supported-copy upgrade and historical database hash evidence.

## V4 sandbox billing persistence

Task 07 registers V4__stripe_checkout with an explicit checksum. It adds only
billing_customers, billing_mappings, billing_attempts, billing_payments and
billing_events, with FKs, exact positive integer RON amounts, valid states,
unique external identifiers, one Customer per member/scope, one pending initial
attempt per member/scope, and unique invoice/attempt/payment/subscription grants.
Indexes support owner lookups and event recovery.

V4 transactionally rebuilds the membership/entitlement tables only to extend the
source CHECK with VERIFIED_BILLING, preserving rows, predecessor links, IDs,
AUTOINCREMENT high-water mark, indexes, immutable-term and overlap triggers. It
does not disable FKs, edit V1–V3, alter credentials, reseed supported demos or
invent payments for historical periods. Hibernate still uses validate.

Fresh initialization, V3→V4 upgrade/repeatability, actual application restart and
SQLite constraints are tested. The supported Task 06 copy upgrade additionally
compares every existing domain table's complete ordered contents before/after,
with quick_check=ok, no FK violations and five empty new billing tables. The two
original fitcore.db files are hash-only evidence, never runtime targets.

Outgoing Stripe calls happen outside SQLite write transactions. Fulfillment
atomically commits membership, benefit snapshot, initial payment and attempt;
signed receipts are durable before processing and marked processed only afterward.
Transient failures retain retry state. Later lifecycle events are deferred,
not applied. See [Stripe Checkout](stripe-checkout.md) and
[Task 07 verification](task07-verification.md) for precise guarantees and limits.
