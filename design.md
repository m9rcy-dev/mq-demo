# Design

## Purpose

This project demonstrates a small but production-shaped ingestion service built with Spring Boot. It accepts change events from IBM MQ, persists records into PostgreSQL, records failures and audit history, and can bulk seed the same data model from CSV using Spring Batch.

The design goal is not just to "load data", but to do it in a way that is:

- transactional at the database layer
- resilient to duplicate MQ delivery
- observable through audit and error tables
- restartable for large CSV loads
- usable both manually through an API and automatically through scheduling

The most important thing to understand is that the application has two ingestion paths:

1. MQ event ingestion for near-real-time processing
2. CSV batch ingestion for bulk seeding

Both paths eventually converge on the same application services and repository layer so that write behavior stays consistent.

## High-Level Architecture

```text
IBM MQ Topic
  -> JmsListener
  -> Parser
  -> EventOrchestrator
  -> Handler by event type
  -> Transactional application service
  -> PostgreSQL

CSV File
  -> Spring Batch Job
  -> Reader
  -> Processor
  -> Writer
  -> same transactional application service
  -> PostgreSQL
```

## Main Components

### Application bootstrap

The application is started by [MqDemoApplication.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/MqDemoApplication.java:9).

It enables three important Spring subsystems:

- `@EnableJms` for MQ listener support
- `@EnableRetry` for enrichment retry behavior
- `@EnableScheduling` for optional scheduled batch launch

### Core persistence model

The database schema is created by Flyway in [V1__init.sql](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/db/migration/V1__init.sql:1).

The core tables are:

- `customer_record`
  - the main business table
  - one row per `business_key`
  - supports soft delete through the `deleted` flag
- `processing_audit`
  - a lightweight success/failure audit trail
- `processing_error`
  - stores details of non-successful processing attempts

Spring Batch also creates its own metadata tables because [application.yml](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/application.yml:8) sets:

```yaml
spring:
  batch:
    jdbc:
      initialize-schema: always
```

Those Spring Batch tables are separate from your business tables. They are used to track job instances, job executions, step executions, and restart state.

## MQ Ingestion Design

### Listener configuration

JMS is configured in [JmsConfig.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/config/JmsConfig.java:12).

Key settings:

- `setPubSubDomain(true)`
  - the application consumes from a topic, not a queue
- `setSubscriptionDurable(true)`
  - the subscription is durable
- `setClientId("mq-demo-client")`
  - identifies the durable subscriber
- `setSessionTransacted(true)`
  - the JMS session is transacted
- `setConcurrency("1-1")`
  - only one consumer thread is used in this demo

This matters because the listener is designed around at-least-once delivery. If the message processing fails and the exception propagates, the message may be redelivered. The data layer therefore must be idempotent enough to tolerate redelivery.

### Listener flow

The entry point for MQ processing is [MqChangeEventListener.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/messaging/listener/MqChangeEventListener.java:40).

The flow is:

1. Receive raw JMS message and JMS metadata.
2. Parse the raw JSON into a `DomainChangeEvent`.
3. Route the event by event type using `EventOrchestrator`.
4. Execute the handler.
5. Let the handler call the appropriate transactional application service.

### Event routing

[EventOrchestrator.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/messaging/orchestration/EventOrchestrator.java:12) builds a map of handlers keyed by `EventType`.

Handlers:

- [NewRecordHandler.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/messaging/orchestration/NewRecordHandler.java:10)
- [UpdateRecordHandler.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/messaging/orchestration/UpdateRecordHandler.java:10)
- [DeleteRecordHandler.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/messaging/orchestration/DeleteRecordHandler.java:10)

Design choice:

- `NEW` and `UPDATE` both go through upsert logic
- `DELETE` is separate because it performs a soft delete instead of an upsert

This is a practical design for resiliency because it avoids treating `UPDATE` as a fragile "must already exist" operation.

### Transaction behavior for MQ

For create/update:

- handlers call [RecordIngestionService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/application/RecordIngestionService.java:27)
- `upsert(...)` is annotated with `@Transactional`
- the service performs enrichment, DB upsert, and audit success write in one local database transaction

For delete:

- handler calls [RecordDeletionService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/application/RecordDeletionService.java:24)
- `deleteByBusinessKey(...)` is also `@Transactional`
- the service performs soft delete and audit success write in one local database transaction

This means:

- either the business row change and audit row are committed together
- or they are both rolled back together

The MQ transaction and database transaction are not a distributed XA transaction. The design instead relies on:

- a transacted JMS listener
- idempotent write behavior in PostgreSQL
- safe redelivery when processing is retried

That is a common and sensible tradeoff for this kind of service.

### Idempotency at the data layer

[RecordRepository.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/domain/repository/RecordRepository.java:33) uses PostgreSQL `INSERT ... ON CONFLICT DO UPDATE`.

This gives the system an important property:

- if the same `business_key` is processed again, the row is updated rather than duplicated

This is why MQ redelivery is survivable for `NEW` and `UPDATE` events. The same logical business record is overwritten into a consistent final state rather than inserted twice.

Delete uses a soft delete in [RecordRepository.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/domain/repository/RecordRepository.java:82), which preserves the row but marks it as deleted.

### Handling non-retryable failures

[MqChangeEventListener.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/messaging/listener/MqChangeEventListener.java:54) catches `NonRetryableProcessingException`.

When that happens:

- the failure is written to `processing_error`
- a failure audit row is written to `processing_audit`
- the exception is swallowed so that the poisoned message does not loop forever in this demo

This is intentionally different from retryable or transactional failures. For retryable failures, you usually want redelivery. For clearly bad input, you usually want to record the error and move on.

## CSV Seed Loader Design

## Why Spring Batch is used here

Spring Batch is designed for long-running, restartable, chunk-oriented data processing. That matches the seed loader well because a CSV file may contain tens or hundreds of thousands of rows.

If this were implemented as a naive controller method that reads the whole file and writes rows in a loop:

- the HTTP request would stay open for a long time
- failure handling would be ad hoc
- restart behavior would be hard to reason about
- visibility into progress and job state would be poor

Spring Batch solves those concerns by giving the application:

- a job abstraction
- step execution tracking
- chunk-based transactions
- restart metadata stored in the database

## Batch objects in this application

The batch configuration is defined in [BatchConfig.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/config/BatchConfig.java:30).

The job structure is intentionally simple:

- Job: `csvSeedJob`
- Step: `csvSeedStep`
- Reader: `csvSeedReader`
- Processor: `CsvSeedProcessor`
- Writer: `CsvSeedWriter`

So in this application, one job contains one step, and that one step processes the entire CSV file.

## Reader, processor, writer in plain terms

### Reader

The reader is `FlatFileItemReader<CsvSeedRow>` in [BatchConfig.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/config/BatchConfig.java:69).

What it does:

- opens the file path provided as a job parameter
- skips the first line as a header row
- tokenizes each line into the columns:
  - `businessKey`
  - `name`
  - `status`
  - `enrich`
- maps the CSV row into `CsvSeedRow`

Important detail:

- the bean is `@StepScope`
- that means the reader is created for the step execution and can safely use `#{jobParameters['path']}`

Without `@StepScope`, the reader would try to resolve the `path` too early during application startup.

### Processor

The processor is [CsvSeedProcessor.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/CsvSeedProcessor.java:8).

It converts `CsvSeedRow` into `UpsertRecordCommand` by calling [RecordCommandFactory.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/application/RecordCommandFactory.java:31).

This is where CSV validation happens:

- `businessKey` is required
- `name` is required
- `status` is required

If a required field is blank, the processor path throws `ValidationException`.

### Writer

The writer is [CsvSeedWriter.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/CsvSeedWriter.java:9).

It loops through the chunk and calls [RecordIngestionService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/application/RecordIngestionService.java:27) for each item.

This is a good design because the CSV ingestion path reuses the same business logic as the MQ ingestion path:

- optional enrichment
- same repository upsert logic
- same audit logic

That keeps data semantics aligned regardless of source.

## Chunk processing explained

The most important line in the batch configuration is in [BatchConfig.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/config/BatchConfig.java:57):

```java
.<CsvSeedRow, UpsertRecordCommand>chunk(chunkSize, transactionManager)
```

This means Spring Batch does not commit every single row immediately. Instead, it processes rows in groups called chunks.

In this application:

- chunk size is configured by `app.seed.chunk-size`
- the default is `50` in [application.yml](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/application.yml:35)

For a chunk size of `50`, the step behaves like this:

1. Read up to 50 rows.
2. Process those 50 rows.
3. Write those 50 rows.
4. Commit the database transaction for that chunk.
5. Continue with the next 50 rows.

Why this matters:

- memory use stays bounded
- throughput is better than row-by-row transactions
- on failure, only the current chunk rolls back

Example:

- rows 1-50 commit successfully
- row 73 fails while processing chunk 51-100
- rows 1-50 stay committed
- rows 51-100 roll back

That is what people mean when they say Spring Batch is "chunk-oriented".

## How batch failure works in this application

### Validation or processing failure

If a row fails while the current chunk is being processed or written:

- the current chunk transaction is rolled back
- the step fails
- the job execution is marked failed
- previously committed chunks remain committed

This behavior comes from the chunk transaction boundary, not from custom code.

### Enrichment failure

[EnrichmentService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/application/EnrichmentService.java:18) uses Spring Retry:

- retries `RetryableProcessingException`
- max attempts: `3`
- backoff: `500 ms`, multiplier `2.0`

So a transient enrichment problem gets a few retries before the chunk is finally failed.

### Skip behavior

The step is marked as fault tolerant in [BatchConfig.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/config/BatchConfig.java:64):

```java
.faultTolerant()
.skipLimit(100)
```

However, no explicit `.skip(...)` rules are configured.

That means the current implementation should be understood as effectively fail-fast:

- it is prepared for future skip support
- but it is not yet configured to say which exceptions are safe to skip

So at the moment, the seed loader is closer to "stop on bad row" than "skip bad rows and continue".

## Restart and resume behavior

This is the part that usually feels most "Spring Batch specific", so it is worth explaining carefully.

### Job instance vs job execution

Spring Batch distinguishes between:

- Job instance
  - the logical job identified by job name + identifying parameters
- Job execution
  - one run attempt of that job instance

In this application, the important identifying job parameter is:

- `path`

The service also stores:

- `attempt`

### How launch works now

The orchestration logic is in [SeedJobService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/SeedJobService.java:59).

When `launch(path)` is called, it does this:

1. Recover stale running executions.
2. Check whether the same `path` is already running.
3. If already running, return `ALREADY_RUNNING`.
4. Otherwise, check if the latest execution for that `path` is restartable.
5. If restartable, call `JobOperator.restart(...)` and return `RESTARTED`.
6. Otherwise, create a new execution and return `STARTED`.

The result is returned through [SeedLaunchResult.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/SeedLaunchResult.java:5).

### What "restartable" means here

[SeedJobService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/SeedJobService.java:35) treats these statuses as restartable:

- `FAILED`
- `STOPPED`

If the latest matching execution has one of those statuses, the service restarts it with `JobOperator.restart(...)`.

This is the important improvement over the earlier implementation that always created a fresh timestamped job instance.

### Can it resume from the failed step?

Yes, within the limits of the current job design.

Because:

- there is only one step
- Spring Batch stores job and step execution metadata in the database
- the file reader can save state and resume based on committed progress

When the failed execution is restarted, Spring Batch can resume from the last committed point rather than reprocessing from the beginning.

What that means in practical terms:

- committed chunks are not re-run
- the failed chunk is retried
- the remainder of the file continues after recovery

### Stale execution recovery

This application also handles a common operational problem: a job was running, but the pod died and the metadata still says `STARTED`.

[SeedJobService.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/SeedJobService.java:95) recovers stale executions by:

- finding executions in `STARTING`, `STARTED`, or `STOPPING`
- checking whether they are older than `app.seed.stale-execution-threshold`
- marking them `FAILED`

Default threshold in [application.yml](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/application.yml:37):

```yaml
app:
  seed:
    stale-execution-threshold: PT5M
```

Why this exists:

- if a pod dies during a rolling deployment, the metadata may otherwise block future runs because the old execution still looks active
- stale recovery allows a later trigger to classify it as failed and then restart it

## Launching the seed job

## API-triggered launch

The API endpoint is [DemoController.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/web/DemoController.java:58).

```http
POST /api/demo/seed?path=...
```

The controller does not wait for the entire CSV to finish. It returns `202 Accepted` immediately with:

- `jobName`
- `jobExecutionId`
- `status`
- `mode`
- `path`

This behavior exists because the job is launched using an async `TaskExecutorJobLauncher` in [BatchConfig.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/config/BatchConfig.java:40).

That makes the API suitable for large input files such as 100k or 500k rows.

### Checking job status

The controller also exposes:

- [DemoController.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/web/DemoController.java:70)
  - `GET /api/demo/seed/executions?path=...`
- [DemoController.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/web/DemoController.java:75)
  - `GET /api/demo/seed/executions/{executionId}`

These return [SeedExecutionView.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/SeedExecutionView.java:7), which includes:

- execution id
- job name
- status
- path
- attempt
- create/start/end time
- exit code
- exit description

So operationally, the API usage pattern is:

1. call `/seed`
2. capture `jobExecutionId`
3. poll `/seed/executions/{executionId}` until the job reaches a terminal state

## Scheduled launch

The scheduled trigger is implemented in [SeedJobScheduler.java](/Users/m9rcy/dev/spring/mq-demo/src/main/java/com/example/mqdemo/batch/SeedJobScheduler.java:19).

Config in [application.yml](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/application.yml:38):

```yaml
app:
  seed:
    schedule:
      cron: "-"
      path: src/main/resources/sample-data/customers.csv
```

Current behavior:

- if `cron` remains `"-"`, scheduling is effectively disabled
- if a real cron expression is provided, the scheduler calls `seedJobService.launch(path)`
- if `path` is blank, the scheduled method returns without launching

This means the scheduled path and the API path both use the same orchestration logic and the same restart semantics.

## Operational Behavior

## What survives a pod restart or rolling deployment

### What survives

- committed database chunks survive
- batch metadata survives because it is stored in PostgreSQL
- failed or stale jobs can be restarted later

### What does not continue automatically

- an in-flight job does not magically keep running if the pod is terminated
- the active process dies with the pod

So the operational model is:

- a killed pod interrupts the running execution
- later, the next trigger can recover and restart it

This is a good baseline, but it is not the same as seamless uninterrupted processing.

## Single pod vs multiple pods

The current solution is straightforward for a single application instance.

For multiple application replicas:

- manual API launch is still workable if you route one request to one pod
- the `SeedJobService.launch(...)` method is `synchronized`, but that only protects a single JVM
- in-app `@Scheduled` is not cluster-safe by itself

So if you deploy multiple pods and enable the scheduler everywhere, each pod may try to launch the same job. The code reduces duplication by checking for an already-running execution for the same path, but that check is still application-level, not a strong cluster-wide lock.

For multi-pod production scheduling, a better pattern is:

- Kubernetes `CronJob`
- or a distributed lock mechanism such as ShedLock

## Why the current design is still a good fit for CSV seeding

For a seed loader, the current design is appropriately simple.

It is not trying to solve every batch problem. Instead, it does a few high-value things well:

- keeps the business write path shared between MQ and CSV
- uses chunk transactions for performance and rollback boundaries
- makes long-running jobs observable
- makes restart behavior explicit
- avoids holding open an HTTP request for large files

That is a sensible level of complexity for a CSV seed loader.

## How to Operate the Application

## Important properties

Key properties in [application.yml](/Users/m9rcy/dev/spring/mq-demo/src/main/resources/application.yml:1):

- `spring.datasource.*`
  - PostgreSQL connection
- `spring.batch.jdbc.initialize-schema`
  - creates Spring Batch metadata tables
- `app.seed.chunk-size`
  - chunk transaction size
- `app.seed.stale-execution-threshold`
  - how old a "running" execution must be before stale recovery marks it failed
- `app.seed.schedule.cron`
  - optional schedule
- `app.seed.schedule.path`
  - CSV file path for scheduled runs
- `app.enrichment.enabled`
  - enables or disables enrichment logic

## Manual run procedure

Example:

```bash
curl -X POST "http://localhost:8080/api/demo/seed?path=src/main/resources/sample-data/customers.csv"
```

Expected response shape:

- HTTP `202 Accepted`
- includes `jobExecutionId`
- includes `mode`:
  - `STARTED`
  - `RESTARTED`
  - `ALREADY_RUNNING`

Then query status:

```bash
curl "http://localhost:8080/api/demo/seed/executions"
curl "http://localhost:8080/api/demo/seed/executions?path=src/main/resources/sample-data/customers.csv"
curl "http://localhost:8080/api/demo/seed/executions/123"
```

## How to interpret launch modes

### `STARTED`

- no matching active or restartable execution existed
- a new execution was created

### `RESTARTED`

- the latest matching execution had status `FAILED` or `STOPPED`
- Spring Batch restarted that prior execution

### `ALREADY_RUNNING`

- a matching execution for the same `path` is already active
- no second run was started

## Failure triage

If a seed job fails:

1. query `/seed/executions/{executionId}`
2. inspect `status`, `exitCode`, and `exitDescription`
3. check application logs for the failing row or service exception
4. determine whether the error is:
   - bad input data
   - enrichment retry exhaustion
   - infrastructure problem
5. fix the underlying problem
6. trigger the same `path` again so the service can restart the failed execution

## MQ troubleshooting

If MQ processing looks wrong:

1. inspect `/api/demo/errors`
2. inspect `/api/demo/records`
3. verify the `processing_error` and `processing_audit` tables
4. check whether the failure was non-retryable and therefore swallowed intentionally
5. if records appear duplicated in logs, remember the system is designed for at-least-once delivery and idempotent upsert

## Testing and Verification

The test suite includes:

- unit tests for application, batch, messaging, and controller logic
- integration tests using Testcontainers PostgreSQL
- coverage enforcement through JaCoCo at 100%

The integration tests are especially important because they prove the key reliability behavior:

- MQ-driven failure rolls back DB state
- redelivery can succeed later
- poison messages are recorded without partial state
- delete flow remains transactional

Typical verification command:

```bash
DOCKER_HOST=unix:///Users/m9rcy/.docker/run/docker.sock mvn test -q
```

## Future Enhancements

The current design is solid for a demo and a practical seed loader, but several enhancements would make it stronger for production.

### 1. Add explicit skip policy for bad CSV rows

Today the batch step is configured as fault tolerant but does not define explicit skippable exception types.

Enhancement:

- configure `.skip(ValidationException.class)` or a custom skip policy
- write skipped row details to a dedicated error table or dead-letter file

Benefit:

- one bad row would not stop a 500k-row load

Tradeoff:

- you must decide clearly which exceptions are safe to skip and which must still fail the job

### 2. Add progress metrics and operational dashboards

Enhancement:

- expose job progress metrics via Micrometer and Actuator
- show counts for read, written, skipped, failed, retried

Benefit:

- operators can see whether a long-running job is healthy without reading logs or raw Batch tables

### 3. Add cluster-safe scheduling

Enhancement options:

- move scheduling to Kubernetes `CronJob`
- or add ShedLock if scheduling must stay inside the app

Benefit:

- removes duplicate scheduler behavior when multiple pods are deployed

### 4. Add a dedicated seed-runner mode

Enhancement:

- create a startup mode or profile that runs only the batch job and then exits

Benefit:

- ideal for Kubernetes `Job` or `CronJob`
- cleaner separation between API pod and batch-execution pod

### 5. Add stronger idempotency using processed event IDs

Currently, idempotency is mostly based on `business_key` upsert semantics.

Enhancement:

- persist processed MQ `eventId`
- reject already-processed events

Benefit:

- tighter replay control and clearer event-level deduplication

### 6. Add dead-letter or retry topic handling for MQ

Today, non-retryable failures are recorded in the database and swallowed.

Enhancement:

- publish poison messages to a dead-letter queue or topic

Benefit:

- operations teams can inspect or replay bad messages more systematically

### 7. Separate enrichment from the transactional write path

Enhancement:

- make enrichment asynchronous
- or cache enrichment results

Benefit:

- seed throughput improves
- transaction duration becomes shorter

Tradeoff:

- architecture becomes more complex because enrichment is no longer inline

### 8. Add multi-step batch design when business rules grow

Today a single-step job is correct because the workflow is simple.

Possible future split:

1. file validation step
2. transform step
3. persist step
4. reconciliation/reporting step

Benefit:

- better separation of concerns
- clearer restart boundaries
- more detailed operational reporting

### 9. Add input file tracking and checksum validation

Enhancement:

- store file name, checksum, size, and submitter

Benefit:

- avoids accidentally loading the same file twice
- improves auditability

### 10. Improve batch exit semantics for automation

Enhancement:

- map business outcomes to more explicit exit codes and descriptions
- optionally raise alerts for repeat failure patterns

Benefit:

- easier integration with schedulers and external monitoring systems

## Summary

The key idea in this application is that Spring Batch is not a separate world from the rest of the system. It is just a structured way to drive the same business write path at bulk scale.

MQ ingestion and CSV ingestion both converge on the same services and repositories. That gives the application consistency in data behavior, audit behavior, and failure handling.

For someone new to Spring Batch, the most useful mental model is this:

- a job is the whole batch run
- a step is one phase of the job
- a reader reads items
- a processor transforms items
- a writer persists items
- a chunk is the transactional unit of work
- Spring Batch metadata is what makes restart and observability possible

That is exactly how the seed loader in this project works.
