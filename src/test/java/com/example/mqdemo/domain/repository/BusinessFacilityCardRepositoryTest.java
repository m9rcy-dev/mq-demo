package com.example.mqdemo.domain.repository;

import com.example.mqdemo.application.BusinessAccountCardsCommand;
import com.example.mqdemo.application.CardDetail;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BusinessFacilityCardRepositoryTest {

    @Test
    void upsertBatchSkipsEmptyInput() {
        NamedParameterJdbcTemplate jdbcTemplate = mock(NamedParameterJdbcTemplate.class);
        BusinessFacilityCardRepository repository = new BusinessFacilityCardRepository(jdbcTemplate);

        repository.upsertBatch(List.of());

        verify(jdbcTemplate, never()).batchUpdate(anyString(), any(SqlParameterSource[].class));
    }

    @Test
    void upsertBatchBatchesFacilitiesAccountsAndCards() {
        NamedParameterJdbcTemplate jdbcTemplate = mock(NamedParameterJdbcTemplate.class);
        when(jdbcTemplate.batchUpdate(anyString(), any(SqlParameterSource[].class))).thenReturn(new int[0]);
        BusinessFacilityCardRepository repository = new BusinessFacilityCardRepository(jdbcTemplate);
        List<BusinessAccountCardsCommand> commands = List.of(
                new BusinessAccountCardsCommand(
                        "bf-1",
                        "Acme",
                        "ACC-1",
                        List.of(new CardDetail("4111111111111111", "tok_1", "Primary", "Alice", LocalDate.parse("2026-01-01"),
                                LocalDate.parse("2029-01-01"), "ACTIVE"))
                ),
                new BusinessAccountCardsCommand(
                        "bf-1",
                        "Acme",
                        "ACC-2",
                        List.of(new CardDetail("4111111111111112", "tok_2", "Supplementary", "Bob", LocalDate.parse("2026-01-01"),
                                LocalDate.parse("2029-02-01"), "ACTIVE"))
                )
        );

        repository.upsertBatch(commands);

        ArgumentCaptor<SqlParameterSource[]> captor = ArgumentCaptor.forClass(SqlParameterSource[].class);
        verify(jdbcTemplate, times(3)).batchUpdate(anyString(), captor.capture());
        assertThat(captor.getAllValues().get(0)).hasSize(1);
        assertThat(captor.getAllValues().get(1)).hasSize(2);
        assertThat(captor.getAllValues().get(2)).hasSize(2);
        assertThat(captor.getAllValues().get(2)[0].getValue("cardToken")).isEqualTo("tok_1");
    }

    @Test
    void upsertBatchSkipsCardInsertWhenNoCardsReturned() {
        NamedParameterJdbcTemplate jdbcTemplate = mock(NamedParameterJdbcTemplate.class);
        when(jdbcTemplate.batchUpdate(anyString(), any(SqlParameterSource[].class))).thenReturn(new int[0]);
        BusinessFacilityCardRepository repository = new BusinessFacilityCardRepository(jdbcTemplate);

        repository.upsertBatch(List.of(
                new BusinessAccountCardsCommand("bf-1", "Acme", "ACC-1", List.of())
        ));

        verify(jdbcTemplate, times(2)).batchUpdate(anyString(), any(SqlParameterSource[].class));
    }
}
