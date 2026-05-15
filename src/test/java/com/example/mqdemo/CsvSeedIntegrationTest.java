package com.example.mqdemo;

import com.example.mqdemo.application.CardEnrichmentService;
import com.example.mqdemo.batch.CsvSeedRow;
import com.example.mqdemo.batch.SeedExecutionView;
import com.example.mqdemo.batch.SeedJobService;
import com.example.mqdemo.batch.SeedLaunchMode;
import com.example.mqdemo.batch.SeedLaunchResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.batch.core.BatchStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Testcontainers
class CsvSeedIntegrationTest {

    private static final Set<BatchStatus> TERMINAL_STATUSES = Set.of(
            BatchStatus.COMPLETED,
            BatchStatus.FAILED,
            BatchStatus.STOPPED,
            BatchStatus.ABANDONED,
            BatchStatus.UNKNOWN
    );

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("mqdemo")
            .withUsername("mqdemo")
            .withPassword("mqdemo");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.jms.listener.auto-startup", () -> "false");
        registry.add("spring.batch.job.enabled", () -> "false");
        registry.add("app.seed.chunk-size", () -> "500");
        registry.add("app.seed.skip-limit", () -> "5");
        registry.add("app.seed.schedule.cron", () -> "-");
        registry.add("app.enrichment.fixed-card-count", () -> "2");
    }

    @Autowired
    private SeedJobService seedJobService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private CardEnrichmentService cardEnrichmentService;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("truncate table card_status_history, cards, card_accounts, business_facilities restart identity cascade");
    }

    @Test
    void loadsTenThousandBusinessAccountsAndCards(@TempDir Path tempDir) throws Exception {
        Path csv = tempDir.resolve("businessAccount-10000.csv");
        Files.writeString(csv, buildCsv(10_000));
        long expectedCards = expectedCardCount(csv);

        SeedLaunchResult result = seedJobService.launch(csv.toString());
        assertThat(result.mode()).isEqualTo(SeedLaunchMode.STARTED);

        SeedExecutionView execution = waitForCompletion(result.jobExecutionId(), Duration.ofSeconds(30));

        assertThat(execution.status().isUnsuccessful()).isFalse();
        assertThat(execution.exitCode()).isEqualTo("COMPLETED");
        assertThat(count("select count(*) from business_facilities")).isEqualTo(10_000L);
        assertThat(count("select count(*) from card_accounts")).isEqualTo(10_000L);
        assertThat(count("select count(*) from cards")).isEqualTo(expectedCards);
        assertThat(count("select count(*) from cards where card_token is not null")).isEqualTo(expectedCards);
        assertThat(count("select count(distinct card_token) from cards")).isEqualTo(expectedCards);
    }

    @Test
    void loadsOneThousandSampleBusinessAccountsAndCards() throws Exception {
        Path csv = Path.of("src/main/resources/sample-data/businessAccount-1000.csv");
        long expectedCards = expectedCardCount(csv);

        SeedLaunchResult result = seedJobService.launch(csv.toString());
        assertThat(result.mode()).isEqualTo(SeedLaunchMode.STARTED);

        SeedExecutionView execution = waitForCompletion(result.jobExecutionId(), Duration.ofSeconds(30));

        assertThat(execution.status().isUnsuccessful()).isFalse();
        assertThat(execution.exitCode()).isEqualTo("COMPLETED");
        assertThat(count("select count(*) from business_facilities")).isEqualTo(1_000L);
        assertThat(count("select count(*) from card_accounts")).isEqualTo(1_000L);
        assertThat(count("select count(*) from cards")).isEqualTo(expectedCards);
        assertThat(count("select count(*) from cards where card_token is not null")).isEqualTo(expectedCards);
        assertThat(count("select count(distinct card_token) from cards")).isEqualTo(expectedCards);
    }

    private SeedExecutionView waitForCompletion(long executionId, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            SeedExecutionView execution = seedJobService.getExecution(executionId);
            if (TERMINAL_STATUSES.contains(execution.status())) {
                return execution;
            }
            Thread.sleep(100L);
        }
        return seedJobService.getExecution(executionId);
    }

    private long count(String sql) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class);
        return value == null ? 0L : value;
    }

    private String buildCsv(int rows) {
        StringBuilder builder = new StringBuilder("businessfacilityid,businessName,accountNumber\n");
        IntStream.rangeClosed(1, rows).forEach(index -> builder.append("bf-")
                .append(index)
                .append(",Business ")
                .append(index)
                .append(",ACC-2026-")
                .append("%05d".formatted(index))
                .append('\n'));
        return builder.toString();
    }

    private long expectedCardCount(Path csv) throws Exception {
        try (java.util.stream.Stream<String> lines = Files.lines(csv)) {
            return lines.skip(1)
                    .filter(line -> !line.isBlank())
                    .map(this::row)
                    .mapToLong(row -> cardEnrichmentService.enrichCards(row).size())
                    .sum();
        }
    }

    private CsvSeedRow row(String line) {
        List<String> columns = List.of(line.split(",", -1));
        CsvSeedRow row = new CsvSeedRow();
        row.setBusinessFacilityId(columns.get(0));
        row.setBusinessName(columns.get(1));
        row.setAccountNumber(columns.get(2));
        return row;
    }
}
