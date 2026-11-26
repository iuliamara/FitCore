package com.fitcore.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDate;

@Entity
@Table(name = "abonamente_clienti")
@Data
public class AbonamentClient {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    private Long id;

    @ManyToOne
    @JoinColumn(name = "client_id")
    private Client client;

    @ManyToOne
    @JoinColumn(name = "tip_id")
    private TipAbonament tip;

    private LocalDate dataActivare;
    private LocalDate dataExpirare;
    @Convert(converter = BooleanToIntegerConverter.class)
    private Boolean esteActiv;
}
