package com.turnogrid.escalas.domain;

import com.turnogrid.escalas.domain.enums.HolidayScope;
import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "holidays")
public class Holiday {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private LocalDate data;

    @Column(nullable = false, length = 150)
    private String descricao;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private HolidayScope abrangencia;

    public Holiday() {}

    public Holiday(Long id, LocalDate data, String descricao, HolidayScope abrangencia) {
        this.id = id;
        this.data = data;
        this.descricao = descricao;
        this.abrangencia = abrangencia;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public LocalDate getData() { return data; }
    public void setData(LocalDate data) { this.data = data; }
    public String getDescricao() { return descricao; }
    public void setDescricao(String descricao) { this.descricao = descricao; }
    public HolidayScope getAbrangencia() { return abrangencia; }
    public void setAbrangencia(HolidayScope abrangencia) { this.abrangencia = abrangencia; }
}
