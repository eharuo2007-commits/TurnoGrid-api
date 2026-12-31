package com.turnogrid.escalas.controller;

import com.turnogrid.escalas.domain.Holiday;
import com.turnogrid.escalas.domain.enums.HolidayScope;
import com.turnogrid.escalas.dto.HolidayImportResponse;
import com.turnogrid.escalas.exception.ResourceNotFoundException;
import com.turnogrid.escalas.repository.HolidayRepository;
import com.turnogrid.escalas.service.AuditService;
import com.turnogrid.escalas.service.HolidayImportService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/holidays")
public class HolidayController {

    private final HolidayRepository repository;
    private final AuditService auditService;
    private final HolidayImportService holidayImportService;

    public HolidayController(
            HolidayRepository repository,
            AuditService auditService,
            HolidayImportService holidayImportService) {
        this.repository = repository;
        this.auditService = auditService;
        this.holidayImportService = holidayImportService;
    }

    public record HolidayRequest(
            @NotNull LocalDate data,
            @NotBlank String descricao,
            @NotNull HolidayScope abrangencia
    ) {}

    @GetMapping
    public List<Holiday> list() {
        return repository.findAllByOrderByDataAsc();
    }

    @PostMapping
    public ResponseEntity<Holiday> create(@Valid @RequestBody HolidayRequest req) {
        Holiday h = repository.save(new Holiday(null, req.data(), req.descricao().trim(), req.abrangencia()));
        auditService.record("Holiday", h.getId(), "CREATE", null,
                h.getData() + " - " + h.getDescricao() + " (" + h.getAbrangencia() + ")");
        return ResponseEntity.status(HttpStatus.CREATED).body(h);
    }

    @PutMapping("/{id}")
    public Holiday update(@PathVariable Long id, @Valid @RequestBody HolidayRequest req) {
        Holiday h = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Feriado não encontrado: " + id));
        String oldVal = h.getData() + " - " + h.getDescricao() + " (" + h.getAbrangencia() + ")";
        h.setData(req.data());
        h.setDescricao(req.descricao().trim());
        h.setAbrangencia(req.abrangencia());
        Holiday saved = repository.save(h);
        auditService.record("Holiday", saved.getId(), "UPDATE", oldVal,
                saved.getData() + " - " + saved.getDescricao() + " (" + saved.getAbrangencia() + ")");
        return saved;
    }

    @PostMapping("/import")
    public ResponseEntity<HolidayImportResponse> importNational(@RequestParam int year) {
        return ResponseEntity.ok(holidayImportService.importNationalHolidays(year));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        Holiday h = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Feriado não encontrado: " + id));
        repository.delete(h);
        auditService.record("Holiday", id, "DELETE", h.getData() + " - " + h.getDescricao(), null);
        return ResponseEntity.noContent().build();
    }
}
