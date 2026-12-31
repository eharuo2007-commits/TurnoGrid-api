package com.turnogrid.escalas.service;

import com.turnogrid.escalas.config.AppProperties;
import com.turnogrid.escalas.domain.*;
import com.turnogrid.escalas.domain.enums.ShiftStatus;
import com.turnogrid.escalas.domain.enums.UserRole;
import com.turnogrid.escalas.dto.CoverageGapDto;
import com.turnogrid.escalas.dto.ValidationIssueDto;
import com.turnogrid.escalas.exception.BusinessRuleException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ScheduleValidationServiceTest {

    private ScheduleValidationService validationService;
    private Department plantaoDept;
    private Employee empA;
    private Employee empB;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getRules().setMinRestHours(11);
        validationService = new ScheduleValidationService(props);

        plantaoDept = new Department(1L, "Plantão Segurança", 2, true, true);
        User userA = new User("Alice", "alice@turnogrid.local", "hash", UserRole.COLABORADOR, true);
        User userB = new User("Bruno", "bruno@turnogrid.local", "hash", UserRole.COLABORADOR, true);
        empA = new Employee(1L, userA, plantaoDept, "MAT-1", "Técnico", LocalDate.of(2024, 1, 1), true);
        empB = new Employee(2L, userB, plantaoDept, "MAT-2", "Técnico", LocalDate.of(2024, 1, 1), true);
    }

    @Test
    @DisplayName("Deve bloquear sobreposição de horário para o mesmo colaborador")
    void shouldBlockOverlappingShifts() {
        LocalDate date = LocalDate.of(2026, 7, 10);
        ScheduledShift existing = new ScheduledShift(
                100L, empA, plantaoDept, date,
                LocalTime.of(8, 0), LocalTime.of(17, 0),
                false, ShiftStatus.PREVISTO, "AUTO_GERADA", null
        );
        ScheduledShift overlapping = new ScheduledShift(
                null, empA, plantaoDept, date,
                LocalTime.of(16, 0), LocalTime.of(22, 0),
                true, ShiftStatus.PREVISTO, "MANUAL", null
        );

        assertTrue(validationService.hasOverlap(overlapping, List.of(existing)));
        BusinessRuleException ex = assertThrows(
                BusinessRuleException.class,
                () -> validationService.validateNoOverlap(overlapping, List.of(existing))
        );
        assertEquals("SHIFT_OVERLAP", ex.getCode());
    }

    @Test
    @DisplayName("Deve alertar quando interjornada for menor que 11 horas")
    void shouldWarnWhenRestPeriodIsLessThan11Hours() {
        ScheduledShift previous = new ScheduledShift(
                1L, empA, plantaoDept, LocalDate.of(2026, 7, 10),
                LocalTime.of(14, 0), LocalTime.of(23, 0),
                true, ShiftStatus.PREVISTO, "AUTO_GERADA", null
        );
        ScheduledShift next = new ScheduledShift(
                2L, empA, plantaoDept, LocalDate.of(2026, 7, 11),
                LocalTime.of(7, 0), LocalTime.of(15, 0),
                false, ShiftStatus.PREVISTO, "MANUAL", null
        );

        List<ValidationIssueDto> warnings = validationService.checkRestPeriod(next, List.of(previous));
        assertFalse(warnings.isEmpty());
        assertEquals("INTERJORNADA_MINIMA", warnings.get(0).code());
        assertEquals("WARNING", warnings.get(0).severity());
        assertTrue(warnings.get(0).message().contains("8.0h"));
    }

    @Test
    @DisplayName("Deve detectar descobertura quando número de escalados for inferior ao mínimo do departamento")
    void shouldDetectMinimumCoverageGap() {
        LocalDate d1 = LocalDate.of(2026, 7, 1);
        LocalDate d2 = LocalDate.of(2026, 7, 2);

        List<ScheduledShift> shifts = List.of(
                // Dia 1: 2 colaboradores (atende mínimo = 2)
                new ScheduledShift(1L, empA, plantaoDept, d1, LocalTime.of(7, 0), LocalTime.of(19, 0), false, ShiftStatus.PREVISTO, "AUTO", null),
                new ScheduledShift(2L, empB, plantaoDept, d1, LocalTime.of(19, 0), LocalTime.of(7, 0), true, ShiftStatus.PREVISTO, "AUTO", null),
                // Dia 2: apenas 1 colaborador (descobertura!)
                new ScheduledShift(3L, empA, plantaoDept, d2, LocalTime.of(7, 0), LocalTime.of(19, 0), false, ShiftStatus.PREVISTO, "AUTO", null)
        );

        List<CoverageGapDto> gaps = validationService.evaluateCoverage(plantaoDept, d1, d2, shifts, List.of());
        assertEquals(1, gaps.size());
        assertEquals(d2, gaps.get(0).date());
        assertEquals(1, gaps.get(0).scheduledCount());
        assertEquals(2, gaps.get(0).minimumRequired());
    }

    @Test
    @DisplayName("Deve validar troca de turno e apontar erro caso gere sobreposição")
    void shouldFlagSwapThatCausesOverlap() {
        LocalDate d1 = LocalDate.of(2026, 7, 10);
        LocalDate d2 = LocalDate.of(2026, 7, 11);

        ScheduledShift originShift = new ScheduledShift(1L, empA, plantaoDept, d1, LocalTime.of(7, 0), LocalTime.of(19, 0), false, ShiftStatus.PREVISTO, "AUTO", null);
        ScheduledShift targetShift = new ScheduledShift(2L, empB, plantaoDept, d2, LocalTime.of(7, 0), LocalTime.of(19, 0), false, ShiftStatus.PREVISTO, "AUTO", null);
        // empA já tem turno no dia d2!
        ScheduledShift empAConflict = new ScheduledShift(3L, empA, plantaoDept, d2, LocalTime.of(10, 0), LocalTime.of(18, 0), false, ShiftStatus.PREVISTO, "AUTO", null);

        List<ValidationIssueDto> issues = validationService.validateSwap(
                originShift, targetShift, List.of(originShift, empAConflict), List.of(targetShift)
        );

        assertTrue(issues.stream().anyMatch(i -> "SHIFT_OVERLAP".equals(i.code()) && "ERROR".equals(i.severity())));
    }
}
