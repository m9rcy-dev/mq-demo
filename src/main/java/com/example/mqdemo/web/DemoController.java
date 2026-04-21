package com.example.mqdemo.web;

import com.example.mqdemo.application.DemoEventPublisher;
import com.example.mqdemo.batch.SeedExecutionView;
import com.example.mqdemo.batch.SeedJobService;
import com.example.mqdemo.batch.SeedLaunchResult;
import com.example.mqdemo.domain.repository.ProcessingErrorRepository;
import com.example.mqdemo.domain.repository.RecordRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/demo")
public class DemoController {

    private final DemoEventPublisher demoEventPublisher;
    private final SeedJobService seedJobService;
    private final RecordRepository recordRepository;
    private final ProcessingErrorRepository processingErrorRepository;

    public DemoController(DemoEventPublisher demoEventPublisher,
                          SeedJobService seedJobService,
                          RecordRepository recordRepository,
                          ProcessingErrorRepository processingErrorRepository) {
        this.demoEventPublisher = demoEventPublisher;
        this.seedJobService = seedJobService;
        this.recordRepository = recordRepository;
        this.processingErrorRepository = processingErrorRepository;
    }

    @PostMapping("/events/sample/new")
    public ResponseEntity<Map<String, String>> publishNew() {
        demoEventPublisher.publishSampleNew();
        return ResponseEntity.ok(Map.of("status", "published NEW event"));
    }

    @PostMapping("/events/sample/update")
    public ResponseEntity<Map<String, String>> publishUpdate() {
        demoEventPublisher.publishSampleUpdate();
        return ResponseEntity.ok(Map.of("status", "published UPDATE event"));
    }

    @PostMapping("/events/sample/delete")
    public ResponseEntity<Map<String, String>> publishDelete() {
        demoEventPublisher.publishSampleDelete();
        return ResponseEntity.ok(Map.of("status", "published DELETE event"));
    }

    @PostMapping("/seed")
    public ResponseEntity<Map<String, Object>> seed(@RequestParam String path) throws Exception {
        SeedLaunchResult result = seedJobService.launch(path);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of(
                "jobName", result.jobName(),
                "jobExecutionId", result.jobExecutionId(),
                "status", result.status().toString(),
                "mode", result.mode().toString(),
                "path", result.path()
        ));
    }

    @GetMapping("/seed/executions")
    public ResponseEntity<List<SeedExecutionView>> seedExecutions(@RequestParam(required = false) String path) {
        return ResponseEntity.ok(seedJobService.findExecutions(path));
    }

    @GetMapping("/seed/executions/{executionId}")
    public ResponseEntity<SeedExecutionView> seedExecution(@PathVariable long executionId) {
        return ResponseEntity.ok(seedJobService.getExecution(executionId));
    }

    @GetMapping("/records")
    public ResponseEntity<?> records() {
        return ResponseEntity.ok(recordRepository.findAll());
    }

    @GetMapping("/errors")
    public ResponseEntity<?> errors() {
        return ResponseEntity.ok(processingErrorRepository.findAll());
    }
}
