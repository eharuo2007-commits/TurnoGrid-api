package com.turnogrid.escalas.domain;

import com.turnogrid.escalas.domain.enums.ShiftTemplateType;
import jakarta.persistence.*;
import java.time.LocalTime;

@Entity
@Table(name = "shift_templates")
public class ShiftTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String nome;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ShiftTemplateType tipo;

    @Column(name = "dias_trabalho", nullable = false)
    private Integer diasTrabalho;

    @Column(name = "dias_folga", nullable = false)
    private Integer diasFolga;

    @Column(name = "hora_entrada", nullable = false)
    private LocalTime horaEntrada;

    @Column(name = "hora_saida", nullable = false)
    private LocalTime horaSaida;

    @Column(name = "intervalo_minutos", nullable = false)
    private Integer intervaloMinutos = 60;

    @Column(nullable = false)
    private Boolean noturno = false;

    @Column(name = "folga_dia_semana")
    private Integer folgaDiaSemana; // 1 = Segunda .. 7 = Domingo (ISO)

    @Column(nullable = false)
    private Boolean ativo = true;

    public ShiftTemplate() {}

    public ShiftTemplate(Long id, String nome, ShiftTemplateType tipo, Integer diasTrabalho, Integer diasFolga,
                         LocalTime horaEntrada, LocalTime horaSaida, Integer intervaloMinutos, Boolean noturno,
                         Integer folgaDiaSemana, Boolean ativo) {
        this.id = id;
        this.nome = nome;
        this.tipo = tipo;
        this.diasTrabalho = diasTrabalho;
        this.diasFolga = diasFolga;
        this.horaEntrada = horaEntrada;
        this.horaSaida = horaSaida;
        this.intervaloMinutos = intervaloMinutos != null ? intervaloMinutos : 60;
        this.noturno = noturno != null ? noturno : false;
        this.folgaDiaSemana = folgaDiaSemana;
        this.ativo = ativo != null ? ativo : true;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public ShiftTemplateType getTipo() { return tipo; }
    public void setTipo(ShiftTemplateType tipo) { this.tipo = tipo; }
    public Integer getDiasTrabalho() { return diasTrabalho; }
    public void setDiasTrabalho(Integer diasTrabalho) { this.diasTrabalho = diasTrabalho; }
    public Integer getDiasFolga() { return diasFolga; }
    public void setDiasFolga(Integer diasFolga) { this.diasFolga = diasFolga; }
    public LocalTime getHoraEntrada() { return horaEntrada; }
    public void setHoraEntrada(LocalTime horaEntrada) { this.horaEntrada = horaEntrada; }
    public LocalTime getHoraSaida() { return horaSaida; }
    public void setHoraSaida(LocalTime horaSaida) { this.horaSaida = horaSaida; }
    public Integer getIntervaloMinutos() { return intervaloMinutos; }
    public void setIntervaloMinutos(Integer intervaloMinutos) { this.intervaloMinutos = intervaloMinutos; }
    public Boolean getNoturno() { return noturno; }
    public void setNoturno(Boolean noturno) { this.noturno = noturno; }
    public Integer getFolgaDiaSemana() { return folgaDiaSemana; }
    public void setFolgaDiaSemana(Integer folgaDiaSemana) { this.folgaDiaSemana = folgaDiaSemana; }
    public Boolean getAtivo() { return ativo; }
    public void setAtivo(Boolean ativo) { this.ativo = ativo; }
}
