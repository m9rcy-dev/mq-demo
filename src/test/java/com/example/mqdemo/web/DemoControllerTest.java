package com.example.mqdemo.web;

import com.example.mqdemo.application.DemoEventPublisher;
import com.example.mqdemo.batch.SeedExecutionView;
import com.example.mqdemo.batch.SeedJobService;
import com.example.mqdemo.batch.SeedLaunchMode;
import com.example.mqdemo.batch.SeedLaunchResult;
import com.example.mqdemo.domain.repository.CustomerRecordView;
import com.example.mqdemo.domain.repository.ProcessingErrorRepository;
import com.example.mqdemo.domain.repository.ProcessingErrorView;
import com.example.mqdemo.domain.repository.RecordRepository;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DemoController.class)
class DemoControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DemoEventPublisher demoEventPublisher;

    @MockBean
    private SeedJobService seedJobService;

    @MockBean
    private RecordRepository recordRepository;

    @MockBean
    private ProcessingErrorRepository processingErrorRepository;

    @Test
    void publishesSampleEvents() throws Exception {
        mockMvc.perform(post("/api/demo/events/sample/new"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("published NEW event"));
        mockMvc.perform(post("/api/demo/events/sample/update"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("published UPDATE event"));
        mockMvc.perform(post("/api/demo/events/sample/delete"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("published DELETE event"));

        verify(demoEventPublisher).publishSampleNew();
        verify(demoEventPublisher).publishSampleUpdate();
        verify(demoEventPublisher).publishSampleDelete();
    }

    @Test
    void launchesSeedJob() throws Exception {
        when(seedJobService.launch("customers.csv")).thenReturn(
                new SeedLaunchResult(99L, "csvSeedJob", BatchStatus.STARTING, SeedLaunchMode.STARTED, "customers.csv"));

        mockMvc.perform(post("/api/demo/seed").param("path", "customers.csv"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobName").value("csvSeedJob"))
                .andExpect(jsonPath("$.jobExecutionId").value(99L))
                .andExpect(jsonPath("$.status").value("STARTING"))
                .andExpect(jsonPath("$.mode").value("STARTED"))
                .andExpect(jsonPath("$.path").value("customers.csv"));
    }

    @Test
    void returnsSeedExecutions() throws Exception {
        when(seedJobService.findExecutions("customers.csv")).thenReturn(List.of(
                new SeedExecutionView(99L, "csvSeedJob", BatchStatus.COMPLETED, "customers.csv", 2L,
                        Instant.parse("2026-04-21T00:00:00Z"), Instant.parse("2026-04-21T00:00:01Z"),
                        Instant.parse("2026-04-21T00:01:00Z"), "COMPLETED", "")
        ));
        when(seedJobService.getExecution(99L)).thenReturn(
                new SeedExecutionView(99L, "csvSeedJob", BatchStatus.COMPLETED, "customers.csv", 2L,
                        Instant.parse("2026-04-21T00:00:00Z"), Instant.parse("2026-04-21T00:00:01Z"),
                        Instant.parse("2026-04-21T00:01:00Z"), "COMPLETED", "")
        );

        mockMvc.perform(get("/api/demo/seed/executions").param("path", "customers.csv"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].jobExecutionId").value(99L))
                .andExpect(jsonPath("$[0].path").value("customers.csv"));

        mockMvc.perform(get("/api/demo/seed/executions/99"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobExecutionId").value(99L))
                .andExpect(jsonPath("$.attempt").value(2L));
    }

    @Test
    void returnsRecordsAndErrors() throws Exception {
        when(recordRepository.findAll()).thenReturn(List.of(
                new CustomerRecordView("CUST-1", "Alice", "ACTIVE", "enriched-CUST-1", false,
                        "evt-1", "MQ", "corr-1", OffsetDateTime.parse("2026-04-21T00:00:00Z"), OffsetDateTime.parse("2026-04-21T00:00:00Z"))
        ));
        when(processingErrorRepository.findAll()).thenReturn(List.of(
                new ProcessingErrorView(1L, "evt-2", "corr-2", "MQ", "ValidationException",
                        "bad payload", "{}", OffsetDateTime.parse("2026-04-21T00:00:00Z"))
        ));

        mockMvc.perform(get("/api/demo/records"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("CUST-1")));

        mockMvc.perform(get("/api/demo/errors"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("ValidationException")));
    }
}
