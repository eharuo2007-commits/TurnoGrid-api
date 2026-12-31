package com.turnogrid.escalas.service;

import com.turnogrid.escalas.config.AppProperties;
import com.turnogrid.escalas.domain.*;
import com.turnogrid.escalas.domain.enums.ShiftStatus;
import com.turnogrid.escalas.domain.enums.ShiftTemplateType;
import com.turnogrid.escalas.dto.CoverageGapDto;
import com.turnogrid.escalas.dto.ScheduleGenerationResponse;
import com.turnogrid.escalas.dto.ValidationIssueDto;
import com.turnogrid.escalas.exception.ResourceNotFoundException;
import com.turnogrid.escalas.repository.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ScheduleGenerationService {

    public static final String ORIGIN_AUTO = "AUTO_GERADA";

    private final DepartmentRepository departmentRepository;
    private final EmployeeRepository employeeRepository;
    private final EmployeeShiftAssignmentRepository assignmentRepository;
    private final ScheduledShiftRepository scheduledShiftRepository;
    private final HolidayRepository holidayRepository;
    private final ScheduleValidationService validationService;
    private final AuditService auditService;
    private final AppProperties appProperties;

    public ScheduleGenerationService(
            DepartmentRepository departmentRepository,
            EmployeeRepository employeeRepository,
            EmployeeShiftAssignmentRepository assignmentRepository,
            ScheduledShiftRepository scheduledShiftRepository,
            HolidayRepository holidayRepository,
            ScheduleValidationService validationService,
            AuditService auditService,
            AppProperties appProperties) {
        this.departmentRepository = departmentRepository;
        this.employeeRepository = employeeRepository;
        this.assignmentRepository = assignmentRepository;
        this.scheduledShiftRepository = scheduledShiftRepository;
        this.holidayRepository = holidayRepository;
        this.validationService = validationService;
        this.auditService = auditService;
        this.appProperties = appProperties;
    }

    /**
     * Gera automaticamente a escala mensal de um departamento, preservando exceções manuais
     * (férias, atestados, ajustes manuais) e validando feriados, interjornada e cobertura mínima.
     */
    @Transactional
    public ScheduleGenerationResponse generateMonthlySchedule(Long departmentId, int year, int month) {
        Department department = departmentRepository.findById(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Departamento não encontrado: " + departmentId));

        YearMonth yearMonth = YearMonth.of(year, month);
        LocalDate start = yearMonth.atDay(1);
        LocalDate end = yearMonth.atEndOfMonth();

        List<Employee> employees = employeeRepository.findByDepartmentIdAndAtivoTrueOrderByUserNomeAsc(departmentId);
        List<Holiday> holidays = holidayRepository.findByDataBetweenOrderByDataAsc(start, end);
        Map<LocalDate, Holiday> holidayMap = holidays.stream()
                .collect(Collectors.toMap(Holiday::getData, h -> h, (a, b) -> a));

        // Remove apenas turnos gerados automaticamente previamente para não sobrescrever exceções manuais
        List<ScheduledShift> previousAuto = scheduledShiftRepository
                .findByDepartmentIdAndDataBetweenAndOrigem(departmentId, start, end, ORIGIN_AUTO);
        scheduledShiftRepository.deleteAll(previousAuto);

        List<ScheduledShift> preserved = scheduledShiftRepository
                .findByDepartmentIdAndDataBetweenOrderByDataAscHoraInicioAsc(departmentId, start, end);
        Map<String, ScheduledShift> preservedIndex = new HashMap<>();
        for (ScheduledShift s : preserved) {
            preservedIndex.put(s.getEmployee().getId() + "|" + s.getData(), s);
        }

        List<ScheduledShift> toSave = new ArrayList<>();
        List<ValidationIssueDto> issues = new ArrayList<>();

        for (Employee employee : employees) {
            List<EmployeeShiftAssignment> assignments = assignmentRepository
                    .findByEmployeeIdAndAtivoTrueOrderByDataInicioDesc(employee.getId());
            if (assignments.isEmpty()) {
                issues.add(new ValidationIssueDto(
                        "WARNING", "SEM_MODELO",
                        employee.getUser().getNome() + " não possui modelo de escala atribuído.",
                        employee.getId(), start
                ));
                continue;
            }

            List<ScheduledShift> empExisting = new ArrayList<>(
                    preserved.stream()
                            .filter(s -> s.getEmployee().getId().equals(employee.getId()))
                            .toList()
            );

            for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
                if (preservedIndex.containsKey(employee.getId() + "|" + date)) {
                    continue;
                }
                EmployeeShiftAssignment activeAssignment = resolveAssignmentForDate(assignments, date);
                if (activeAssignment == null) {
                    continue;
                }

                ScheduledShift shift = buildShiftForDay(
                        employee, department, activeAssignment, date, holidayMap.get(date));

                if (!validationService.hasOverlap(shift, empExisting)) {
                    issues.addAll(validationService.checkRestPeriod(shift, empExisting));
                    toSave.add(shift);
                    empExisting.add(shift);
                } else {
                    issues.add(new ValidationIssueDto(
                            "ERROR", "SHIFT_OVERLAP",
                            "Conflito de horário ignorado para " + employee.getUser().getNome() + " em " + date,
                            employee.getId(), date
                    ));
                }
            }
        }

        scheduledShiftRepository.saveAll(toSave);

        List<ScheduledShift> allMonthShifts = scheduledShiftRepository
                .findByDepartmentIdAndDataBetweenOrderByDataAscHoraInicioAsc(departmentId, start, end);
        List<CoverageGapDto> gaps = validationService.evaluateCoverage(department, start, end, allMonthShifts, holidays);

        auditService.record(
                "ScheduleGeneration",
                departmentId + ":" + year + "-" + String.format("%02d", month),
                "GENERATE",
                null,
                "Gerados " + toSave.size() + " turnos; preservadas " + preserved.size() + " exceções; descoberturas: " + gaps.size()
        );

        return new ScheduleGenerationResponse(
                departmentId,
                department.getNome(),
                year,
                month,
                toSave.size(),
                preserved.size(),
                issues,
                gaps
        );
    }

    /**
     * Calcula o turno de um colaborador para uma data específica de acordo com o modelo atribuído.
     * Método puro e facilmente testável unitariamente.
     */
    public ScheduledShift buildShiftForDay(
            Employee employee,
            Department department,
            EmployeeShiftAssignment assignment,
            LocalDate date,
            Holiday holiday) {

        ShiftTemplate template = assignment.getShiftTemplate();
        boolean isWorkDay = isWorkingDay(template, assignment.getDataInicio(), date);

        ShiftStatus status;
        String obs = null;

        if (!isWorkDay) {
            status = ShiftStatus.FOLGA;
        } else if (holiday != null && !Boolean.TRUE.equals(department.getOperaEmFeriado())) {
            status = ShiftStatus.FERIADO;
            obs = "Feriado: " + holiday.getDescricao();
        } else {
            status = ShiftStatus.PREVISTO;
            if (holiday != null) {
                obs = "Operação em feriado: " + holiday.getDescricao();
            }
        }

        return new ScheduledShift(
                null,
                employee,
                department,
                date,
                template.getHoraEntrada(),
                template.getHoraSaida(),
                Boolean.TRUE.equals(template.getNoturno()),
                status,
                ORIGIN_AUTO,
                obs
        );
    }

    /**
     * Determina se a data é dia de trabalho segundo o modelo:
     * - FIXA_SEMANAL 5x2: Segunda a Sexta
     * - FIXA_SEMANAL 6x1: 6 dias trabalhados e 1 folga fixa/rotativa (garante domingo no mês se configurado)
     * - PLANTAO_12X36: alternância par/ímpar a partir de dataInicio
     * - CICLO_NM: ciclo customizado N dias trabalho x M dias folga
     */
    public boolean isWorkingDay(ShiftTemplate template, LocalDate cycleStartDate, LocalDate date) {
        ShiftTemplateType type = template.getTipo();
        long daysSinceStart = ChronoUnit.DAYS.between(cycleStartDate, date);

        if (type == ShiftTemplateType.PLANTAO_12X36) {
            // Dia 0 trabalha, Dia 1 folga (36h descanso entre turnos de 12h)
            return Math.floorMod(daysSinceStart, 2) == 0;
        }

        if (type == ShiftTemplateType.FIXA_SEMANAL) {
            int work = template.getDiasTrabalho() != null ? template.getDiasTrabalho() : 5;
            int off = template.getDiasFolga() != null ? template.getDiasFolga() : 2;
            DayOfWeek dow = date.getDayOfWeek();

            if (work == 5 && off == 2) {
                // Escala administrativa 5x2 padrão: Segunda a Sexta
                return dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY;
            }
            if (work == 6 && off == 1) {
                int fixedOffIso = template.getFolgaDiaSemana() != null
                        ? template.getFolgaDiaSemana()
                        : DayOfWeek.SUNDAY.getValue();
                // Garante ao menos 1 domingo de folga no mês (primeiro domingo do mês)
                if (appProperties.getRules().isRequireSundayOff6x1()
                        && dow == DayOfWeek.SUNDAY
                        && date.getDayOfMonth() <= 7) {
                    return false;
                }
                return dow.getValue() != fixedOffIso;
            }
        }

        // CICLO_NM ou FIXA_SEMANAL customizada
        int workDays = Math.max(1, template.getDiasTrabalho() != null ? template.getDiasTrabalho() : 5);
        int offDays = Math.max(1, template.getDiasFolga() != null ? template.getDiasFolga() : 2);
        int cycleLength = workDays + offDays;
        return Math.floorMod(daysSinceStart, cycleLength) < workDays;
    }

    private EmployeeShiftAssignment resolveAssignmentForDate(
            List<EmployeeShiftAssignment> assignments, LocalDate date) {
        return assignments.stream()
                .filter(a -> !date.isBefore(a.getDataInicio())
                        && (a.getDataFim() == null || !date.isAfter(a.getDataFim())))
                .findFirst()
                .orElse(null);
    }
}
