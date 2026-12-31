package com.turnogrid.escalas.service;

import com.turnogrid.escalas.config.AppProperties;
import com.turnogrid.escalas.domain.*;
import com.turnogrid.escalas.domain.enums.HolidayScope;
import com.turnogrid.escalas.domain.enums.ShiftStatus;
import com.turnogrid.escalas.domain.enums.ShiftTemplateType;
import com.turnogrid.escalas.domain.enums.UserRole;
import com.turnogrid.escalas.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class ScheduleGenerationServiceTest {

    @Mock private DepartmentRepository departmentRepository;
    @Mock private EmployeeRepository employeeRepository;
    @Mock private EmployeeShiftAssignmentRepository assignmentRepository;
    @Mock private ScheduledShiftRepository scheduledShiftRepository;
    @Mock private HolidayRepository holidayRepository;
    @Mock private AuditService auditService;

    private ScheduleGenerationService service;
    private Employee employee;
    private Department adminDept;
    private Department plantaoDept;

    @BeforeEach
    void setUp() {
        AppProperties props = new AppProperties();
        props.getRules().setMinRestHours(11);
        props.getRules().setRequireSundayOff6x1(true);

        ScheduleValidationService validationService = new ScheduleValidationService(props);
        service = new ScheduleGenerationService(
                departmentRepository, employeeRepository, assignmentRepository,
                scheduledShiftRepository, holidayRepository, validationService,
                auditService, props
        );

        User user = new User("Colaborador Teste", "teste@turnogrid.local", "hash", UserRole.COLABORADOR, true);
        adminDept = new Department(1L, "Administrativo", 2, false, true);
        plantaoDept = new Department(2L, "Plantão Segurança", 2, true, true);
        employee = new Employee(10L, user, adminDept, "MAT-999", "Analista", LocalDate.of(2025, 1, 1), true);
    }

    @Test
    @DisplayName("Geração 12x36 deve alternar dia trabalhado e folga a partir da data inicial do ciclo")
    void shouldGenerate12x36AlternatingWorkAndRest() {
        ShiftTemplate tpl = new ShiftTemplate(
                1L, "12x36 Noturno", ShiftTemplateType.PLANTAO_12X36,
                1, 1, LocalTime.of(19, 0), LocalTime.of(7, 0),
                60, true, null, true
        );
        LocalDate cycleStart = LocalDate.of(2026, 5, 1);
        EmployeeShiftAssignment assignment = new EmployeeShiftAssignment(1L, employee, tpl, cycleStart, null, true);

        ScheduledShift day1 = service.buildShiftForDay(employee, plantaoDept, assignment, LocalDate.of(2026, 5, 1), null);
        ScheduledShift day2 = service.buildShiftForDay(employee, plantaoDept, assignment, LocalDate.of(2026, 5, 2), null);
        ScheduledShift day3 = service.buildShiftForDay(employee, plantaoDept, assignment, LocalDate.of(2026, 5, 3), null);
        ScheduledShift day4 = service.buildShiftForDay(employee, plantaoDept, assignment, LocalDate.of(2026, 5, 4), null);

        assertEquals(ShiftStatus.PREVISTO, day1.getStatus());
        assertTrue(day1.getNoturno());
        assertEquals(12.0, day1.getDurationHours());
        assertEquals(ShiftStatus.FOLGA, day2.getStatus());
        assertEquals(ShiftStatus.PREVISTO, day3.getStatus());
        assertEquals(ShiftStatus.FOLGA, day4.getStatus());
    }

    @Test
    @DisplayName("Geração 5x2 deve agendar segunda a sexta como PREVISTO e sábado/domingo como FOLGA")
    void shouldGenerate5x2MondayToFridayWithWeekendOff() {
        ShiftTemplate tpl = new ShiftTemplate(
                2L, "5x2 Comercial", ShiftTemplateType.FIXA_SEMANAL,
                5, 2, LocalTime.of(8, 0), LocalTime.of(17, 48),
                60, false, null, true
        );
        LocalDate monday = LocalDate.of(2026, 5, 4); // Segunda-feira
        assertEquals(DayOfWeek.MONDAY, monday.getDayOfWeek());
        EmployeeShiftAssignment assignment = new EmployeeShiftAssignment(2L, employee, tpl, monday, null, true);

        for (int i = 0; i < 5; i++) {
            ScheduledShift shift = service.buildShiftForDay(employee, adminDept, assignment, monday.plusDays(i), null);
            assertEquals(ShiftStatus.PREVISTO, shift.getStatus(), "Dia útil deveria ser PREVISTO: " + monday.plusDays(i));
        }

        ScheduledShift sat = service.buildShiftForDay(employee, adminDept, assignment, monday.plusDays(5), null);
        ScheduledShift sun = service.buildShiftForDay(employee, adminDept, assignment, monday.plusDays(6), null);
        assertEquals(ShiftStatus.FOLGA, sat.getStatus());
        assertEquals(ShiftStatus.FOLGA, sun.getStatus());
    }

    @Test
    @DisplayName("Departamento que não opera em feriado deve receber status FERIADO em vez de PREVISTO")
    void shouldMarkHolidayWhenDepartmentDoesNotOperateOnHoliday() {
        ShiftTemplate tpl = new ShiftTemplate(
                2L, "5x2 Comercial", ShiftTemplateType.FIXA_SEMANAL,
                5, 2, LocalTime.of(8, 0), LocalTime.of(17, 48),
                60, false, null, true
        );
        LocalDate laborDay = LocalDate.of(2026, 5, 1); // Sexta-feira
        Holiday holiday = new Holiday(1L, laborDay, "Dia do Trabalho", HolidayScope.NACIONAL);
        EmployeeShiftAssignment assignment = new EmployeeShiftAssignment(3L, employee, tpl, laborDay, null, true);

        ScheduledShift adminShift = service.buildShiftForDay(employee, adminDept, assignment, laborDay, holiday);
        ScheduledShift plantaoShift = service.buildShiftForDay(employee, plantaoDept, assignment, laborDay, holiday);

        assertEquals(ShiftStatus.FERIADO, adminShift.getStatus());
        assertEquals(ShiftStatus.PREVISTO, plantaoShift.getStatus());
    }

    @Test
    @DisplayName("Escala 6x1 deve garantir ao menos um domingo de folga no mês")
    void shouldGuaranteeSundayOffFor6x1() {
        ShiftTemplate tpl = new ShiftTemplate(
                3L, "6x1 Operacional", ShiftTemplateType.FIXA_SEMANAL,
                6, 1, LocalTime.of(9, 0), LocalTime.of(17, 20),
                60, false, DayOfWeek.WEDNESDAY.getValue(), true
        );
        LocalDate firstSunday = LocalDate.of(2026, 5, 3);
        assertEquals(DayOfWeek.SUNDAY, firstSunday.getDayOfWeek());
        assertFalse(service.isWorkingDay(tpl, LocalDate.of(2026, 5, 1), firstSunday));
    }

    @Test
    @DisplayName("Escala personalizada CICLO_NM (4x2) deve respeitar ciclo de 4 dias trabalho e 2 folga")
    void shouldGenerateCustom4x2Cycle() {
        ShiftTemplate tpl = new ShiftTemplate(
                4L, "4x2 Personalizada", ShiftTemplateType.CICLO_NM,
                4, 2, LocalTime.of(6, 0), LocalTime.of(14, 0),
                60, false, null, true
        );
        LocalDate start = LocalDate.of(2026, 6, 1);
        for (int i = 0; i < 4; i++) {
            assertTrue(service.isWorkingDay(tpl, start, start.plusDays(i)));
        }
        assertFalse(service.isWorkingDay(tpl, start, start.plusDays(4)));
        assertFalse(service.isWorkingDay(tpl, start, start.plusDays(5)));
        assertTrue(service.isWorkingDay(tpl, start, start.plusDays(6)));
    }
}
