# mq-demo

A demo Spring Boot application showing:

- IBM MQ pub/sub consumer via `@JmsListener`
- extensible event orchestration using handlers (`NEW`, `UPDATE`, `DELETE`)
- PostgreSQL transactional upsert and soft delete
- CSV seeder using Spring Batch
- optional enrichment hook with retry support
- Docker Compose for PostgreSQL and IBM MQ

## Architecture

```text
IBM MQ Topic -> JmsListener -> Parser -> EventOrchestrator -> EventHandler -> Transactional Service -> PostgreSQL
CSV File     -> Spring Batch Reader/Processor/Writer ----------^ 
```

## Main design choices

- `NEW` and `UPDATE` both go through upsert for resiliency.
- `DELETE` uses a separate handler and performs a soft delete.
- PostgreSQL enforces idempotency with `ON CONFLICT DO UPDATE`.
- MQ processing is designed for at-least-once delivery and idempotent writes.
- Seeder processing uses chunk-based transactions through Spring Batch.

## Folder structure

```text
src/main/java/com/example/mqdemo
├── application
├── batch
├── config
├── domain
├── messaging
├── support
└── web
```

## Run infra

```bash
docker compose up -d
```

This starts:

- PostgreSQL on `localhost:5432`
- IBM MQ on `localhost:1414`
- IBM MQ web console on `https://localhost:9443/ibmmq/console`

Default demo credentials configured in compose:

- MQ app user: `app` / `passw0rd`
- MQ admin user: `admin` / `passw0rd`
- Postgres: `mqdemo` / `mqdemo`

## Important note on the MQ image

IBM documents the current developer image through the IBM Container Registry, and notes that the older Docker Hub images are deprecated. This compose file uses `icr.io/ibm-messaging/mq:latest` for that reason. IBM’s docs describe the developer image in the IBM Container Registry, and IBM also notes the old Docker Hub path is deprecated. citeturn532262search0turn532262search1

On some Apple Silicon setups, you may need to adjust the image/platform strategy depending on what your Docker host supports. A recent IBM sample README explicitly calls out `icr.io/ibm-messaging/mq:latest` and notes architecture considerations for macOS Silicon. citeturn532262search8turn532262search5

## Build and run the app

```bash
mvn clean package
java -jar target/mq-demo-0.0.1-SNAPSHOT.jar
```

Or run directly:

```bash
mvn spring-boot:run
```

## App endpoints

### Publish sample MQ events

```bash
curl -X POST http://localhost:8080/api/demo/events/sample/new
curl -X POST http://localhost:8080/api/demo/events/sample/update
curl -X POST http://localhost:8080/api/demo/events/sample/delete
```

These publish to the configured topic, and the same app consumes them back via the durable subscription.

### Trigger the CSV seed job

```bash
curl -X POST "http://localhost:8080/api/demo/seed?path=src/main/resources/sample-data/customers.csv"
```

### View stored records

```bash
curl http://localhost:8080/api/demo/records
```

### View processing errors

```bash
curl http://localhost:8080/api/demo/errors
```

## Example MQ payload

```json
{
  "eventId": "evt-1001",
  "eventType": "NEW",
  "aggregateKey": "CUST-001",
  "eventTime": "2026-04-21T08:30:00Z",
  "sourceSystem": "CRM",
  "payload": {
    "name": "Alice",
    "status": "ACTIVE",
    "enrich": true
  }
}
```

## How the transactions work

- The database write is ACID within a local PostgreSQL transaction.
- The JMS listener is configured as transacted.
- The design intentionally relies on idempotent database upserts for safe redelivery handling.
- The seeder commits in chunks through Spring Batch.

Spring Boot’s JMS reference covers the `ConnectionFactory`/listener setup, Spring Framework documents JMS integration and listener containers, Spring Batch documents chunk-oriented processing and transaction boundaries, and PostgreSQL documents `INSERT ... ON CONFLICT` plus the `READ COMMITTED` behavior of `ON CONFLICT DO UPDATE`. citeturn383409search0turn383409search4turn383409search1turn383409search3turn383409search7

## Suggested next improvements

- add Testcontainers integration tests
- add a dead-letter/error publisher for non-retryable MQ failures
- add a dedupe table for processed event ids if you need stricter replay control
- split enrichment into a separate async flow if it becomes slow or optional
- add Flyway repeatable scripts for MQ demo object creation if you externalize MQ object setup
