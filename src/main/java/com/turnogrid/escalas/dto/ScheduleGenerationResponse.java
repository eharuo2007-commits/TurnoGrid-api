package com.turnogrid.escalas.dto;

import java.util.List;

public record ScheduleGenerationResponse(
        Long departmentId,
        String departmentName,
        int year,
        int month,
        int generatedShifts,
        int preservedExceptions,
        List<ValidationIssueDto> issues,
        List<CoverageGapDto> coverageGaps
) {}
