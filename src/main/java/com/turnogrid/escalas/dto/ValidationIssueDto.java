package com.turnogrid.escalas.dto;

import java.time.LocalDate;
import java.util.List;

public record ValidationIssueDto(
        String severity, // ERROR or WARNING
        String code,
        String message,
        Long employeeId,
        LocalDate date
) {}
