package com.turnogrid.escalas.dto;

import java.util.List;

public record DashboardKpiDto(
        int year,
        int month,
        Long departmentId,
        double totalPlannedHours,
        long uncoveredDays,
        long pendingSwaps,
        long absenteeismCount,
        long activeEmployees,
        List<CoverageGapDto> coverageGaps
) {}
