package com.fitcore.model;

import jakarta.persistence.*;
import lombok.Data;
import java.time.LocalDate;
import java.util.List;

@Entity
@EntityListeners(com.fitcore.membership.TrainingPlanObserver.class)
@Data
public class PlanAntrenament {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    private Long id;

    @ManyToOne
    private Client client;

    @ManyToOne
    private Antrenor antrenor;

    private LocalDate dataCreare;
    private String status;
    private String tipPlan;

    @OneToMany(mappedBy = "plan", cascade = CascadeType.ALL)
    private List<Exercitiu> exercitii;
}
