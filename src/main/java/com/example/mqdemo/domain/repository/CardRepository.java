package com.example.mqdemo.domain.repository;

import com.example.mqdemo.domain.entity.CardEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CardRepository extends JpaRepository<CardEntity, UUID> {

    List<CardEntity> findAllByCardNumberIn(Collection<String> cardNumbers);

    Optional<CardEntity> findByCardNumber(String cardNumber);
}
