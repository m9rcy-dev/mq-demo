# JPA / Hibernate Gotchas

This project originally persisted the seed-data path with direct JDBC upserts. It now uses Spring Data JPA backed by Hibernate for:

- `business_facilities`
- `card_accounts`
- `cards`

That gives the codebase repository boundaries closer to a typical Hibernate application, but it also changes the failure modes and tuning points.

## What Changed

Old style:

- SQL was explicit
- PostgreSQL `insert ... on conflict do update` behavior was explicit
- each batch write was controlled directly with `NamedParameterJdbcTemplate`
- no persistence context existed between reads and writes

Current style:

- repository interfaces load existing rows first
- the service updates managed entities in memory
- Hibernate decides whether to issue `insert` or `update`
- batching depends on Hibernate settings and entity state, not on hand-written SQL
- `created_at` / `updated_at` on the card-side tables are owned by Hibernate through `@CreationTimestamp` and `@UpdateTimestamp`

## Main Gotchas

### 1. There is no database-native upsert anymore

With JDBC, the old repository used PostgreSQL `on conflict` and let the database resolve duplicates directly.

With JPA, `BusinessFacilityCardIngestionService` does this instead:

1. load existing facilities/accounts/cards by business keys
2. build a map of existing entities
3. create missing entities
4. update existing entities
5. call `saveAllAndFlush`

Implications:

- uniqueness still depends on database constraints
- correctness depends on querying by the right business keys first
- concurrent writers can still race and hit unique-constraint exceptions

What to watch:

- if another path inserts the same `external_facility_id`, `account_number`, or `card_number` between the read and flush, JPA can fail at commit time
- if you change the business key strategy, you must update both the repository lookup methods and the service orchestration

### 2. Batch performance is now Hibernate-dependent

Batching is enabled in [application.yml](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/application.yml:13):

- `hibernate.jdbc.batch_size=50`
- `hibernate.order_inserts=true`
- `hibernate.order_updates=true`

That helps, but it is not the same as explicit JDBC batch SQL.

What to watch:

- `saveAllAndFlush` does not mean "one SQL statement"
- Hibernate may still issue many statements
- mixed inserts and updates can reduce batch efficiency
- calling `flush` too often hurts throughput

In this app, batching works reasonably because:

- the Spring Batch chunk size is also `50`
- facilities, accounts, and cards are written in ordered groups
- the transaction is scoped per chunk

If throughput drops, check:

- SQL logs
- actual JDBC batch execution in Hibernate stats
- whether a new code path is flushing too early

### 3. The persistence context now matters

Inside [BusinessFacilityCardIngestionService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/application/BusinessFacilityCardIngestionService.java:1), entities become managed inside a transaction.

That means:

- changes to loaded entities are tracked automatically
- memory use grows with the number of managed entities in a transaction
- stale entity state can surprise you if you expect stateless JDBC behavior

Why this is acceptable here:

- `@Transactional` is at the chunk level
- chunk size is bounded to `50`
- each chunk flushes and completes before the next one

What to avoid:

- very large chunk sizes without retesting memory and flush behavior
- reusing the same transaction for huge imports
- adding extra entity graphs into the same transaction without understanding the cost

### 4. Lazy loading can fail outside a transaction

`CardAccountEntity.facility` and `CardEntity.account` are `LAZY`.

That is usually correct, but it creates the normal Hibernate risk:

- reading a lazy association after the transaction closes can throw `LazyInitializationException`

This app avoids that in the seed loader because:

- the entities are used only inside the ingestion transaction
- we do not expose JPA entities directly to controllers

What to avoid:

- returning JPA entities directly from web endpoints
- logging or serializing lazy associations outside a transaction
- adding `toString`, `equals`, or JSON serialization that walks lazy associations

### 5. Entity lifecycle defaults can hide data issues

The entities still populate some business defaults in `@PrePersist`, for example:

- facility `status`
- account `accountType`, `status`, `openedAt`
- card `cardName`, `status`, `issueDate`

This is convenient, but it also means:

- missing values can be silently defaulted instead of failing fast
- defaults now live partly in Java, not just in SQL/schema design

What to watch:

- if a field should be mandatory from the upstream service, validate it before entity creation
- if another writer bypasses JPA, it will not get these Java-side defaults

### 6. Timestamps are now Hibernate-owned, not database-trigger-owned

For `business_facilities`, `card_accounts`, and `cards`:

- `created_at` uses Hibernate `@CreationTimestamp`
- `updated_at` uses Hibernate `@UpdateTimestamp`
- the old database `updated_at` trigger has been removed

That is the common Spring Data / Hibernate approach, but it changes the boundary:

- writes through JPA get timestamps automatically
- direct SQL writers do not
- native queries that bypass normal entity updates may not behave the way you expect

What to watch:

- if you add a native update query later, confirm `updated_at` still changes the way you want
- if you introduce another non-JPA writer for these tables, it must set timestamps itself or rely on explicit SQL
- if you ever move away from Hibernate-specific annotations, this behavior must be replaced deliberately

### 7. `saveAllAndFlush` is not a substitute for explicit transaction design

`saveAllAndFlush` is used so each repository phase completes before the next phase depends on it.

That helps because:

- accounts need persisted facilities
- cards need persisted accounts

But `flush` also means:

- SQL is executed earlier
- constraint violations surface immediately
- write ordering becomes part of service behavior

If someone changes this flow to plain `saveAll`, retest:

- foreign key behavior
- batch ordering
- integration tests for large imports

### 8. Tests now need a real database more often

With direct JDBC, SQL behavior was already close to the database. With JPA, more behavior sits in:

- entity mappings
- lifecycle callbacks
- flush timing
- constraint interaction
- Hibernate batching

That means unit tests alone are less trustworthy.

What matters now:

- keep the Testcontainers-backed integration tests
- keep the 10k CSV seed test
- keep tests that cover restart and skip-limit behavior

If a future change touches:

- entity mapping
- repository lookup methods
- transaction boundaries
- batch size

then run the full Maven suite, not just unit tests.

### 9. Equality and collections need care if you add more entities

These entities currently avoid custom `equals` / `hashCode`, which is safer than getting it wrong.

Common Hibernate trap:

- implementing equality on mutable fields or lazy associations causes broken sets/maps and hard-to-debug behavior

If you later add `equals` / `hashCode`, design it deliberately around stable identifiers and Hibernate proxy behavior.

### 10. DDL is controlled by Flyway, not Hibernate

This app uses:

- `spring.jpa.hibernate.ddl-auto=validate`

So Hibernate validates mappings against the schema, but does not create or alter tables.

That is the right setup for a controlled app, but it means:

- every entity/mapping change must be paired with a Flyway migration
- a mapping that compiles can still fail at startup if the schema is not migrated

Checklist when changing entities:

1. update the entity
2. add the Flyway migration
3. run `make migrate`
4. run `mvn clean test`

### 11. Repository methods are now part of the upsert contract

The upsert behavior depends on these lookups:

- facility by `externalFacilityId`
- account by `accountNumber`
- card by `cardNumber`

If one of those repository methods changes, the import semantics change.

Examples of accidental breakage:

- using a non-unique lookup
- forgetting to include all rows in the `findAllBy...In` prefetch
- changing card matching from `cardNumber` to `cardToken` without changing the service logic

## Test Determinism Note

The mock card enrichment now supports two modes:

- random count mode via `app.enrichment.max-cards`
- fixed count mode via `app.enrichment.fixed-card-count`

For repeatable tests, prefer setting `app.enrichment.fixed-card-count` in the test context. That keeps the persistence path deterministic while leaving the running application free to generate variable dummy card counts.

## Practical Guidance

### Safe things to change

- add new fields to entities and schema together
- adjust chunk size modestly and retest
- add new repository query methods for reuse elsewhere

### Changes that need extra caution

- changing business keys
- changing `LAZY`/`EAGER` fetch settings
- removing `flush` calls
- increasing batch/chunk size significantly
- writing directly with native queries in parallel to this same aggregate
- mixing detached entities from another service layer into this import flow

## Recommended Checks Before Merging

For any future persistence change:

1. run `mvn clean test`
2. run the 10k CSV integration test if the change touches batching or entity mappings
3. verify Flyway migration and entity mapping stay aligned
4. inspect for any new lazy-loading exposure in controller or logging code
5. confirm the lookup keys still match the intended upsert semantics

## In Short

JPA/Hibernate gives cleaner repository boundaries and better alignment with a typical Spring Data app, but you now need to think about:

- persistence context behavior
- flush timing
- lazy loading
- entity defaults
- repository-driven upsert logic
- Hibernate batching instead of explicit JDBC batching

That is manageable here because the import is chunked, transactional, integration-tested, and schema-controlled by Flyway.
