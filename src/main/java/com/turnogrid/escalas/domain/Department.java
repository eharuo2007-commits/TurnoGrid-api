package com.turnogrid.escalas.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "departments")
public class Department {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String nome;

    @Column(name = "minimo_por_turno", nullable = false)
    private Integer minimoPorTurno = 1;

    @Column(name = "opera_em_feriado", nullable = false)
    private Boolean operaEmFeriado = false;

    @Column(nullable = false)
    private Boolean ativo = true;

    public Department() {}

    public Department(Long id, String nome, Integer minimoPorTurno, Boolean operaEmFeriado, Boolean ativo) {
        this.id = id;
        this.nome = nome;
        this.minimoPorTurno = minimoPorTurno;
        this.operaEmFeriado = operaEmFeriado;
        this.ativo = ativo != null ? ativo : true;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getNome() { return nome; }
    public void setNome(String nome) { this.nome = nome; }
    public Integer getMinimoPorTurno() { return minimoPorTurno; }
    public void setMinimoPorTurno(Integer minimoPorTurno) { this.minimoPorTurno = minimoPorTurno; }
    public Boolean getOperaEmFeriado() { return operaEmFeriado; }
    public void setOperaEmFeriado(Boolean operaEmFeriado) { this.operaEmFeriado = operaEmFeriado; }
    public Boolean getAtivo() { return ativo; }
    public void setAtivo(Boolean ativo) { this.ativo = ativo; }
}
