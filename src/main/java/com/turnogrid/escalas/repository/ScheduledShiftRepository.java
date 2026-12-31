package com.turnogrid.escalas.repository;

import com.turnogrid.escalas.domain.ScheduledShift;
import com.turnogrid.escalas.domain.enums.ShiftStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;

public interface ScheduledShiftRepository extends JpaRepository<ScheduledShift, Long> {
    List<ScheduledShift> findByDepartmentIdAndDataBetweenOrderByDataAscHoraInicioAsc(
            Long departmentId, LocalDate start, LocalDate end);
    List<ScheduledShift> findByDataBetweenOrderByDepartmentNomeAscDataAscHoraInicioAsc(
            LocalDate start, LocalDate end);
    List<ScheduledShift> findByEmployeeIdAndDataBetweenOrderByDataAscHoraInicioAsc(
            Long employeeId, LocalDate start, LocalDate end);
    List<ScheduledShift> findByDepartmentIdAndDataBetweenAndOrigem(
            Long departmentId, LocalDate start, LocalDate end, String origem);
    long countByDataBetweenAndStatusIn(LocalDate start, LocalDate end, List<ShiftStatus> statuses);
    long countByDepartmentIdAndDataBetweenAndStatusIn(
            Long departmentId, LocalDate start, LocalDate end, List<ShiftStatus> statuses);
}
