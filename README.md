# mq-demo

Demo Spring Boot application that ingests customer changes from two sources:

- IBM MQ events
- CSV seed files through Spring Batch

The important detail is that both paths converge on the same write service, so CSV and MQ updates follow the same enrichment, audit, and persistence logic.

If you need the JPA/Hibernate-specific tradeoffs and failure modes compared to the old JDBC style, see [JPA_GOTCHAS.md](/Users/m9rcy/dev/spring/mq-demo/JPA_GOTCHAS.md:1).

For the card-side entities, `created_at` and `updated_at` are managed by Hibernate with `@CreationTimestamp` and `@UpdateTimestamp`, not by a database update trigger.

## Architecture

```text
IBM MQ Topic
  -> JmsListener
  -> MqEventParser
  -> EventOrchestrator
  -> handler (NEW / UPDATE / DELETE)
  -> application service
  -> PostgreSQL

CSV file
  -> Spring Batch job: csvSeedJob
  -> step: csvSeedStep
  -> reader: csvSeedReader
  -> processor: CsvSeedProcessor
  -> writer: CsvSeedWriter
  -> BusinessFacilityCardIngestionService
  -> BusinessFacilityRepository / CardAccountRepository / CardRepository
  -> PostgreSQL
```

## Run the app

### Java

Use Java 21 for builds and tests.

The Maven build now enforces Java 21, and Surefire uses the same JVM as Maven so tests do not silently fork onto a different JDK.

### Common workflow

For day-to-day local use, prefer the [Makefile](/Users/m9rcy/dev/spring/mq-demo/Makefile:1):

```bash
make up
make app
```

That starts PostgreSQL and IBM MQ with Docker Compose, then starts the Spring Boot application with Maven.
`make up` also runs an MQ bootstrap step so the local `app` user can publish to and durably subscribe on `demo.topic.events`.

### Make targets

Show the available commands:

```bash
make help
```

Most useful targets:

- `make up` starts PostgreSQL and IBM MQ
- `make down` stops Docker Compose services
- `make reset` stops services and removes volumes
- `make ps` shows container status
- `make logs` tails Docker Compose logs
- `make build` compiles the app
- `make package` builds the runnable jar
- `make app` starts the Spring Boot app with `mvn spring-boot:run`
- `make test` runs the full Maven test suite
- `make migrate` applies Flyway migrations to the local database
- `make migrate-info` shows Flyway migration status
- `make mq-bootstrap` creates MQ topic objects and grants the local MQ `app` user publish and subscribe permissions
- `make seed` triggers the CSV seed endpoint

`make build`, `make package`, `make app`, `make test`, `make migrate`, and `make migrate-info` all fail fast if your shell is not using Java 21.

### Start infrastructure manually

If you do not want to use `make`, start infrastructure directly:

```bash
docker compose up -d
```

If you start Docker Compose manually, run the MQ bootstrap once after startup:

```bash
make mq-bootstrap
```

### Start the application

Using `make`:

```bash
make app
```

Using Maven directly:

```bash
mvn spring-boot:run
```

Or build and run the jar:

```bash
mvn clean package
java -jar target/mq-demo-0.0.1-SNAPSHOT.jar
```

### Run migrations manually

Flyway migrations run automatically on app startup, but you can also run them explicitly:

```bash
mvn flyway:migrate
```

Or:

```bash
make migrate
```

### Typical local startup

For a clean local run:

```bash
make up
make migrate
make app
```

If the database volume is stale and local credentials no longer match:

```bash
make reset
make up
make app
```

If MQ was already initialized with older permissions, `make reset` is also the cleanest way to recreate the local queue manager volume before reapplying the bootstrap.

## CSV Loader Overview

The CSV loader is implemented with Spring Batch because it gives the app:

- chunk-based transactions
- restart metadata in the database
- job execution tracking
- async launch without holding an HTTP request open

The Spring Batch metadata tables such as `batch_job_instance` and `batch_job_execution` are now created by Flyway in [V3__create_spring_batch_metadata.sql](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/db/migration/V3__create_spring_batch_metadata.sql:1). The app no longer relies on Spring Boot's automatic schema initializer for those tables.

The batch configuration lives in [BatchConfig.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/config/BatchConfig.java:29).

### Component diagram

```mermaid
flowchart LR
    Trigger["HTTP trigger or scheduler"]
    Controller["DemoController / SeedJobScheduler"]
    Service["SeedJobService"]
    Launcher["TaskExecutorJobLauncher"]
    Job["csvSeedJob"]
    Step["csvSeedStep"]
    Reader["FlatFileItemReader<br/>csvSeedReader"]
    Processor["CsvSeedProcessor"]
    Enrichment["CardEnrichmentService<br/>(mock)"]
    Tokenizer["CardTokenizationService<br/>(mock)"]
    Writer["CsvSeedWriter"]
    Ingestion["BusinessFacilityCardIngestionService"]
    FacilityRepo["BusinessFacilityRepository"]
    AccountRepo["CardAccountRepository"]
    CardRepo["CardRepository"]
    BatchMeta["Spring Batch metadata tables"]
    DomainDb["business_facilities / card_accounts / cards"]

    Trigger --> Controller
    Controller --> Service
    Service --> Launcher
    Launcher --> Job
    Job --> Step
    Step --> Reader
    Step --> Processor
    Processor --> Enrichment
    Processor --> Tokenizer
    Step --> Writer
    Writer --> Ingestion
    Ingestion --> FacilityRepo
    Ingestion --> AccountRepo
    Ingestion --> CardRepo
    FacilityRepo --> DomainDb
    AccountRepo --> DomainDb
    CardRepo --> DomainDb
    Job --> BatchMeta
    Step --> BatchMeta
```

### Sequence diagram

```mermaid
sequenceDiagram
    participant Trigger as HTTP or Scheduler
    participant Seed as SeedJobService
    participant Launch as asyncJobLauncher
    participant Batch as csvSeedJob / csvSeedStep
    participant Reader as csvSeedReader
    participant Proc as CsvSeedProcessor
    participant Enrich as CardEnrichmentService
    participant Token as CardTokenizationService
    participant Writer as CsvSeedWriter
    participant Ingest as BusinessFacilityCardIngestionService
    participant FacilityRepo as BusinessFacilityRepository
    participant AccountRepo as CardAccountRepository
    participant CardRepo as CardRepository
    participant DB as PostgreSQL

    Trigger->>Seed: launch(path)
    Seed->>DB: inspect batch metadata
    Seed->>Launch: run or restart job
    Launch-->>Trigger: accepted / async execution
    Launch->>Batch: start csvSeedJob
    Batch->>Reader: open(path)
    loop for each chunk
        Reader-->>Batch: CsvSeedRow
        Batch->>Proc: process(row)
        Proc->>Enrich: enrichCards(row)
        Enrich-->>Proc: 0..n card details
        loop for each card
            Proc->>Token: tokenize(cardNumber)
            Token-->>Proc: cardToken
        end
        Proc-->>Batch: BusinessAccountCardsCommand
        Batch->>Writer: write(chunk)
        Writer->>Ingest: upsertBatch(commands)
        Ingest->>FacilityRepo: upsertBatch(facilities)
        Ingest->>AccountRepo: upsertBatch(accounts)
        Ingest->>CardRepo: upsertBatch(cards)
        FacilityRepo->>DB: upsert facilities
        AccountRepo->>DB: upsert accounts
        CardRepo->>DB: upsert cards
        Batch->>DB: commit chunk + persist execution context
    end
    Batch->>DB: mark job complete or failed
```

### CSV format

Sample files:

- [businessAccount.csv](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/sample-data/businessAccount.csv:1)
- [businessAccount-1000.csv](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/sample-data/businessAccount-1000.csv:1)

Expected columns:

```csv
businessfacilityid,businessName,accountNumber
```

### How a row is processed

1. `csvSeedReader` opens the file whose path is passed as a job parameter.
2. It skips the header row and maps each line into `CsvSeedRow`.
3. `CsvSeedProcessor` validates the row, calls the mock card enrichment service, and tokenises each returned card number.
4. `CsvSeedWriter` hands the chunk to `BusinessFacilityCardIngestionService`.
5. The ingestion service upserts facilities, then accounts, then cards through Spring Data JPA repositories backed by Hibernate.
6. Each repository upserts existing rows so reruns and restarts are safe.

The mock [CardEnrichmentService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/application/CardEnrichmentService.java:1) now generates seeded pseudo-random dummy cards per row. That means:

- each input row can yield `0..3` cards
- card names, cardholders, statuses, and dates vary across rows
- the output is still deterministic for the same CSV row, so tests and restarts stay stable

The card count is configurable:

- `app.enrichment.max-cards=3` keeps the app in random mode and caps generated cards per row
- `app.enrichment.fixed-card-count` forces an exact number of cards per row and is useful for tests

Relevant classes:

- [BatchConfig.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/config/BatchConfig.java:34)
- [CsvSeedProcessor.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/CsvSeedProcessor.java:8)
- [CsvSeedWriter.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/CsvSeedWriter.java:10)
- [CardEnrichmentService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/application/CardEnrichmentService.java:1)
- [CardTokenizationService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/application/CardTokenizationService.java:1)
- [BusinessFacilityCardIngestionService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/application/BusinessFacilityCardIngestionService.java:1)
- [BusinessFacilityRepository.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/domain/repository/BusinessFacilityRepository.java:1)
- [CardAccountRepository.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/domain/repository/CardAccountRepository.java:1)
- [CardRepository.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/domain/repository/CardRepository.java:1)

The card-side persistence now uses Spring Data JPA with Hibernate batching enabled via `spring.jpa.properties.hibernate.jdbc.batch_size`.

The `cards` table stores both the raw `card_number` and the tokenized `card_token`.

## How Spring Batch Is Triggered

Spring Batch does not auto-run the job on application startup.

That is controlled by [application.yml](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/application.yml:8):

```yaml
spring:
  batch:
    jdbc:
      initialize-schema: never
    job:
      enabled: false
```

`initialize-schema: never` is important here: Spring Batch still uses those tables at runtime, but Flyway owns their DDL so the schema is versioned with the rest of the database.

So the job only starts through one of these explicit triggers.

### 1. Manual HTTP trigger

Endpoint in [DemoController.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/web/DemoController.java:57):

```http
POST /api/demo/seed?path=src/main/resources/sample-data/businessAccount.csv
```

Example:

```bash
curl -X POST "http://localhost:8080/api/demo/seed?path=src/main/resources/sample-data/businessAccount.csv"
```

Or use the larger 1k-row sample:

```bash
curl -X POST "http://localhost:8080/api/demo/seed?path=src/main/resources/sample-data/businessAccount-1000.csv"
```

The controller calls `SeedJobService.launch(path)` and returns `202 Accepted`.

It returns immediately because the job uses the async launcher bean `asyncJobLauncher`, which is a `TaskExecutorJobLauncher`.

### 2. Scheduled trigger

Scheduler in [SeedJobScheduler.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/SeedJobScheduler.java:7)

Scheduling is enabled application-wide in [MqDemoApplication.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/MqDemoApplication.java:7) via `@EnableScheduling`.

Current config in [application.yml](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/application.yml:27):

```yaml
app:
  seed:
    schedule:
      cron: "-"
      path: src/main/resources/sample-data/businessAccount.csv
```

How it works:

- if `cron` is `"-"`, the scheduled seed job is effectively disabled
- if `cron` is changed to a real cron expression, Spring calls `runScheduledSeed()`
- the scheduler then calls `seedJobService.launch(path)`
- if `path` is blank, the scheduler does nothing

So both manual and scheduled runs go through the same service and follow the same restart rules.

## What `SeedJobService` Actually Does

The orchestration logic is in [SeedJobService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/SeedJobService.java:29).

When `launch(path)` is called, the service:

1. recovers stale running executions
2. checks whether the same path is already running
3. returns `ALREADY_RUNNING` if one exists
4. checks whether the latest execution for that path is restartable
5. restarts it if the status is `FAILED` or `STOPPED`
6. otherwise starts a new execution with job parameters `path` and `attempt`

This means the app does not blindly create a new batch run every time.

## Chunking and Transactions

Chunking is configured in [BatchConfig.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/config/BatchConfig.java:51):

```java
.<CsvSeedRow, BusinessAccountCardsCommand>chunk(chunkSize, transactionManager)
```

Default chunk size in [application.yml](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/application.yml:26):

```yaml
app:
  seed:
    chunk-size: 50
    skip-limit: 5
```

With chunk size `50`, Spring Batch behaves like this:

1. read up to 50 rows
2. process them
3. write them
4. commit that chunk
5. continue with the next 50

If a row fails inside a chunk:

- that chunk rolls back
- already committed chunks stay committed
- the job execution fails

Validation failures are skippable up to `app.seed.skip-limit`.
Once that limit is exceeded, the loader stops and the step fails.

## Restart Behavior

Restart behavior depends on Spring Batch metadata stored in PostgreSQL.

Important details:

- job name: `csvSeedJob`
- identifying parameter: `path`
- tracking parameter: `attempt`

If a prior execution for the same path failed or was stopped, `SeedJobService` uses `JobOperator.restart(...)` instead of starting from scratch.

This allows Spring Batch to resume from the last committed state rather than reprocessing the whole file.

## Stale Execution Recovery

If a pod dies while a job is marked `STARTING`, `STARTED`, or `STOPPING`, the metadata can block future launches.

To handle that, `SeedJobService` marks old running executions as failed when they are older than:

```yaml
app:
  seed:
    stale-execution-threshold: PT5M
```

Default: 5 minutes.

That lets a later trigger restart the failed execution.

## Status Endpoints

Start a job:

```bash
curl -X POST "http://localhost:8080/api/demo/seed?path=src/main/resources/sample-data/businessAccount.csv"
```

```bash
curl -X POST "http://localhost:8080/api/demo/seed?path=src/main/resources/sample-data/businessAccount-1000.csv"
```

List executions:

```bash
curl "http://localhost:8080/api/demo/seed/executions?path=src/main/resources/sample-data/businessAccount.csv"
```

Get one execution:

```bash
curl "http://localhost:8080/api/demo/seed/executions/1"
```

The execution view includes:

- execution id
- job name
- status
- path
- attempt
- create/start/end times
- exit code
- exit description

## MQ Path

The MQ side is separate from Spring Batch.

Sample endpoints:

```bash
curl -X POST http://localhost:8080/api/demo/events/sample/new
curl -X POST http://localhost:8080/api/demo/events/sample/update
curl -X POST http://localhost:8080/api/demo/events/sample/delete
```

Those publish demo MQ messages, which are then consumed by the app through the JMS listener stack.

## Key Config

[application.yml](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/application.yml:1) contains the main switches:

- `spring.batch.job.enabled=false`
- `app.seed.chunk-size=50`
- `app.seed.skip-limit=5`
- `app.seed.stale-execution-threshold=PT5M`
- `app.seed.schedule.cron=-`
- `app.seed.schedule.path=src/main/resources/sample-data/businessAccount.csv`
- datasource and MQ connection settings

## Testing

Run the full suite with:

```bash
mvn test
```

The Maven test build now bakes in the local Docker Desktop/Testcontainers fix:

- `DOCKER_HOST=unix://$HOME/.docker/run/docker.sock`
- `TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock`

There is also a real batch integration test in [CsvSeedIntegrationTest.java](/Users/m9rcy/dev/spring/mq-demo/src/test/java/com/example/mqdemo/CsvSeedIntegrationTest.java:1). It generates a 10,000-row CSV, runs the Spring Batch loader end to end against PostgreSQL, and verifies facilities, accounts, cards, and `card_token` values are all persisted correctly.

## Deeper Design Notes

For a more detailed design walkthrough, see [design.md](/Users/m9rcy/dev/spring/mq-demo/design.md:1).
