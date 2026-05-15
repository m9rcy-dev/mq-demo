package com.example.mqdemo.application;

import com.example.mqdemo.domain.entity.BusinessFacilityEntity;
import com.example.mqdemo.domain.entity.CardAccountEntity;
import com.example.mqdemo.domain.entity.CardEntity;
import com.example.mqdemo.domain.repository.BusinessFacilityRepository;
import com.example.mqdemo.domain.repository.CardAccountRepository;
import com.example.mqdemo.domain.repository.CardRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class BusinessFacilityCardIngestionService {

    private final BusinessFacilityRepository businessFacilityRepository;
    private final CardAccountRepository cardAccountRepository;
    private final CardRepository cardRepository;

    public BusinessFacilityCardIngestionService(BusinessFacilityRepository businessFacilityRepository,
                                                CardAccountRepository cardAccountRepository,
                                                CardRepository cardRepository) {
        this.businessFacilityRepository = businessFacilityRepository;
        this.cardAccountRepository = cardAccountRepository;
        this.cardRepository = cardRepository;
    }

    @Transactional
    public void upsertBatch(List<BusinessAccountCardsCommand> commands) {
        if (commands.isEmpty()) {
            return;
        }

        Map<String, BusinessFacilityEntity> facilities = upsertFacilities(commands);
        Map<String, CardAccountEntity> accounts = upsertAccounts(commands, facilities);
        upsertCards(commands, accounts);
    }

    private Map<String, BusinessFacilityEntity> upsertFacilities(List<BusinessAccountCardsCommand> commands) {
        Set<String> externalIds = commands.stream()
                .map(BusinessAccountCardsCommand::businessFacilityId)
                .collect(Collectors.toSet());

        Map<String, BusinessFacilityEntity> existing = businessFacilityRepository.findAllByExternalFacilityIdIn(externalIds).stream()
                .collect(Collectors.toMap(BusinessFacilityEntity::getExternalFacilityId, Function.identity()));

        Map<String, BusinessFacilityEntity> ordered = new LinkedHashMap<>();
        for (BusinessAccountCardsCommand command : commands) {
            BusinessFacilityEntity facility = existing.computeIfAbsent(command.businessFacilityId(),
                    id -> new BusinessFacilityEntity(id, command.businessName()));
            facility.updateFrom(command.businessName());
            ordered.putIfAbsent(command.businessFacilityId(), facility);
        }

        return businessFacilityRepository.saveAllAndFlush(List.copyOf(ordered.values())).stream()
                .collect(Collectors.toMap(BusinessFacilityEntity::getExternalFacilityId, Function.identity()));
    }

    private Map<String, CardAccountEntity> upsertAccounts(List<BusinessAccountCardsCommand> commands,
                                                          Map<String, BusinessFacilityEntity> facilities) {
        Set<String> accountNumbers = commands.stream()
                .map(BusinessAccountCardsCommand::accountNumber)
                .collect(Collectors.toSet());

        Map<String, CardAccountEntity> existing = cardAccountRepository.findAllByAccountNumberIn(accountNumbers).stream()
                .collect(Collectors.toMap(CardAccountEntity::getAccountNumber, Function.identity()));

        Map<String, CardAccountEntity> ordered = new LinkedHashMap<>();
        for (BusinessAccountCardsCommand command : commands) {
            BusinessFacilityEntity facility = facilities.get(command.businessFacilityId());
            CardAccountEntity account = existing.computeIfAbsent(command.accountNumber(),
                    number -> new CardAccountEntity(number, facility));
            account.updateFrom(facility);
            ordered.putIfAbsent(command.accountNumber(), account);
        }

        return cardAccountRepository.saveAllAndFlush(List.copyOf(ordered.values())).stream()
                .collect(Collectors.toMap(CardAccountEntity::getAccountNumber, Function.identity()));
    }

    private void upsertCards(List<BusinessAccountCardsCommand> commands, Map<String, CardAccountEntity> accounts) {
        Set<String> cardNumbers = commands.stream()
                .flatMap(command -> command.cards().stream())
                .map(CardDetail::cardNumber)
                .collect(Collectors.toSet());

        if (cardNumbers.isEmpty()) {
            return;
        }

        Map<String, CardEntity> existing = cardRepository.findAllByCardNumberIn(cardNumbers).stream()
                .collect(Collectors.toMap(CardEntity::getCardNumber, Function.identity()));

        Map<String, CardEntity> ordered = new LinkedHashMap<>();
        for (BusinessAccountCardsCommand command : commands) {
            CardAccountEntity account = accounts.get(command.accountNumber());
            for (CardDetail card : command.cards()) {
                CardEntity entity = existing.computeIfAbsent(card.cardNumber(),
                        number -> new CardEntity(
                                number,
                                card.cardToken(),
                                account,
                                card.cardName(),
                                card.cardholderName(),
                                card.expiryDate(),
                                card.status(),
                                card.issueDate()));
                entity.updateFrom(account,
                        card.cardToken(),
                        card.cardName(),
                        card.cardholderName(),
                        card.expiryDate(),
                        card.status(),
                        card.issueDate());
                ordered.putIfAbsent(card.cardNumber(), entity);
            }
        }

        cardRepository.saveAllAndFlush(List.copyOf(ordered.values()));
    }
}
