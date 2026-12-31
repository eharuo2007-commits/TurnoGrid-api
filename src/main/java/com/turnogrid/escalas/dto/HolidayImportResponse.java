package com.turnogrid.escalas.dto;

import com.turnogrid.escalas.domain.Holiday;

import java.util.List;

public record HolidayImportResponse(
        int year,
        String source,
        int importedCount,
        int skippedCount,
        List<Holiday> holidays
) {}
