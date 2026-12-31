package com.turnogrid.escalas.service;

import com.turnogrid.escalas.domain.Department;
import com.turnogrid.escalas.domain.Holiday;
import com.turnogrid.escalas.domain.ScheduledShift;
import com.turnogrid.escalas.domain.enums.ShiftStatus;
import com.turnogrid.escalas.domain.enums.SwapStatus;
import com.turnogrid.escalas.dto.CoverageGapDto;
import com.turnogrid.escalas.dto.DashboardKpiDto;
import com.turnogrid.escalas.repository.*;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

@Service
public class DashboardService {

    private final DepartmentRepository departmentRepository;
    private final EmployeeRepository employeeRepository;
    private final ScheduledShiftRepository shiftRepository;
    private final HolidayRepository holidayRepository;
    private final ShiftSwapRequestRepository swapRepository;
    private final ScheduleValidationService validationService;

    public DashboardService(
            DepartmentRepository departmentRepository,
            EmployeeRepository employeeRepository,
            ScheduledShiftRepository shiftRepository,
            HolidayRepository holidayRepository,
            ShiftSwapRequestRepository swapRepository,
            ScheduleValidationService validationService) {
        this.departmentRepository = departmentRepository;
        this.employeeRepository = employeeRepository;
        this.shiftRepository = shiftRepository;
        this.holidayRepository = holidayRepository;
        this.swapRepository = swapRepository;
        this.validationService = validationService;
    }

    public DashboardKpiDto getKpis(int year, int month, Long departmentId) {
        YearMonth ym = YearMonth.of(year, month);
        LocalDate start = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();

        List<Holiday> holidays = holidayRepository.findByDataBetweenOrderByDataAsc(start, end);
        List<ScheduledShift> shifts = departmentId != null
                ? shiftRepository.findByDepartmentIdAndDataBetweenOrderByDataAscHoraInicioAsc(departmentId, start, end)
                : shiftRepository.findByDataBetweenOrderByDepartmentNomeAscDataAscHoraInicioAsc(start, end);

        double totalHours = shifts.stream()
                .mapToDouble(ScheduledShift::getDurationHours)
                .sum();
        totalHours = Math.round(totalHours * 10.0) / 10.0;

        long absenteeism = shifts.stream()
                .filter(s -> s.getStatus() == ShiftStatus.ATESTADO)
                .count();

        List<Department> depts = departmentId != null
                ? departmentRepository.findById(departmentId).map(List::of).orElse(List.of())
                : departmentRepository.findByAtivoTrueOrderByNomeAsc();

        List<CoverageGapDto> gaps = new ArrayList<>();
        for (Department d : depts) {
            List<ScheduledShift> deptShifts = shifts.stream()
                    .filter(s -> s.getDepartment().getId().equals(d.getId()))
                    .toList();
            gaps.addAll(validationService.evaluateCoverage(d, start, end, deptShifts, holidays));
        }

        long uncoveredDays = gaps.stream().map(CoverageGapDto::date).distinct().count();
        long pendingSwaps = swapRepository.countByStatus(SwapStatus.PENDENTE);
        long activeEmployees = departmentId != null
                ? employeeRepository.findByDepartmentIdAndAtivoTrueOrderByUserNomeAsc(departmentId).size()
                : employeeRepository.findByAtivoTrueOrderByDepartmentNomeAscUserNomeAsc().size();

        return new DashboardKpiDto(
                year, month, departmentId,
                totalHours, uncoveredDays, pendingSwaps, absenteeism, activeEmployees, gaps
        );
    }
}
