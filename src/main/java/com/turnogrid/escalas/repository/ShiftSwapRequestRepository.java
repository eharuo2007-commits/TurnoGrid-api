package com.turnogrid.escalas.repository;

import com.turnogrid.escalas.domain.ShiftSwapRequest;
import com.turnogrid.escalas.domain.enums.SwapStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ShiftSwapRequestRepository extends JpaRepository<ShiftSwapRequest, Long> {
    List<ShiftSwapRequest> findAllByOrderBySolicitadoEmDesc();
    List<ShiftSwapRequest> findByStatusOrderBySolicitadoEmDesc(SwapStatus status);
    long countByStatus(SwapStatus status);
}
