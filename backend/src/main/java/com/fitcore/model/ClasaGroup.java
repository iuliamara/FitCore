package com.fitcore.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDateTime;

@Entity
@Table(name = "clase_grup")
@Data
public class ClasaGroup {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    private Long id;
    
    private String tip; // ex: Yoga, Cycling
    private LocalDateTime dataOra;
    private Integer capacitateMaxima;
    private Integer locuriDisponibile;

    @Column(name = "trainer_id", columnDefinition = "INTEGER")
    private Long trainerId;
}
