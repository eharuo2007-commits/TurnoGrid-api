package com.turnogrid.escalas.repository;

import com.turnogrid.escalas.domain.EmployeeShiftAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;

public interface EmployeeShiftAssignmentRepository extends JpaRepository<EmployeeShiftAssignment, Long> {
    List<EmployeeShiftAssignment> findByEmployeeIdAndAtivoTrueOrderByDataInicioDesc(Long employeeId);
    List<EmployeeShiftAssignment> findByEmployeeDepartmentIdAndAtivoTrueAndDataInicioLessThanEqual(
            Long departmentId, LocalDate date);
}
