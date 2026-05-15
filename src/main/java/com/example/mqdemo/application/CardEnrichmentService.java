package com.example.mqdemo.application;

import com.example.mqdemo.batch.CsvSeedRow;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

@Service
public class CardEnrichmentService {

    public List<CardDetail> enrichCards(CsvSeedRow row) {
        int cardCount = Math.floorMod(extractSuffix(row.getAccountNumber()), 3);
        LocalDate issueDate = LocalDate.of(2026, 1, 1);

        return IntStream.range(0, cardCount)
                .mapToObj(index -> new CardDetail(
                        rawCardNumber(row.getAccountNumber(), index),
                        null,
                        index == 0 ? "Primary Business Card" : "Supplementary Business Card",
                        row.getBusinessName() + " Cardholder " + (index + 1),
                        issueDate,
                        issueDate.plusYears(3).plusMonths(index + 1L),
                        "ACTIVE"
                ))
                .toList();
    }

    private int extractSuffix(String accountNumber) {
        int separator = accountNumber.lastIndexOf('-');
        String suffix = separator >= 0 ? accountNumber.substring(separator + 1) : accountNumber;
        return Integer.parseInt(suffix);
    }

    private String rawCardNumber(String accountNumber, int index) {
        return "411111" + "%010d".formatted((long) extractSuffix(accountNumber) * 10 + index);
    }
}
