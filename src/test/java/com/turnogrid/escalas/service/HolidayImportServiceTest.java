package com.turnogrid.escalas.service;

import com.turnogrid.escalas.config.AppProperties;
import com.turnogrid.escalas.domain.Holiday;
import com.turnogrid.escalas.dto.HolidayImportResponse;
import com.turnogrid.escalas.exception.BusinessRuleException;
import com.turnogrid.escalas.repository.HolidayRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HolidayImportServiceTest {

    @Mock private HolidayRepository holidayRepository;
    @Mock private AuditService auditService;

    private AppProperties appProperties;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
    }

    @Test
    @DisplayName("Deve importar feriados de 2027 via BrasilAPI ignorando datas já cadastradas")
    void shouldImportHolidaysFromExternalApiIdempotently() {
        List<HolidayImportService.ExternalHolidayItem> apiItems = List.of(
                new HolidayImportService.ExternalHolidayItem("2027-01-01", "Confraternização mundial", "national"),
                new HolidayImportService.ExternalHolidayItem("2027-04-21", "Tiradentes", "national")
        );

        HolidayImportService service = new HolidayImportService(holidayRepository, auditService, appProperties) {
            @Override
            protected List<ExternalHolidayItem> fetchFromExternalApi(int year) {
                return apiItems;
            }
        };

        when(holidayRepository.existsByData(LocalDate.of(2027, 1, 1))).thenReturn(true);
        when(holidayRepository.existsByData(LocalDate.of(2027, 4, 21))).thenReturn(false);
        when(holidayRepository.save(any(Holiday.class))).thenAnswer(inv -> inv.getArgument(0));

        HolidayImportResponse res = service.importNationalHolidays(2027);

        assertEquals(2027, res.year());
        assertEquals(HolidayImportService.SOURCE_BRASIL_API, res.source());
        assertEquals(1, res.importedCount());
        assertEquals(1, res.skippedCount());
        assertEquals(LocalDate.of(2027, 4, 21), res.holidays().get(0).getData());
        verify(auditService).record(eq("Holiday"), eq("IMPORT:2027"), eq("IMPORT"), isNull(), contains("BRASIL_API"));
    }

    @Test
    @DisplayName("Deve acionar fallback nacional com feriados móveis corretos de 2027 quando a API falhar")
    void shouldFallbackToCalculatedNationalHolidaysFor2027WhenApiFails() {
        HolidayImportService service = new HolidayImportService(holidayRepository, auditService, appProperties) {
            @Override
            protected List<ExternalHolidayItem> fetchFromExternalApi(int year) {
                throw new RuntimeException("Timeout na BrasilAPI");
            }
        };

        when(holidayRepository.existsByData(any())).thenReturn(false);
        when(holidayRepository.save(any(Holiday.class))).thenAnswer(inv -> inv.getArgument(0));

        HolidayImportResponse res = service.importNationalHolidays(2027);

        assertEquals(HolidayImportService.SOURCE_FALLBACK, res.source());
        assertEquals(13, res.importedCount());
        assertEquals(0, res.skippedCount());

        List<LocalDate> dates = res.holidays().stream().map(Holiday::getData).toList();
        assertTrue(dates.contains(LocalDate.of(2027, 2, 9)), "Carnaval 2027");
        assertTrue(dates.contains(LocalDate.of(2027, 3, 26)), "Sexta-feira Santa 2027");
        assertTrue(dates.contains(LocalDate.of(2027, 3, 28)), "Páscoa 2027");
        assertTrue(dates.contains(LocalDate.of(2027, 5, 27)), "Corpus Christi 2027");
        assertTrue(dates.contains(LocalDate.of(2027, 11, 20)), "Consciência Negra 2027");
        assertTrue(dates.contains(LocalDate.of(2027, 12, 25)), "Natal 2027");
    }

    @Test
    @DisplayName("Deve rejeitar importação para ano fora do intervalo permitido")
    void shouldRejectInvalidYear() {
        HolidayImportService service = new HolidayImportService(holidayRepository, auditService, appProperties);

        BusinessRuleException ex = assertThrows(
                BusinessRuleException.class,
                () -> service.importNationalHolidays(1990)
        );
        assertEquals("INVALID_YEAR", ex.getCode());
        verifyNoInteractions(holidayRepository);
    }
}
