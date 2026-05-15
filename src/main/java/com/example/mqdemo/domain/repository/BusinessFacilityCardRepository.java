package com.example.mqdemo.domain.repository;

import com.example.mqdemo.application.BusinessAccountCardsCommand;
import com.example.mqdemo.application.CardDetail;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class BusinessFacilityCardRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public BusinessFacilityCardRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void upsertBatch(List<BusinessAccountCardsCommand> commands) {
        if (commands.isEmpty()) {
            return;
        }

        batchUpsertFacilities(commands);
        batchUpsertAccounts(commands);
        batchUpsertCards(commands);
    }

    private void batchUpsertFacilities(List<BusinessAccountCardsCommand> commands) {
        String sql = """
                insert into business_facilities (
                    external_facility_id,
                    business_name,
                    status,
                    created_at,
                    updated_at
                ) values (
                    :externalFacilityId,
                    :businessName,
                    'ACTIVE',
                    now(),
                    now()
                )
                on conflict (external_facility_id)
                do update set
                    business_name = excluded.business_name,
                    status = excluded.status,
                    updated_at = now()
                """;

        Map<String, BusinessAccountCardsCommand> uniqueFacilities = new LinkedHashMap<>();
        for (BusinessAccountCardsCommand command : commands) {
            uniqueFacilities.putIfAbsent(command.businessFacilityId(), command);
        }

        jdbcTemplate.batchUpdate(sql, uniqueFacilities.values().stream()
                .map(command -> new MapSqlParameterSource()
                        .addValue("externalFacilityId", command.businessFacilityId())
                        .addValue("businessName", command.businessName()))
                .toArray(SqlParameterSource[]::new));
    }

    private void batchUpsertAccounts(List<BusinessAccountCardsCommand> commands) {
        String sql = """
                insert into card_accounts (
                    account_number,
                    facility_id,
                    account_type,
                    status,
                    opened_at,
                    created_at,
                    updated_at
                ) values (
                    :accountNumber,
                    (select facility_id
                       from business_facilities
                      where external_facility_id = :externalFacilityId),
                    'STANDARD',
                    'ACTIVE',
                    current_date,
                    now(),
                    now()
                )
                on conflict (account_number)
                do update set
                    facility_id = excluded.facility_id,
                    account_type = excluded.account_type,
                    status = excluded.status,
                    updated_at = now()
                """;

        jdbcTemplate.batchUpdate(sql, commands.stream()
                .map(command -> new MapSqlParameterSource()
                        .addValue("accountNumber", command.accountNumber())
                        .addValue("externalFacilityId", command.businessFacilityId()))
                .toArray(SqlParameterSource[]::new));
    }

    private void batchUpsertCards(List<BusinessAccountCardsCommand> commands) {
        String sql = """
                insert into cards (
                    card_number,
                    card_token,
                    account_id,
                    card_name,
                    cardholder_name,
                    expiry_date,
                    status,
                    issue_date,
                    created_at,
                    updated_at
                ) values (
                    :cardNumber,
                    :cardToken,
                    (select account_id
                       from card_accounts
                      where account_number = :accountNumber),
                    :cardName,
                    :cardholderName,
                    :expiryDate,
                    :status,
                    :issueDate,
                    now(),
                    now()
                )
                on conflict (card_number)
                do update set
                    card_token = excluded.card_token,
                    account_id = excluded.account_id,
                    card_name = excluded.card_name,
                    cardholder_name = excluded.cardholder_name,
                    expiry_date = excluded.expiry_date,
                    status = excluded.status,
                    issue_date = excluded.issue_date,
                    updated_at = now()
                """;

        List<SqlParameterSource> batch = commands.stream()
                .flatMap(command -> command.cards().stream()
                        .map(card -> cardParams(command.accountNumber(), card)))
                .toList();

        if (batch.isEmpty()) {
            return;
        }

        jdbcTemplate.batchUpdate(sql, batch.toArray(SqlParameterSource[]::new));
    }

    private SqlParameterSource cardParams(String accountNumber, CardDetail card) {
        return new MapSqlParameterSource()
                .addValue("accountNumber", accountNumber)
                .addValue("cardNumber", card.cardNumber())
                .addValue("cardToken", card.cardToken())
                .addValue("cardName", card.cardName())
                .addValue("cardholderName", card.cardholderName())
                .addValue("expiryDate", card.expiryDate())
                .addValue("status", card.status())
                .addValue("issueDate", card.issueDate());
    }
}
