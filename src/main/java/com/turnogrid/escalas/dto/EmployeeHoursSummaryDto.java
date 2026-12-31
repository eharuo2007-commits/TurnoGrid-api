package com.turnogrid.escalas.dto;

public record EmployeeHoursSummaryDto(
        Long employeeId,
        String employeeName,
        String matricula,
        String departmentName,
        double plannedHours,
        long workedDays,
        long offDays,
        long absenceDays
) {}
