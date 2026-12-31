package com.turnogrid.escalas.dto;

import java.util.List;

public record ScheduleMatrixResponse(
        int year,
        int month,
        Long departmentId,
        List<ScheduledShiftDto> shifts,
        List<CoverageGapDto> coverageGaps,
        List<ValidationIssueDto> restWarnings,
        List<EmployeeHoursSummaryDto> hoursSummary
) {}
