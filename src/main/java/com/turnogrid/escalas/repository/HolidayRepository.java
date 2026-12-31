package com.turnogrid.escalas.repository;

import com.turnogrid.escalas.domain.Holiday;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;

public interface HolidayRepository extends JpaRepository<Holiday, Long> {
    List<Holiday> findByDataBetweenOrderByDataAsc(LocalDate start, LocalDate end);
    List<Holiday> findAllByOrderByDataAsc();
    boolean existsByData(LocalDate data);
}
