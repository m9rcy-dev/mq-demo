package com.example.mqdemo.domain.repository;

import com.example.mqdemo.domain.entity.CardAccountEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CardAccountRepository extends JpaRepository<CardAccountEntity, UUID> {

    List<CardAccountEntity> findAllByAccountNumberIn(Collection<String> accountNumbers);

    Optional<CardAccountEntity> findByAccountNumber(String accountNumber);
}
