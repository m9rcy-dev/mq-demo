package com.example.mqdemo.batch;

import com.example.mqdemo.application.RecordIngestionService;
import com.example.mqdemo.application.UpsertRecordCommand;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;
import org.springframework.stereotype.Component;

@Component
public class CsvSeedWriter implements ItemWriter<UpsertRecordCommand> {

    private final RecordIngestionService recordIngestionService;

    public CsvSeedWriter(RecordIngestionService recordIngestionService) {
        this.recordIngestionService = recordIngestionService;
    }

    @Override
    public void write(Chunk<? extends UpsertRecordCommand> chunk) {
        for (UpsertRecordCommand command : chunk.getItems()) {
            recordIngestionService.upsert(command);
        }
    }
}
