package com.turnogrid.escalas.controller;

import com.turnogrid.escalas.domain.Department;
import com.turnogrid.escalas.exception.ResourceNotFoundException;
import com.turnogrid.escalas.repository.DepartmentRepository;
import com.turnogrid.escalas.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/departments")
public class DepartmentController {

    private final DepartmentRepository departmentRepository;
    private final AuditService auditService;

    public DepartmentController(DepartmentRepository departmentRepository, AuditService auditService) {
        this.departmentRepository = departmentRepository;
        this.auditService = auditService;
    }

    public record DepartmentRequest(
            @NotBlank String nome,
            @NotNull @Min(0) Integer minimoPorTurno,
            @NotNull Boolean operaEmFeriado,
            Boolean ativo
    ) {}

    @GetMapping
    public List<Department> list() {
        return departmentRepository.findByAtivoTrueOrderByNomeAsc();
    }

    @PostMapping
    public ResponseEntity<Department> create(@Valid @RequestBody DepartmentRequest req) {
        Department d = new Department(null, req.nome().trim(), req.minimoPorTurno(), req.operaEmFeriado(),
                req.ativo() != null ? req.ativo() : true);
        Department saved = departmentRepository.save(d);
        auditService.record("Department", saved.getId(), "CREATE", null,
                saved.getNome() + " (min=" + saved.getMinimoPorTurno() + ", feriado=" + saved.getOperaEmFeriado() + ")");
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/{id}")
    public Department update(@PathVariable Long id, @Valid @RequestBody DepartmentRequest req) {
        Department d = departmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Departamento não encontrado: " + id));
        String oldVal = d.getNome() + " (min=" + d.getMinimoPorTurno() + ", feriado=" + d.getOperaEmFeriado() + ")";
        d.setNome(req.nome().trim());
        d.setMinimoPorTurno(req.minimoPorTurno());
        d.setOperaEmFeriado(req.operaEmFeriado());
        if (req.ativo() != null) d.setAtivo(req.ativo());
        Department saved = departmentRepository.save(d);
        auditService.record("Department", saved.getId(), "UPDATE", oldVal,
                saved.getNome() + " (min=" + saved.getMinimoPorTurno() + ", feriado=" + saved.getOperaEmFeriado() + ")");
        return saved;
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Department d = departmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Departamento não encontrado: " + id));
        d.setAtivo(false);
        departmentRepository.save(d);
        auditService.record("Department", id, "DELETE", "ativo=true", "ativo=false");
        return ResponseEntity.noContent().build();
    }
}
