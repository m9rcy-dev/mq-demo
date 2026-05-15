package com.example.mqdemo.application;

import java.time.LocalDate;

public record CardDetail(
        String cardNumber,
        String cardToken,
        String cardName,
        String cardholderName,
        LocalDate issueDate,
        LocalDate expiryDate,
        String status
) {
}
