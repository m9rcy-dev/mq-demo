package com.example.mqdemo.application;

import com.example.mqdemo.batch.CsvSeedRow;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.SplittableRandom;
import java.util.List;
import java.util.stream.IntStream;

@Service
public class CardEnrichmentService {

    private static final List<String> PRIMARY_CARD_NAMES = List.of(
            "Primary Business Card",
            "Executive Spend Card",
            "Travel Expense Card"
    );

    private static final List<String> SUPPLEMENTARY_CARD_NAMES = List.of(
            "Supplementary Business Card",
            "Operations Spend Card",
            "Project Expense Card"
    );

    private static final List<String> CARD_STATUSES = List.of(
            "ACTIVE",
            "ACTIVE",
            "BLOCKED",
            "INACTIVE"
    );

    private final Integer fixedCardCount;
    private final int maxCards;

    public CardEnrichmentService(
            @Value("${app.enrichment.fixed-card-count:#{null}}") Integer fixedCardCount,
            @Value("${app.enrichment.max-cards:3}") int maxCards) {
        this.fixedCardCount = fixedCardCount;
        this.maxCards = Math.max(0, maxCards);
    }

    public List<CardDetail> enrichCards(CsvSeedRow row) {
        SplittableRandom random = new SplittableRandom(seed(row));
        int cardCount = fixedCardCount != null
                ? Math.max(0, fixedCardCount)
                : random.nextInt(maxCards + 1);

        return IntStream.range(0, cardCount)
                .mapToObj(index -> randomCard(row, random.split(), index))
                .toList();
    }

    private CardDetail randomCard(CsvSeedRow row, SplittableRandom random, int index) {
        LocalDate issueDate = LocalDate.of(2024, 1, 1).plusDays(random.nextInt(730));
        return new CardDetail(
                rawCardNumber(row.getAccountNumber(), index),
                null,
                cardName(index, random),
                cardholderName(row.getBusinessName(), random, index),
                issueDate,
                issueDate.plusYears(3L + random.nextInt(3)).plusMonths(random.nextInt(12)),
                CARD_STATUSES.get(random.nextInt(CARD_STATUSES.size()))
        );
    }

    private long extractSuffix(String accountNumber) {
        int separator = accountNumber.lastIndexOf('-');
        String suffix = separator >= 0 ? accountNumber.substring(separator + 1) : accountNumber;
        return Long.parseLong(suffix);
    }

    private long seed(CsvSeedRow row) {
        long seed = 17L;
        seed = seed * 31 + row.getBusinessFacilityId().hashCode();
        seed = seed * 31 + row.getBusinessName().hashCode();
        seed = seed * 31 + row.getAccountNumber().hashCode();
        return seed;
    }

    private String cardName(int index, SplittableRandom random) {
        List<String> names = index == 0 ? PRIMARY_CARD_NAMES : SUPPLEMENTARY_CARD_NAMES;
        return names.get(random.nextInt(names.size()));
    }

    private String cardholderName(String businessName, SplittableRandom random, int index) {
        String[] firstNames = {"Alex", "Jordan", "Casey", "Taylor", "Morgan", "Riley"};
        String[] suffixes = {"Ops", "Finance", "Sales", "Travel", "Projects", "Admin"};
        return firstNames[random.nextInt(firstNames.length)]
                + " "
                + businessName
                + " "
                + suffixes[(index + random.nextInt(suffixes.length)) % suffixes.length];
    }

    private String rawCardNumber(String accountNumber, int index) {
        long suffix = extractSuffix(accountNumber) % 1_000_000_000L;
        return "411111" + "%09d".formatted(suffix) + index;
    }
}
