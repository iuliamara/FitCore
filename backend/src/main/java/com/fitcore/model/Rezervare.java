package com.fitcore.model;

import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "rezervari")
@Data
public class Rezervare {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    private Long id;

    @ManyToOne
    @JoinColumn(name = "client_id")
    private Client client;

    @ManyToOne
    @JoinColumn(name = "clasa_id")
    private ClasaGroup clasa;

    private String status; // activ, arhivat
}
