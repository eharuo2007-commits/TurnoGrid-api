package com.turnogrid.escalas.domain;

import com.turnogrid.escalas.domain.enums.ShiftStatus;
import jakarta.persistence.*;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "scheduled_shifts")
public class ScheduledShift {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private Employee employee;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @Column(nullable = false)
    private LocalDate data;

    @Column(name = "hora_inicio", nullable = false)
    private LocalTime horaInicio;

    @Column(name = "hora_fim", nullable = false)
    private LocalTime horaFim;

    @Column(nullable = false)
    private Boolean noturno = false;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ShiftStatus status;

    @Column(nullable = false, length = 40)
    private String origem;

    @Column(length = 255)
    private String observacao;

    public ScheduledShift() {}

    public ScheduledShift(Long id, Employee employee, Department department, LocalDate data,
                          LocalTime horaInicio, LocalTime horaFim, Boolean noturno,
                          ShiftStatus status, String origem, String observacao) {
        this.id = id;
        this.employee = employee;
        this.department = department;
        this.data = data;
        this.horaInicio = horaInicio;
        this.horaFim = horaFim;
        this.noturno = noturno != null ? noturno : false;
        this.status = status;
        this.origem = origem;
        this.observacao = observacao;
    }

    public LocalDateTime getStartDateTime() {
        return LocalDateTime.of(data, horaInicio);
    }

    public LocalDateTime getEndDateTime() {
        LocalDate endDate = horaFim.isAfter(horaInicio) ? data : data.plusDays(1);
        return LocalDateTime.of(endDate, horaFim);
    }

    public double getDurationHours() {
        if (status != ShiftStatus.PREVISTO) {
            return 0.0;
        }
        return Duration.between(getStartDateTime(), getEndDateTime()).toMinutes() / 60.0;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Employee getEmployee() { return employee; }
    public void setEmployee(Employee employee) { this.employee = employee; }
    public Department getDepartment() { return department; }
    public void setDepartment(Department department) { this.department = department; }
    public LocalDate getData() { return data; }
    public void setData(LocalDate data) { this.data = data; }
    public LocalTime getHoraInicio() { return horaInicio; }
    public void setHoraInicio(LocalTime horaInicio) { this.horaInicio = horaInicio; }
    public LocalTime getHoraFim() { return horaFim; }
    public void setHoraFim(LocalTime horaFim) { this.horaFim = horaFim; }
    public Boolean getNoturno() { return noturno; }
    public void setNoturno(Boolean noturno) { this.noturno = noturno; }
    public ShiftStatus getStatus() { return status; }
    public void setStatus(ShiftStatus status) { this.status = status; }
    public String getOrigem() { return origem; }
    public void setOrigem(String origem) { this.origem = origem; }
    public String getObservacao() { return observacao; }
    public void setObservacao(String observacao) { this.observacao = observacao; }
}
