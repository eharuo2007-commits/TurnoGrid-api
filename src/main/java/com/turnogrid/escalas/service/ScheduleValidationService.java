package com.turnogrid.escalas.service;

import com.turnogrid.escalas.config.AppProperties;
import com.turnogrid.escalas.domain.Department;
import com.turnogrid.escalas.domain.Holiday;
import com.turnogrid.escalas.domain.ScheduledShift;
import com.turnogrid.escalas.domain.enums.ShiftStatus;
import com.turnogrid.escalas.dto.CoverageGapDto;
import com.turnogrid.escalas.dto.ValidationIssueDto;
import com.turnogrid.escalas.exception.BusinessRuleException;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ScheduleValidationService {

    private final AppProperties appProperties;

    public ScheduleValidationService(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    public int getMinRestHours() {
        return appProperties.getRules().getMinRestHours();
    }

    /**
     * Verifica se há sobreposição de horário entre o turno candidato e turnos existentes
     * do mesmo colaborador (apenas status PREVISTO ocupa faixa horária efetiva).
     */
    public boolean hasOverlap(ScheduledShift candidate, List<ScheduledShift> existingShifts) {
        if (candidate.getStatus() != ShiftStatus.PREVISTO) {
            return false;
        }
        LocalDateTime candStart = candidate.getStartDateTime();
        LocalDateTime candEnd = candidate.getEndDateTime();

        for (ScheduledShift other : existingShifts) {
            if (other.getStatus() != ShiftStatus.PREVISTO) {
                continue;
            }
            if (candidate.getId() != null && candidate.getId().equals(other.getId())) {
                continue;
            }
            if (candidate.getEmployee() != null && other.getEmployee() != null
                    && candidate.getEmployee().getId() != null
                    && !candidate.getEmployee().getId().equals(other.getEmployee().getId())) {
                continue;
            }
            LocalDateTime otherStart = other.getStartDateTime();
            LocalDateTime otherEnd = other.getEndDateTime();

            // [candStart, candEnd) overlaps [otherStart, otherEnd) iff candStart < otherEnd && otherStart < candEnd
            if (candStart.isBefore(otherEnd) && otherStart.isBefore(candEnd)) {
                return true;
            }
        }
        return false;
    }

    public void validateNoOverlap(ScheduledShift candidate, List<ScheduledShift> existingShifts) {
        if (hasOverlap(candidate, existingShifts)) {
            throw new BusinessRuleException(
                    "SHIFT_OVERLAP",
                    "Sobreposição de horário detectada para o colaborador em " + candidate.getData()
                            + " (" + candidate.getHoraInicio() + "–" + candidate.getHoraFim() + ")."
            );
        }
    }

    /**
     * Retorna alertas quando o descanso entre o fim de um turno e o início do próximo
     * for inferior à interjornada mínima configurada (padrão: 11 horas).
     */
    public List<ValidationIssueDto> checkRestPeriod(ScheduledShift candidate, List<ScheduledShift> existingShifts) {
        int minRestHours = getMinRestHours();
        return checkRestPeriod(candidate, existingShifts, minRestHours);
    }

    public List<ValidationIssueDto> checkRestPeriod(
            ScheduledShift candidate, List<ScheduledShift> existingShifts, int minRestHours) {
        List<ValidationIssueDto> issues = new ArrayList<>();
        if (candidate.getStatus() != ShiftStatus.PREVISTO) {
            return issues;
        }
        long minRestMinutes = minRestHours * 60L;
        LocalDateTime candStart = candidate.getStartDateTime();
        LocalDateTime candEnd = candidate.getEndDateTime();
        Long empId = candidate.getEmployee() != null ? candidate.getEmployee().getId() : null;

        for (ScheduledShift other : existingShifts) {
            if (other.getStatus() != ShiftStatus.PREVISTO) {
                continue;
            }
            if (candidate.getId() != null && candidate.getId().equals(other.getId())) {
                continue;
            }
            if (empId != null && other.getEmployee() != null && other.getEmployee().getId() != null
                    && !empId.equals(other.getEmployee().getId())) {
                continue;
            }
            LocalDateTime otherStart = other.getStartDateTime();
            LocalDateTime otherEnd = other.getEndDateTime();

            // Outro turno termina antes (ou no início) do candidato
            if (!otherEnd.isAfter(candStart)) {
                long restMinutes = Duration.between(otherEnd, candStart).toMinutes();
                if (restMinutes < minRestMinutes) {
                    double restHours = Math.round((restMinutes / 60.0) * 10.0) / 10.0;
                    issues.add(new ValidationIssueDto(
                            "WARNING",
                            "INTERJORNADA_MINIMA",
                            "Interjornada insuficiente (" + restHours + "h < " + minRestHours + "h) entre "
                                    + other.getData() + " e " + candidate.getData() + ".",
                            empId,
                            candidate.getData()
                    ));
                }
            }
            // Candidato termina antes (ou no início) de outro turno
            else if (!candEnd.isAfter(otherStart)) {
                long restMinutes = Duration.between(candEnd, otherStart).toMinutes();
                if (restMinutes < minRestMinutes) {
                    double restHours = Math.round((restMinutes / 60.0) * 10.0) / 10.0;
                    issues.add(new ValidationIssueDto(
                            "WARNING",
                            "INTERJORNADA_MINIMA",
                            "Interjornada insuficiente (" + restHours + "h < " + minRestHours + "h) entre "
                                    + candidate.getData() + " e " + other.getData() + ".",
                            empId,
                            candidate.getData()
                    ));
                }
            }
        }
        return issues;
    }

    /**
     * Analisa todos os turnos PREVISTO de uma lista agrupados por colaborador para apontar
     * violações de interjornada no mês/período.
     */
    public List<ValidationIssueDto> findAllRestWarnings(List<ScheduledShift> shifts) {
        int minRestHours = getMinRestHours();
        long minRestMinutes = minRestHours * 60L;
        List<ValidationIssueDto> warnings = new ArrayList<>();

        Map<Long, List<ScheduledShift>> byEmployee = shifts.stream()
                .filter(s -> s.getStatus() == ShiftStatus.PREVISTO && s.getEmployee() != null)
                .collect(Collectors.groupingBy(s -> s.getEmployee().getId()));

        for (Map.Entry<Long, List<ScheduledShift>> entry : byEmployee.entrySet()) {
            List<ScheduledShift> sorted = entry.getValue().stream()
                    .sorted(Comparator.comparing(ScheduledShift::getStartDateTime))
                    .toList();
            for (int i = 1; i < sorted.size(); i++) {
                ScheduledShift prev = sorted.get(i - 1);
                ScheduledShift curr = sorted.get(i);
                long restMinutes = Duration.between(prev.getEndDateTime(), curr.getStartDateTime()).toMinutes();
                if (restMinutes >= 0 && restMinutes < minRestMinutes) {
                    double restHours = Math.round((restMinutes / 60.0) * 10.0) / 10.0;
                    warnings.add(new ValidationIssueDto(
                            "WARNING",
                            "INTERJORNADA_MINIMA",
                            curr.getEmployee().getUser().getNome() + ": descanso de " + restHours
                                    + "h (< " + minRestHours + "h) entre " + prev.getData() + " e " + curr.getData(),
                            entry.getKey(),
                            curr.getData()
                    ));
                }
            }
        }
        return warnings;
    }

    /**
     * Avalia a cobertura mínima diária de um departamento em um intervalo de datas.
     * Departamentos que não operam em feriado ignoram feriados; departamentos 5x2 ignoram fins de semana.
     */
    public List<CoverageGapDto> evaluateCoverage(
            Department department,
            LocalDate start,
            LocalDate end,
            List<ScheduledShift> deptShifts,
            List<Holiday> holidays) {

        int minRequired = department.getMinimoPorTurno() != null ? department.getMinimoPorTurno() : 0;
        if (minRequired <= 0) {
            return List.of();
        }

        Set<LocalDate> holidayDates = holidays.stream().map(Holiday::getData).collect(Collectors.toSet());
        Map<LocalDate, Long> countByDay = deptShifts.stream()
                .filter(s -> s.getStatus() == ShiftStatus.PREVISTO)
                .collect(Collectors.groupingBy(ScheduledShift::getData, Collectors.counting()));

        // Se o departamento não opera em feriado e é majoritariamente comercial (ex.: Administrativo),
        // não marca sábado/domingo como descobertura.
        boolean skipWeekends = !Boolean.TRUE.equals(department.getOperaEmFeriado());

        List<CoverageGapDto> gaps = new ArrayList<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            if (!Boolean.TRUE.equals(department.getOperaEmFeriado()) && holidayDates.contains(d)) {
                continue;
            }
            if (skipWeekends && (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY)) {
                continue;
            }
            long count = countByDay.getOrDefault(d, 0L);
            if (count < minRequired) {
                gaps.add(new CoverageGapDto(
                        d,
                        department.getId(),
                        department.getNome(),
                        count,
                        minRequired,
                        "Descobertura em " + d + ": " + count + " escalado(s), mínimo exigido " + minRequired + "."
                ));
            }
        }
        return gaps;
    }

    /**
     * Valida se a troca de turnos entre Colaborador A e Colaborador B não gera sobreposição
     * nem viola a interjornada mínima de nenhum dos dois.
     */
    public List<ValidationIssueDto> validateSwap(
            ScheduledShift origin,
            ScheduledShift target,
            List<ScheduledShift> originEmpShifts,
            List<ScheduledShift> targetEmpShifts) {

        List<ValidationIssueDto> issues = new ArrayList<>();
        if (origin.getEmployee().getId().equals(target.getEmployee().getId())) {
            throw new BusinessRuleException("INVALID_SWAP", "A troca deve ocorrer entre colaboradores diferentes.");
        }
        if (origin.getStatus() != ShiftStatus.PREVISTO || target.getStatus() != ShiftStatus.PREVISTO) {
            throw new BusinessRuleException("INVALID_SWAP_STATUS", "Apenas turnos com status PREVISTO podem ser trocados.");
        }

        // Simula o colaborador de origem assumindo o horário de destino
        ScheduledShift simulatedForOrigin = new ScheduledShift(
                null, origin.getEmployee(), target.getDepartment(),
                target.getData(), target.getHoraInicio(), target.getHoraFim(),
                target.getNoturno(), ShiftStatus.PREVISTO, "SIMULACAO", null
        );
        List<ScheduledShift> originWithoutCurrent = originEmpShifts.stream()
                .filter(s -> !s.getId().equals(origin.getId()))
                .toList();
        if (hasOverlap(simulatedForOrigin, originWithoutCurrent)) {
            issues.add(new ValidationIssueDto(
                    "ERROR", "SHIFT_OVERLAP",
                    "Troca gera sobreposição de horário para " + origin.getEmployee().getUser().getNome()
                            + " em " + target.getData() + ".",
                    origin.getEmployee().getId(), target.getData()
            ));
        }
        issues.addAll(checkRestPeriod(simulatedForOrigin, originWithoutCurrent));

        // Simula o colaborador de destino assumindo o horário de origem
        ScheduledShift simulatedForTarget = new ScheduledShift(
                null, target.getEmployee(), origin.getDepartment(),
                origin.getData(), origin.getHoraInicio(), origin.getHoraFim(),
                origin.getNoturno(), ShiftStatus.PREVISTO, "SIMULACAO", null
        );
        List<ScheduledShift> targetWithoutCurrent = targetEmpShifts.stream()
                .filter(s -> !s.getId().equals(target.getId()))
                .toList();
        if (hasOverlap(simulatedForTarget, targetWithoutCurrent)) {
            issues.add(new ValidationIssueDto(
                    "ERROR", "SHIFT_OVERLAP",
                    "Troca gera sobreposição de horário para " + target.getEmployee().getUser().getNome()
                            + " em " + origin.getData() + ".",
                    target.getEmployee().getId(), origin.getData()
            ));
        }
        issues.addAll(checkRestPeriod(simulatedForTarget, targetWithoutCurrent));

        return issues;
    }
}
