package com.example.mqdemo.application;

import com.example.mqdemo.domain.repository.BusinessFacilityCardRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class BusinessFacilityCardIngestionService {

    private final BusinessFacilityCardRepository repository;

    public BusinessFacilityCardIngestionService(BusinessFacilityCardRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void upsertBatch(List<BusinessAccountCardsCommand> commands) {
        repository.upsertBatch(commands);
    }
}
