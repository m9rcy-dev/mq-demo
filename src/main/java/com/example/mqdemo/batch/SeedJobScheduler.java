package com.example.mqdemo.batch;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SeedJobScheduler {

    private final SeedJobService seedJobService;
    private final String path;

    public SeedJobScheduler(SeedJobService seedJobService,
                            @Value("${app.seed.schedule.path:}") String path) {
        this.seedJobService = seedJobService;
        this.path = path;
    }

    @Scheduled(cron = "${app.seed.schedule.cron:-}")
    public void runScheduledSeed() throws Exception {
        if (path == null || path.isBlank()) {
            return;
        }
        seedJobService.launch(path);
    }
}
