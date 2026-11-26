package com.fitcore.model;

import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "tipuri_abonament")
@Data
public class TipAbonament {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    private Long id;
    
    private String denumire;
    private Double pret;
    private Integer durataZile;
    private String beneficii;
    
    @Column(name = "este_activ", columnDefinition = "INTEGER DEFAULT 1")
    @Convert(converter = BooleanToIntegerConverter.class)
    private Boolean esteActiv;

    public void setEsteActiv(Boolean esteActiv) {
        this.esteActiv = esteActiv;
    }
}
