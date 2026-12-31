package com.turnogrid.escalas.controller;

import com.turnogrid.escalas.domain.ShiftTemplate;
import com.turnogrid.escalas.domain.enums.ShiftTemplateType;
import com.turnogrid.escalas.exception.ResourceNotFoundException;
import com.turnogrid.escalas.repository.ShiftTemplateRepository;
import com.turnogrid.escalas.service.AuditService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalTime;
import java.util.List;

@RestController
@RequestMapping("/api/shift-templates")
public class ShiftTemplateController {

    private final ShiftTemplateRepository repository;
    private final AuditService auditService;

    public ShiftTemplateController(ShiftTemplateRepository repository, AuditService auditService) {
        this.repository = repository;
        this.auditService = auditService;
    }

    public record ShiftTemplateRequest(
            @NotBlank String nome,
            @NotNull ShiftTemplateType tipo,
            @NotNull @Min(1) Integer diasTrabalho,
            @NotNull @Min(1) Integer diasFolga,
            @NotNull LocalTime horaEntrada,
            @NotNull LocalTime horaSaida,
            @NotNull @Min(0) Integer intervaloMinutos,
            @NotNull Boolean noturno,
            Integer folgaDiaSemana
    ) {}

    @GetMapping
    public List<ShiftTemplate> list() {
        return repository.findByAtivoTrueOrderByNomeAsc();
    }

    @PostMapping
    public ResponseEntity<ShiftTemplate> create(@Valid @RequestBody ShiftTemplateRequest req) {
        ShiftTemplate t = new ShiftTemplate(
                null, req.nome().trim(), req.tipo(), req.diasTrabalho(), req.diasFolga(),
                req.horaEntrada(), req.horaSaida(), req.intervaloMinutos(),
                req.noturno(), req.folgaDiaSemana(), true
        );
        ShiftTemplate saved = repository.save(t);
        auditService.record("ShiftTemplate", saved.getId(), "CREATE", null,
                saved.getNome() + " (" + saved.getTipo() + " " + saved.getDiasTrabalho() + "x" + saved.getDiasFolga() + ")");
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @PutMapping("/{id}")
    public ShiftTemplate update(@PathVariable Long id, @Valid @RequestBody ShiftTemplateRequest req) {
        ShiftTemplate t = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Modelo de escala não encontrado: " + id));
        String oldVal = t.getNome() + " (" + t.getHoraEntrada() + "-" + t.getHoraSaida() + ")";
        t.setNome(req.nome().trim());
        t.setTipo(req.tipo());
        t.setDiasTrabalho(req.diasTrabalho());
        t.setDiasFolga(req.diasFolga());
        t.setHoraEntrada(req.horaEntrada());
        t.setHoraSaida(req.horaSaida());
        t.setIntervaloMinutos(req.intervaloMinutos());
        t.setNoturno(req.noturno());
        t.setFolgaDiaSemana(req.folgaDiaSemana());
        ShiftTemplate saved = repository.save(t);
        auditService.record("ShiftTemplate", saved.getId(), "UPDATE", oldVal,
                saved.getNome() + " (" + saved.getHoraEntrada() + "-" + saved.getHoraSaida() + ")");
        return saved;
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        ShiftTemplate t = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Modelo de escala não encontrado: " + id));
        t.setAtivo(false);
        repository.save(t);
        auditService.record("ShiftTemplate", id, "DELETE", "ativo=true", "ativo=false");
        return ResponseEntity.noContent().build();
    }
}
