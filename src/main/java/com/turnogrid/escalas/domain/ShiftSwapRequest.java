package com.turnogrid.escalas.domain;

import com.turnogrid.escalas.domain.enums.SwapStatus;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "shift_swap_requests")
public class ShiftSwapRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "shift_origem_id", nullable = false)
    private ScheduledShift shiftOrigem;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "shift_destino_id", nullable = false)
    private ScheduledShift shiftDestino;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SwapStatus status = SwapStatus.PENDENTE;

    @Column(nullable = false, length = 500)
    private String motivo;

    @Column(name = "aprovado_por", length = 160)
    private String aprovadoPor;

    @Column(name = "solicitado_em", nullable = false, updatable = false)
    private LocalDateTime solicitadoEm = LocalDateTime.now();

    @Column(name = "decidido_em")
    private LocalDateTime decididoEm;

    public ShiftSwapRequest() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public ScheduledShift getShiftOrigem() { return shiftOrigem; }
    public void setShiftOrigem(ScheduledShift shiftOrigem) { this.shiftOrigem = shiftOrigem; }
    public ScheduledShift getShiftDestino() { return shiftDestino; }
    public void setShiftDestino(ScheduledShift shiftDestino) { this.shiftDestino = shiftDestino; }
    public SwapStatus getStatus() { return status; }
    public void setStatus(SwapStatus status) { this.status = status; }
    public String getMotivo() { return motivo; }
    public void setMotivo(String motivo) { this.motivo = motivo; }
    public String getAprovadoPor() { return aprovadoPor; }
    public void setAprovadoPor(String aprovadoPor) { this.aprovadoPor = aprovadoPor; }
    public LocalDateTime getSolicitadoEm() { return solicitadoEm; }
    public void setSolicitadoEm(LocalDateTime solicitadoEm) { this.solicitadoEm = solicitadoEm; }
    public LocalDateTime getDecididoEm() { return decididoEm; }
    public void setDecididoEm(LocalDateTime decididoEm) { this.decididoEm = decididoEm; }
}
