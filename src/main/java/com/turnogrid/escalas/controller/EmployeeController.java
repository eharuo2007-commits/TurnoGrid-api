package com.turnogrid.escalas.controller;

import com.turnogrid.escalas.domain.*;
import com.turnogrid.escalas.domain.enums.UserRole;
import com.turnogrid.escalas.exception.BusinessRuleException;
import com.turnogrid.escalas.exception.ResourceNotFoundException;
import com.turnogrid.escalas.repository.*;
import com.turnogrid.escalas.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/employees")
public class EmployeeController {

    private final EmployeeRepository employeeRepository;
    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final ShiftTemplateRepository shiftTemplateRepository;
    private final EmployeeShiftAssignmentRepository assignmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public EmployeeController(
            EmployeeRepository employeeRepository,
            UserRepository userRepository,
            DepartmentRepository departmentRepository,
            ShiftTemplateRepository shiftTemplateRepository,
            EmployeeShiftAssignmentRepository assignmentRepository,
            PasswordEncoder passwordEncoder,
            AuditService auditService) {
        this.employeeRepository = employeeRepository;
        this.userRepository = userRepository;
        this.departmentRepository = departmentRepository;
        this.shiftTemplateRepository = shiftTemplateRepository;
        this.assignmentRepository = assignmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    public record EmployeeResponse(
            Long id, Long userId, String nome, String email, String role,
            Long departmentId, String departmentName, String matricula,
            String cargo, LocalDate dataAdmissao, Boolean ativo,
            Long currentTemplateId, String currentTemplateName
    ) {}

    public record CreateEmployeeRequest(
            @NotBlank String nome,
            @NotBlank @Email String email,
            @NotBlank String password,
            @NotNull UserRole role,
            @NotNull Long departmentId,
            @NotBlank String matricula,
            @NotBlank String cargo,
            @NotNull LocalDate dataAdmissao,
            Long shiftTemplateId,
            LocalDate inicioEscala
    ) {}

    public record UpdateEmployeeRequest(
            @NotBlank String nome,
            @NotNull Long departmentId,
            @NotBlank String cargo,
            Boolean ativo
    ) {}

    public record AssignTemplateRequest(
            @NotNull Long shiftTemplateId,
            @NotNull LocalDate dataInicio,
            LocalDate dataFim
    ) {}

    @GetMapping
    public List<EmployeeResponse> list(
            @RequestParam(required = false) Long departmentId,
            Authentication auth) {
        User currentUser = userRepository.findByEmail(auth.getName()).orElseThrow();
        List<Employee> list;

        if (currentUser.getRole() == UserRole.COLABORADOR) {
            list = employeeRepository.findByUserEmail(currentUser.getEmail())
                    .map(List::of).orElse(List.of());
        } else if (currentUser.getRole() == UserRole.GESTOR) {
            Employee gestor = employeeRepository.findByUserEmail(currentUser.getEmail()).orElse(null);
            Long gestorDept = gestor != null ? gestor.getDepartment().getId() : -1L;
            list = employeeRepository.findByDepartmentIdAndAtivoTrueOrderByUserNomeAsc(gestorDept);
        } else {
            list = departmentId != null
                    ? employeeRepository.findByDepartmentIdAndAtivoTrueOrderByUserNomeAsc(departmentId)
                    : employeeRepository.findByAtivoTrueOrderByDepartmentNomeAscUserNomeAsc();
        }
        return list.stream().map(this::toResponse).toList();
    }

    @PostMapping
    public ResponseEntity<EmployeeResponse> create(@Valid @RequestBody CreateEmployeeRequest req) {
        String email = req.email().trim().toLowerCase();
        if (userRepository.existsByEmail(email)) {
            throw new BusinessRuleException("EMAIL_EXISTS", "Já existe usuário cadastrado com este e-mail.");
        }
        if (employeeRepository.existsByMatricula(req.matricula().trim())) {
            throw new BusinessRuleException("MATRICULA_EXISTS", "Já existe colaborador com esta matrícula.");
        }
        Department dept = departmentRepository.findById(req.departmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Departamento não encontrado."));

        User user = userRepository.save(new User(
                req.nome().trim(), email, passwordEncoder.encode(req.password()), req.role(), true
        ));
        Employee emp = employeeRepository.save(new Employee(
                null, user, dept, req.matricula().trim(), req.cargo().trim(), req.dataAdmissao(), true
        ));

        if (req.shiftTemplateId() != null) {
            ShiftTemplate tpl = shiftTemplateRepository.findById(req.shiftTemplateId())
                    .orElseThrow(() -> new ResourceNotFoundException("Modelo de escala não encontrado."));
            LocalDate start = req.inicioEscala() != null ? req.inicioEscala() : req.dataAdmissao();
            assignmentRepository.save(new EmployeeShiftAssignment(null, emp, tpl, start, null, true));
        }

        auditService.record("Employee", emp.getId(), "CREATE", null,
                emp.getMatricula() + " - " + user.getEmail() + " (" + dept.getNome() + ")");
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(emp));
    }

    @PutMapping("/{id}")
    public EmployeeResponse update(@PathVariable Long id, @Valid @RequestBody UpdateEmployeeRequest req) {
        Employee emp = employeeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Colaborador não encontrado."));
        Department dept = departmentRepository.findById(req.departmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Departamento não encontrado."));

        String oldVal = emp.getUser().getNome() + " | " + emp.getDepartment().getNome() + " | " + emp.getCargo();
        emp.getUser().setNome(req.nome().trim());
        emp.setDepartment(dept);
        emp.setCargo(req.cargo().trim());
        if (req.ativo() != null) {
            emp.setAtivo(req.ativo());
            emp.getUser().setAtivo(req.ativo());
        }
        userRepository.save(emp.getUser());
        Employee saved = employeeRepository.save(emp);

        auditService.record("Employee", saved.getId(), "UPDATE", oldVal,
                saved.getUser().getNome() + " | " + saved.getDepartment().getNome() + " | " + saved.getCargo());
        return toResponse(saved);
    }

    @PostMapping("/{id}/assign-template")
    public ResponseEntity<EmployeeResponse> assignTemplate(
            @PathVariable Long id,
            @Valid @RequestBody AssignTemplateRequest req) {
        Employee emp = employeeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Colaborador não encontrado."));
        ShiftTemplate tpl = shiftTemplateRepository.findById(req.shiftTemplateId())
                .orElseThrow(() -> new ResourceNotFoundException("Modelo de escala não encontrado."));

        List<EmployeeShiftAssignment> current = assignmentRepository
                .findByEmployeeIdAndAtivoTrueOrderByDataInicioDesc(id);
        for (EmployeeShiftAssignment a : current) {
            a.setAtivo(false);
        }
        assignmentRepository.saveAll(current);

        assignmentRepository.save(new EmployeeShiftAssignment(null, emp, tpl, req.dataInicio(), req.dataFim(), true));
        auditService.record("EmployeeShiftAssignment", emp.getId(), "ASSIGN",
                current.isEmpty() ? null : current.get(0).getShiftTemplate().getNome(),
                tpl.getNome() + " desde " + req.dataInicio());
        return ResponseEntity.ok(toResponse(emp));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Employee emp = employeeRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Colaborador não encontrado."));
        emp.setAtivo(false);
        emp.getUser().setAtivo(false);
        userRepository.save(emp.getUser());
        employeeRepository.save(emp);
        auditService.record("Employee", id, "DELETE", "ativo=true", "ativo=false");
        return ResponseEntity.noContent().build();
    }

    private EmployeeResponse toResponse(Employee e) {
        List<EmployeeShiftAssignment> assignments = assignmentRepository
                .findByEmployeeIdAndAtivoTrueOrderByDataInicioDesc(e.getId());
        Long tplId = assignments.isEmpty() ? null : assignments.get(0).getShiftTemplate().getId();
        String tplName = assignments.isEmpty() ? null : assignments.get(0).getShiftTemplate().getNome();

        return new EmployeeResponse(
                e.getId(), e.getUser().getId(), e.getUser().getNome(), e.getUser().getEmail(),
                e.getUser().getRole().name(), e.getDepartment().getId(), e.getDepartment().getNome(),
                e.getMatricula(), e.getCargo(), e.getDataAdmissao(), e.getAtivo(), tplId, tplName
        );
    }
}
