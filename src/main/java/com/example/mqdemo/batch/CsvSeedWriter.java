package com.example.mqdemo.batch;

import com.example.mqdemo.application.BusinessAccountCardsCommand;
import com.example.mqdemo.application.BusinessFacilityCardIngestionService;
import org.springframework.batch.item.Chunk;
import org.springframework.batch.item.ItemWriter;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class CsvSeedWriter implements ItemWriter<BusinessAccountCardsCommand> {

    private final BusinessFacilityCardIngestionService ingestionService;

    public CsvSeedWriter(BusinessFacilityCardIngestionService ingestionService) {
        this.ingestionService = ingestionService;
    }

    @Override
    public void write(Chunk<? extends BusinessAccountCardsCommand> chunk) {
        ingestionService.upsertBatch(List.copyOf(chunk.getItems()));
    }
}
