package com.turnogrid.escalas.service;

import com.turnogrid.escalas.domain.ScheduledShift;
import com.turnogrid.escalas.domain.ShiftSwapRequest;
import com.turnogrid.escalas.domain.Employee;
import com.turnogrid.escalas.domain.enums.SwapStatus;
import com.turnogrid.escalas.dto.ValidationIssueDto;
import com.turnogrid.escalas.exception.BusinessRuleException;
import com.turnogrid.escalas.exception.ResourceNotFoundException;
import com.turnogrid.escalas.repository.ScheduledShiftRepository;
import com.turnogrid.escalas.repository.ShiftSwapRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class ShiftSwapService {

    private final ShiftSwapRequestRepository swapRepository;
    private final ScheduledShiftRepository shiftRepository;
    private final ScheduleValidationService validationService;
    private final AuditService auditService;

    public ShiftSwapService(
            ShiftSwapRequestRepository swapRepository,
            ScheduledShiftRepository shiftRepository,
            ScheduleValidationService validationService,
            AuditService auditService) {
        this.swapRepository = swapRepository;
        this.shiftRepository = shiftRepository;
        this.validationService = validationService;
        this.auditService = auditService;
    }

    @Transactional
    public ShiftSwapRequest requestSwap(Long shiftOrigemId, Long shiftDestinoId, String motivo) {
        ScheduledShift origem = shiftRepository.findById(shiftOrigemId)
                .orElseThrow(() -> new ResourceNotFoundException("Turno de origem não encontrado: " + shiftOrigemId));
        ScheduledShift destino = shiftRepository.findById(shiftDestinoId)
                .orElseThrow(() -> new ResourceNotFoundException("Turno de destino não encontrado: " + shiftDestinoId));

        LocalDate minDate = origem.getData().isBefore(destino.getData()) ? origem.getData() : destino.getData();
        LocalDate maxDate = origem.getData().isAfter(destino.getData()) ? origem.getData() : destino.getData();

        List<ScheduledShift> origemEmpShifts = shiftRepository.findByEmployeeIdAndDataBetweenOrderByDataAscHoraInicioAsc(
                origem.getEmployee().getId(), minDate.minusDays(2), maxDate.plusDays(2));
        List<ScheduledShift> destinoEmpShifts = shiftRepository.findByEmployeeIdAndDataBetweenOrderByDataAscHoraInicioAsc(
                destino.getEmployee().getId(), minDate.minusDays(2), maxDate.plusDays(2));

        List<ValidationIssueDto> issues = validationService.validateSwap(origem, destino, origemEmpShifts, destinoEmpShifts);
        List<ValidationIssueDto> blocking = issues.stream()
                .filter(i -> "ERROR".equals(i.severity()) || "INTERJORNADA_MINIMA".equals(i.code()))
                .toList();
        if (!blocking.isEmpty()) {
            throw new BusinessRuleException("SWAP_RULE_VIOLATION", blocking.get(0).message());
        }

        ShiftSwapRequest request = new ShiftSwapRequest();
        request.setShiftOrigem(origem);
        request.setShiftDestino(destino);
        request.setStatus(SwapStatus.PENDENTE);
        request.setMotivo(motivo);
        request.setSolicitadoEm(LocalDateTime.now());
        ShiftSwapRequest saved = swapRepository.save(request);

        auditService.record(
                "ShiftSwapRequest", saved.getId(), "CREATE",
                null,
                "origem=" + origem.getId() + ", destino=" + destino.getId() + ", motivo=" + motivo
        );
        return saved;
    }

    @Transactional
    public ShiftSwapRequest approve(Long swapId, String approverEmail) {
        ShiftSwapRequest req = swapRepository.findById(swapId)
                .orElseThrow(() -> new ResourceNotFoundException("Solicitação de troca não encontrada: " + swapId));
        if (req.getStatus() != SwapStatus.PENDENTE) {
            throw new BusinessRuleException("SWAP_ALREADY_DECIDED", "Esta solicitação de troca já foi finalizada.");
        }

        ScheduledShift origem = req.getShiftOrigem();
        ScheduledShift destino = req.getShiftDestino();

        // Revalida antes de efetivar a troca
        LocalDate minDate = origem.getData().isBefore(destino.getData()) ? origem.getData() : destino.getData();
        LocalDate maxDate = origem.getData().isAfter(destino.getData()) ? origem.getData() : destino.getData();
        List<ScheduledShift> origemEmpShifts = shiftRepository.findByEmployeeIdAndDataBetweenOrderByDataAscHoraInicioAsc(
                origem.getEmployee().getId(), minDate.minusDays(2), maxDate.plusDays(2));
        List<ScheduledShift> destinoEmpShifts = shiftRepository.findByEmployeeIdAndDataBetweenOrderByDataAscHoraInicioAsc(
                destino.getEmployee().getId(), minDate.minusDays(2), maxDate.plusDays(2));

        List<ValidationIssueDto> issues = validationService.validateSwap(origem, destino, origemEmpShifts, destinoEmpShifts);
        List<ValidationIssueDto> blocking = issues.stream()
                .filter(i -> "ERROR".equals(i.severity()) || "INTERJORNADA_MINIMA".equals(i.code()))
                .toList();
        if (!blocking.isEmpty()) {
            throw new BusinessRuleException("SWAP_RULE_VIOLATION", blocking.get(0).message());
        }

        Employee empA = origem.getEmployee();
        Employee empB = destino.getEmployee();
        String oldSummary = "shift#" + origem.getId() + "=" + empA.getUser().getEmail()
                + ", shift#" + destino.getId() + "=" + empB.getUser().getEmail();

        origem.setEmployee(empB);
        origem.setOrigem("TROCA");
        destino.setEmployee(empA);
        destino.setOrigem("TROCA");
        shiftRepository.save(origem);
        shiftRepository.save(destino);

        req.setStatus(SwapStatus.APROVADA);
        req.setAprovadoPor(approverEmail);
        req.setDecididoEm(LocalDateTime.now());
        ShiftSwapRequest saved = swapRepository.save(req);

        auditService.record(
                "ShiftSwapRequest", saved.getId(), "APPROVE",
                approverEmail,
                oldSummary,
                "shift#" + origem.getId() + "=" + empB.getUser().getEmail()
                        + ", shift#" + destino.getId() + "=" + empA.getUser().getEmail()
        );
        return saved;
    }

    @Transactional
    public ShiftSwapRequest reject(Long swapId, String approverEmail) {
        ShiftSwapRequest req = swapRepository.findById(swapId)
                .orElseThrow(() -> new ResourceNotFoundException("Solicitação de troca não encontrada: " + swapId));
        if (req.getStatus() != SwapStatus.PENDENTE) {
            throw new BusinessRuleException("SWAP_ALREADY_DECIDED", "Esta solicitação de troca já foi finalizada.");
        }

        req.setStatus(SwapStatus.RECUSADA);
        req.setAprovadoPor(approverEmail);
        req.setDecididoEm(LocalDateTime.now());
        ShiftSwapRequest saved = swapRepository.save(req);

        auditService.record(
                "ShiftSwapRequest", saved.getId(), "REJECT",
                approverEmail, "status=PENDENTE", "status=RECUSADA"
        );
        return saved;
    }
}
