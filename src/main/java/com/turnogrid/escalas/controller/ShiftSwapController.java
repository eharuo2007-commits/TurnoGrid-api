package com.turnogrid.escalas.controller;

import com.turnogrid.escalas.domain.Employee;
import com.turnogrid.escalas.domain.ScheduledShift;
import com.turnogrid.escalas.domain.ShiftSwapRequest;
import com.turnogrid.escalas.domain.User;
import com.turnogrid.escalas.domain.enums.UserRole;
import com.turnogrid.escalas.exception.ResourceNotFoundException;
import com.turnogrid.escalas.repository.EmployeeRepository;
import com.turnogrid.escalas.repository.ScheduledShiftRepository;
import com.turnogrid.escalas.repository.ShiftSwapRequestRepository;
import com.turnogrid.escalas.repository.UserRepository;
import com.turnogrid.escalas.service.ShiftSwapService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/swaps")
public class ShiftSwapController {

    private final ShiftSwapService swapService;
    private final ShiftSwapRequestRepository swapRepository;
    private final ScheduledShiftRepository shiftRepository;
    private final UserRepository userRepository;
    private final EmployeeRepository employeeRepository;

    public ShiftSwapController(
            ShiftSwapService swapService,
            ShiftSwapRequestRepository swapRepository,
            ScheduledShiftRepository shiftRepository,
            UserRepository userRepository,
            EmployeeRepository employeeRepository) {
        this.swapService = swapService;
        this.swapRepository = swapRepository;
        this.shiftRepository = shiftRepository;
        this.userRepository = userRepository;
        this.employeeRepository = employeeRepository;
    }

    public record SwapCreateRequest(
            @NotNull Long shiftOrigemId,
            @NotNull Long shiftDestinoId,
            @NotBlank String motivo
    ) {}

    public record SwapResponse(
            Long id,
            Long shiftOrigemId,
            String colaboradorOrigem,
            LocalDate dataOrigem,
            String horarioOrigem,
            Long shiftDestinoId,
            String colaboradorDestino,
            LocalDate dataDestino,
            String horarioDestino,
            String departmentName,
            String status,
            String motivo,
            String aprovadoPor,
            LocalDateTime solicitadoEm,
            LocalDateTime decididoEm
    ) {}

    @GetMapping
    public List<SwapResponse> list(Authentication auth) {
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        List<ShiftSwapRequest> all = swapRepository.findAllByOrderBySolicitadoEmDesc();

        if (user.getRole() == UserRole.COLABORADOR) {
            all = all.stream()
                    .filter(r -> r.getShiftOrigem().getEmployee().getUser().getEmail().equals(user.getEmail())
                            || r.getShiftDestino().getEmployee().getUser().getEmail().equals(user.getEmail()))
                    .toList();
        } else if (user.getRole() == UserRole.GESTOR) {
            Employee gestor = employeeRepository.findByUserEmail(user.getEmail()).orElse(null);
            Long deptId = gestor != null ? gestor.getDepartment().getId() : -1L;
            all = all.stream()
                    .filter(r -> r.getShiftOrigem().getDepartment().getId().equals(deptId))
                    .toList();
        }
        return all.stream().map(this::toResponse).toList();
    }

    @PostMapping
    public ResponseEntity<SwapResponse> request(@Valid @RequestBody SwapCreateRequest req, Authentication auth) {
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        if (user.getRole() != UserRole.ADMIN) {
            ScheduledShift origem = shiftRepository.findById(req.shiftOrigemId())
                    .orElseThrow(() -> new ResourceNotFoundException("Turno de origem não encontrado: " + req.shiftOrigemId()));
            if (user.getRole() == UserRole.COLABORADOR
                    && !origem.getEmployee().getUser().getEmail().equals(user.getEmail())) {
                throw new AccessDeniedException("Colaborador só pode solicitar troca a partir de um turno próprio.");
            }
            if (user.getRole() == UserRole.GESTOR) {
                Employee gestor = employeeRepository.findByUserEmail(user.getEmail()).orElse(null);
                if (gestor == null || !gestor.getDepartment().getId().equals(origem.getDepartment().getId())) {
                    throw new AccessDeniedException("Gestor só pode solicitar trocas dentro do próprio departamento.");
                }
            }
        }
        ShiftSwapRequest saved = swapService.requestSwap(req.shiftOrigemId(), req.shiftDestinoId(), req.motivo());
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(saved));
    }

    @PostMapping("/{id}/approve")
    public SwapResponse approve(@PathVariable Long id, Authentication auth) {
        enforceApproverAccess(id, auth);
        return toResponse(swapService.approve(id, auth.getName()));
    }

    @PostMapping("/{id}/reject")
    public SwapResponse reject(@PathVariable Long id, Authentication auth) {
        enforceApproverAccess(id, auth);
        return toResponse(swapService.reject(id, auth.getName()));
    }

    private void enforceApproverAccess(Long swapId, Authentication auth) {
        User user = userRepository.findByEmail(auth.getName()).orElseThrow();
        if (user.getRole() == UserRole.ADMIN) return;
        if (user.getRole() == UserRole.GESTOR) {
            ShiftSwapRequest req = swapRepository.findById(swapId)
                    .orElseThrow(() -> new ResourceNotFoundException("Solicitação não encontrada."));
            Employee gestor = employeeRepository.findByUserEmail(user.getEmail()).orElse(null);
            if (gestor != null && gestor.getDepartment().getId().equals(req.getShiftOrigem().getDepartment().getId())) {
                return;
            }
        }
        throw new AccessDeniedException("Apenas ADMIN ou GESTOR do departamento pode aprovar/recusar trocas.");
    }

    private SwapResponse toResponse(ShiftSwapRequest r) {
        var o = r.getShiftOrigem();
        var d = r.getShiftDestino();
        return new SwapResponse(
                r.getId(),
                o.getId(), o.getEmployee().getUser().getNome(), o.getData(),
                o.getHoraInicio() + "–" + o.getHoraFim(),
                d.getId(), d.getEmployee().getUser().getNome(), d.getData(),
                d.getHoraInicio() + "–" + d.getHoraFim(),
                o.getDepartment().getNome(),
                r.getStatus().name(), r.getMotivo(), r.getAprovadoPor(),
                r.getSolicitadoEm(), r.getDecididoEm()
        );
    }
}
