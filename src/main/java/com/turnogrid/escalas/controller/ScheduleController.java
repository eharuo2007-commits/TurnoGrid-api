package com.turnogrid.escalas.controller;

import com.turnogrid.escalas.domain.*;
import com.turnogrid.escalas.domain.enums.ShiftStatus;
import com.turnogrid.escalas.domain.enums.UserRole;
import com.turnogrid.escalas.dto.*;
import com.turnogrid.escalas.exception.ResourceNotFoundException;
import com.turnogrid.escalas.repository.*;
import com.turnogrid.escalas.service.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/schedules")
public class ScheduleController {

    private final ScheduleGenerationService generationService;
    private final ScheduleValidationService validationService;
    private final CsvExportService csvExportService;
    private final AuditService auditService;
    private final ScheduledShiftRepository shiftRepository;
    private final DepartmentRepository departmentRepository;
    private final EmployeeRepository employeeRepository;
    private final HolidayRepository holidayRepository;
    private final UserRepository userRepository;

    public ScheduleController(
            ScheduleGenerationService generationService,
            ScheduleValidationService validationService,
            CsvExportService csvExportService,
            AuditService auditService,
            ScheduledShiftRepository shiftRepository,
            DepartmentRepository departmentRepository,
            EmployeeRepository employeeRepository,
            HolidayRepository holidayRepository,
            UserRepository userRepository) {
        this.generationService = generationService;
        this.validationService = validationService;
        this.csvExportService = csvExportService;
        this.auditService = auditService;
        this.shiftRepository = shiftRepository;
        this.departmentRepository = departmentRepository;
        this.employeeRepository = employeeRepository;
        this.holidayRepository = holidayRepository;
        this.userRepository = userRepository;
    }

    public record ShiftUpsertRequest(
            @NotNull Long employeeId,
            @NotNull LocalDate data,
            @NotNull LocalTime horaInicio,
            @NotNull LocalTime horaFim,
            Boolean noturno,
            @NotNull ShiftStatus status,
            String observacao
    ) {}

    @PostMapping("/generate")
    public ScheduleGenerationResponse generate(
            @RequestParam Long departmentId,
            @RequestParam int year,
            @RequestParam int month,
            Authentication auth) {
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        enforceManagerOrAdminDepartment(user, departmentId);
        return generationService.generateMonthlySchedule(departmentId, year, month);
    }

    @GetMapping
    public ScheduleMatrixResponse getSchedule(
            @RequestParam int year,
            @RequestParam int month,
            @RequestParam(required = false) Long departmentId,
            Authentication auth) {
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        YearMonth ym = YearMonth.of(year, month);
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();

        List<ScheduledShift> shifts;
        Long scopedDeptId = departmentId;

        if (user.getRole() == UserRole.COLABORADOR) {
            Employee emp = employeeRepository.findByUserEmail(user.getEmail()).orElse(null);
            shifts = emp != null
                    ? shiftRepository.findByEmployeeIdAndDataBetweenOrderByDataAscHoraInicioAsc(emp.getId(), start, end)
                    : List.of();
            scopedDeptId = emp != null ? emp.getDepartment().getId() : null;
        } else if (user.getRole() == UserRole.GESTOR) {
            Employee gestor = employeeRepository.findByUserEmail(user.getEmail()).orElse(null);
            scopedDeptId = gestor != null ? gestor.getDepartment().getId() : -1L;
            shifts = shiftRepository.findByDepartmentIdAndDataBetweenOrderByDataAscHoraInicioAsc(scopedDeptId, start, end);
        } else {
            shifts = scopedDeptId != null
                    ? shiftRepository.findByDepartmentIdAndDataBetweenOrderByDataAscHoraInicioAsc(scopedDeptId, start, end)
                    : shiftRepository.findByDataBetweenOrderByDepartmentNomeAscDataAscHoraInicioAsc(start, end);
        }

        List<Holiday> holidays = holidayRepository.findByDataBetweenOrderByDataAsc(start, end);
        List<CoverageGapDto> gaps = new ArrayList<>();
        if (user.getRole() != UserRole.COLABORADOR) {
            List<Department> depts = scopedDeptId != null
                    ? departmentRepository.findById(scopedDeptId).map(List::of).orElse(List.of())
                    : departmentRepository.findByAtivoTrueOrderByNomeAsc();
            for (Department d : depts) {
                List<ScheduledShift> deptShifts = shifts.stream()
                        .filter(s -> s.getDepartment().getId().equals(d.getId()))
                        .toList();
                gaps.addAll(validationService.evaluateCoverage(d, start, end, deptShifts, holidays));
            }
        }

        List<ValidationIssueDto> restWarnings = validationService.findAllRestWarnings(shifts);
        List<EmployeeHoursSummaryDto> summary = buildHoursSummary(shifts);

        return new ScheduleMatrixResponse(
                year, month, scopedDeptId,
                shifts.stream().map(this::toDto).toList(),
                gaps, restWarnings, summary
        );
    }

    @PostMapping("/shifts")
    public ResponseEntity<Map<String, Object>> createShift(
            @Valid @RequestBody ShiftUpsertRequest req,
            Authentication auth) {
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        Employee emp = employeeRepository.findById(req.employeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Colaborador não encontrado."));
        enforceManagerOrAdminDepartment(user, emp.getDepartment().getId());

        ScheduledShift candidate = new ScheduledShift(
                null, emp, emp.getDepartment(), req.data(),
                req.horaInicio(), req.horaFim(), Boolean.TRUE.equals(req.noturno()),
                req.status(), "MANUAL", req.observacao()
        );

        List<ScheduledShift> nearby = shiftRepository.findByEmployeeIdAndDataBetweenOrderByDataAscHoraInicioAsc(
                emp.getId(), req.data().minusDays(2), req.data().plusDays(2));
        validationService.validateNoOverlap(candidate, nearby);
        List<ValidationIssueDto> warnings = validationService.checkRestPeriod(candidate, nearby);

        ScheduledShift saved = shiftRepository.save(candidate);
        auditService.record("ScheduledShift", saved.getId(), "CREATE", null,
                emp.getUser().getEmail() + " " + saved.getData() + " " + saved.getStatus());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("shift", toDto(saved));
        body.put("warnings", warnings);
        return ResponseEntity.status(HttpStatus.CREATED).body(body);
    }

    @PutMapping("/shifts/{id}")
    public ResponseEntity<Map<String, Object>> updateShift(
            @PathVariable Long id,
            @Valid @RequestBody ShiftUpsertRequest req,
            Authentication auth) {
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        ScheduledShift shift = shiftRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Turno não encontrado: " + id));
        enforceManagerOrAdminDepartment(user, shift.getDepartment().getId());

        String oldVal = shift.getStatus() + " " + shift.getHoraInicio() + "-" + shift.getHoraFim();
        shift.setData(req.data());
        shift.setHoraInicio(req.horaInicio());
        shift.setHoraFim(req.horaFim());
        shift.setNoturno(Boolean.TRUE.equals(req.noturno()));
        shift.setStatus(req.status());
        shift.setOrigem("MANUAL");
        shift.setObservacao(req.observacao());

        List<ScheduledShift> nearby = shiftRepository.findByEmployeeIdAndDataBetweenOrderByDataAscHoraInicioAsc(
                shift.getEmployee().getId(), req.data().minusDays(2), req.data().plusDays(2));
        validationService.validateNoOverlap(shift, nearby);
        List<ValidationIssueDto> warnings = validationService.checkRestPeriod(shift, nearby);

        ScheduledShift saved = shiftRepository.save(shift);
        auditService.record("ScheduledShift", saved.getId(), "UPDATE", oldVal,
                saved.getStatus() + " " + saved.getHoraInicio() + "-" + saved.getHoraFim());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("shift", toDto(saved));
        body.put("warnings", warnings);
        return ResponseEntity.ok(body);
    }

    @DeleteMapping("/shifts/{id}")
    public ResponseEntity<Void> deleteShift(@PathVariable Long id, Authentication auth) {
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        ScheduledShift shift = shiftRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Turno não encontrado: " + id));
        enforceManagerOrAdminDepartment(user, shift.getDepartment().getId());

        String oldVal = shift.getEmployee().getUser().getEmail() + " " + shift.getData() + " " + shift.getStatus();
        shiftRepository.delete(shift);
        auditService.record("ScheduledShift", id, "DELETE", oldVal, null);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/export/csv")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam int year,
            @RequestParam int month,
            @RequestParam(required = false) Long departmentId,
            Authentication auth) {
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        if (user.getRole() == UserRole.COLABORADOR) {
            throw new AccessDeniedException("Exportação CSV restrita a RH e Gestores.");
        }
        Long scopedDeptId = departmentId;
        if (user.getRole() == UserRole.GESTOR) {
            Employee gestor = employeeRepository.findByUserEmail(user.getEmail()).orElseThrow();
            scopedDeptId = gestor.getDepartment().getId();
        }
        YearMonth ym = YearMonth.of(year, month);
        List<ScheduledShift> shifts = scopedDeptId != null
                ? shiftRepository.findByDepartmentIdAndDataBetweenOrderByDataAscHoraInicioAsc(
                        scopedDeptId, ym.atDay(1), ym.atEndOfMonth())
                : shiftRepository.findByDataBetweenOrderByDepartmentNomeAscDataAscHoraInicioAsc(
                        ym.atDay(1), ym.atEndOfMonth());

        byte[] csv = csvExportService.exportScheduleCsv(shifts, buildHoursSummary(shifts));
        String filename = "escala_" + year + "_" + String.format("%02d", month) + ".csv";

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(csv);
    }

    private void enforceManagerOrAdminDepartment(User user, Long departmentId) {
        if (user.getRole() == UserRole.ADMIN) return;
        if (user.getRole() == UserRole.GESTOR) {
            Employee gestor = employeeRepository.findByUserEmail(user.getEmail())
                    .orElseThrow(() -> new AccessDeniedException("Gestor sem vínculo de departamento."));
            if (gestor.getDepartment().getId().equals(departmentId)) return;
        }
        throw new AccessDeniedException("Acesso permitido apenas para ADMIN ou GESTOR do departamento.");
    }

    private List<EmployeeHoursSummaryDto> buildHoursSummary(List<ScheduledShift> shifts) {
        Map<Long, List<ScheduledShift>> byEmp = shifts.stream()
                .collect(Collectors.groupingBy(s -> s.getEmployee().getId()));
        List<EmployeeHoursSummaryDto> list = new ArrayList<>();
        for (List<ScheduledShift> empShifts : byEmp.values()) {
            Employee e = empShifts.get(0).getEmployee();
            double hours = empShifts.stream().mapToDouble(ScheduledShift::getDurationHours).sum();
            long worked = empShifts.stream().filter(s -> s.getStatus() == ShiftStatus.PREVISTO).count();
            long off = empShifts.stream().filter(s -> s.getStatus() == ShiftStatus.FOLGA || s.getStatus() == ShiftStatus.FERIADO).count();
            long abs = empShifts.stream().filter(s -> s.getStatus() == ShiftStatus.ATESTADO || s.getStatus() == ShiftStatus.FERIAS).count();
            list.add(new EmployeeHoursSummaryDto(
                    e.getId(), e.getUser().getNome(), e.getMatricula(), e.getDepartment().getNome(),
                    Math.round(hours * 10.0) / 10.0, worked, off, abs
            ));
        }
        list.sort(Comparator.comparing(EmployeeHoursSummaryDto::departmentName)
                .thenComparing(EmployeeHoursSummaryDto::employeeName));
        return list;
    }

    private ScheduledShiftDto toDto(ScheduledShift s) {
        return new ScheduledShiftDto(
                s.getId(),
                s.getEmployee().getId(),
                s.getEmployee().getUser().getNome(),
                s.getEmployee().getMatricula(),
                s.getDepartment().getId(),
                s.getDepartment().getNome(),
                s.getData(),
                s.getHoraInicio(),
                s.getHoraFim(),
                Boolean.TRUE.equals(s.getNoturno()),
                s.getStatus(),
                s.getOrigem(),
                s.getObservacao(),
                Math.round(s.getDurationHours() * 10.0) / 10.0
        );
    }
}
