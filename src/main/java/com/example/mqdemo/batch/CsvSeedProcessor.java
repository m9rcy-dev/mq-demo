package com.example.mqdemo.batch;

import com.example.mqdemo.application.RecordCommandFactory;
import com.example.mqdemo.application.UpsertRecordCommand;
import org.springframework.batch.item.ItemProcessor;
import org.springframework.stereotype.Component;

@Component
public class CsvSeedProcessor implements ItemProcessor<CsvSeedRow, UpsertRecordCommand> {

    private final RecordCommandFactory recordCommandFactory;

    public CsvSeedProcessor(RecordCommandFactory recordCommandFactory) {
        this.recordCommandFactory = recordCommandFactory;
    }

    @Override
    public UpsertRecordCommand process(CsvSeedRow item) {
        return recordCommandFactory.fromCsv(item);
    }
}
