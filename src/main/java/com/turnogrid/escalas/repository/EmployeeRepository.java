package com.turnogrid.escalas.repository;

import com.turnogrid.escalas.domain.Employee;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {
    Optional<Employee> findByUserEmail(String email);
    Optional<Employee> findByUserId(Long userId);
    List<Employee> findByDepartmentIdAndAtivoTrueOrderByUserNomeAsc(Long departmentId);
    List<Employee> findByAtivoTrueOrderByDepartmentNomeAscUserNomeAsc();
    boolean existsByMatricula(String matricula);
}
