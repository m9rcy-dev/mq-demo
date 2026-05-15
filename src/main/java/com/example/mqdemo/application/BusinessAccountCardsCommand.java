package com.example.mqdemo.application;

import java.util.List;

public record BusinessAccountCardsCommand(
        String businessFacilityId,
        String businessName,
        String accountNumber,
        List<CardDetail> cards
) {
}
