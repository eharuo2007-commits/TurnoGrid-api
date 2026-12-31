package com.turnogrid.escalas.dto;

import com.turnogrid.escalas.domain.enums.ShiftStatus;
import java.time.LocalDate;
import java.time.LocalTime;

public record ScheduledShiftDto(
        Long id,
        Long employeeId,
        String employeeName,
        String matricula,
        Long departmentId,
        String departmentName,
        LocalDate data,
        LocalTime horaInicio,
        LocalTime horaFim,
        boolean noturno,
        ShiftStatus status,
        String origem,
        String observacao,
        double durationHours
) {}
