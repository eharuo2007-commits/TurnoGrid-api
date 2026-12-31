package com.turnogrid.escalas.dto;

import java.time.LocalDate;

public record CoverageGapDto(
        LocalDate date,
        Long departmentId,
        String departmentName,
        long scheduledCount,
        int minimumRequired,
        String message
) {}
