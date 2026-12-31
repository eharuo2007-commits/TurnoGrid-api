package com.turnogrid.escalas.service;

import com.turnogrid.escalas.domain.ScheduledShift;
import com.turnogrid.escalas.dto.EmployeeHoursSummaryDto;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

@Service
public class CsvExportService {

    /**
     * Gera CSV em UTF-8 com BOM e separador ";" para abertura limpa no Excel PT-BR.
     */
    public byte[] exportScheduleCsv(List<ScheduledShift> shifts, List<EmployeeHoursSummaryDto> summary) {
        StringBuilder sb = new StringBuilder();
        // UTF-8 BOM
        sb.append('\uFEFF');
        sb.append("Departamento;Matricula;Colaborador;Data;Hora Inicio;Hora Fim;Noturno;Status;Horas Previstas;Origem;Observacao\n");

        for (ScheduledShift s : shifts) {
            sb.append(escape(s.getDepartment().getNome())).append(';')
              .append(escape(s.getEmployee().getMatricula())).append(';')
              .append(escape(s.getEmployee().getUser().getNome())).append(';')
              .append(s.getData()).append(';')
              .append(s.getHoraInicio()).append(';')
              .append(s.getHoraFim()).append(';')
              .append(Boolean.TRUE.equals(s.getNoturno()) ? "SIM" : "NAO").append(';')
              .append(s.getStatus().name()).append(';')
              .append(String.format(Locale.forLanguageTag("pt-BR"), "%.2f", s.getDurationHours())).append(';')
              .append(escape(s.getOrigem())).append(';')
              .append(escape(s.getObservacao() != null ? s.getObservacao() : ""))
              .append('\n');
        }

        sb.append("\nRESUMO DE CARGA HORARIA POR COLABORADOR\n");
        sb.append("Departamento;Matricula;Colaborador;Horas Planejadas;Dias Trabalhados;Folgas;Ausencias/Atestados/Ferias\n");
        for (EmployeeHoursSummaryDto row : summary) {
            sb.append(escape(row.departmentName())).append(';')
              .append(escape(row.matricula())).append(';')
              .append(escape(row.employeeName())).append(';')
              .append(String.format(Locale.forLanguageTag("pt-BR"), "%.2f", row.plannedHours())).append(';')
              .append(row.workedDays()).append(';')
              .append(row.offDays()).append(';')
              .append(row.absenceDays())
              .append('\n');
        }

        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String escape(String value) {
        if (value == null) return "";
        if (value.contains(";") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
