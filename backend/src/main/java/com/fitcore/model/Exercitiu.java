package com.fitcore.model;

import jakarta.persistence.*;
import lombok.Data;

@Entity
@EntityListeners(com.fitcore.membership.TrainingPlanObserver.class)
@Data
public class Exercitiu {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    private Long id;
    private String nume;
    private Integer serii;
    private Integer repetari;
    
    @ManyToOne
    private PlanAntrenament plan;
}
