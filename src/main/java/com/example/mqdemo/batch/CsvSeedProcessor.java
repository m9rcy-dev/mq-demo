package com.example.mqdemo.batch;

import com.example.mqdemo.application.BusinessAccountCardsCommand;
import com.example.mqdemo.application.CardDetail;
import com.example.mqdemo.application.CardEnrichmentService;
import com.example.mqdemo.application.CardTokenizationService;
import com.example.mqdemo.support.exception.ValidationException;
import org.springframework.batch.item.ItemProcessor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class CsvSeedProcessor implements ItemProcessor<CsvSeedRow, BusinessAccountCardsCommand> {

    private final CardEnrichmentService cardEnrichmentService;
    private final CardTokenizationService cardTokenizationService;

    public CsvSeedProcessor(CardEnrichmentService cardEnrichmentService,
                            CardTokenizationService cardTokenizationService) {
        this.cardEnrichmentService = cardEnrichmentService;
        this.cardTokenizationService = cardTokenizationService;
    }

    @Override
    public BusinessAccountCardsCommand process(CsvSeedRow item) {
        String businessFacilityId = require(item.getBusinessFacilityId(), "csv businessFacilityId is required");
        String businessName = require(item.getBusinessName(), "csv businessName is required");
        String accountNumber = require(item.getAccountNumber(), "csv accountNumber is required");

        List<CardDetail> tokenizedCards = cardEnrichmentService.enrichCards(item).stream()
                .map(card -> new CardDetail(
                        card.cardNumber(),
                        cardTokenizationService.tokenize(card.cardNumber()),
                        card.cardName(),
                        card.cardholderName(),
                        card.issueDate(),
                        card.expiryDate(),
                        card.status()))
                .toList();

        return new BusinessAccountCardsCommand(
                businessFacilityId,
                businessName,
                accountNumber,
                tokenizedCards
        );
    }

    private String require(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ValidationException(message);
        }
        return value;
    }
}
