package com.example.mqdemo.application;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@Service
public class CardTokenizationService {

    public String tokenize(String cardNumber) {
        return "tok_" + UUID.nameUUIDFromBytes(cardNumber.getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
    }
}
