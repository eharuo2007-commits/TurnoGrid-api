package com.turnogrid.escalas.controller;

import com.turnogrid.escalas.domain.Employee;
import com.turnogrid.escalas.domain.User;
import com.turnogrid.escalas.domain.enums.UserRole;
import com.turnogrid.escalas.dto.DashboardKpiDto;
import com.turnogrid.escalas.repository.EmployeeRepository;
import com.turnogrid.escalas.repository.UserRepository;
import com.turnogrid.escalas.service.DashboardService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;
    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;

    public DashboardController(
            DashboardService dashboardService,
            UserRepository userRepository,
            EmployeeRepository employeeRepository) {
        this.dashboardService = dashboardService;
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
    }

    @GetMapping("/kpis")
    public DashboardKpiDto getKpis(
            @RequestParam int year,
            @RequestParam int month,
            @RequestParam(required = false) Long departmentId,
            Authentication auth) {
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        Long scopedDept = departmentId;
        if (user.getRole() == UserRole.GESTOR || user.getRole() == UserRole.COLABORADOR) {
            Employee emp = employeeRepository.findByUserEmail(user.getEmail()).orElse(null);
            scopedDept = emp != null ? emp.getDepartment().getId() : -1L;
        }
        return dashboardService.getKpis(year, month, scopedDept);
    }
}
