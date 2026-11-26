package com.fitcore.model;

import jakarta.persistence.*;
import lombok.Data;

@Entity
@Table(name = "users")
@Inheritance(strategy = InheritanceType.JOINED) 
@Data
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(columnDefinition = "INTEGER")
    private Long id;
    
    private String nume;
    private String email;
    private String parola;
    private String rol; // 'CLIENT', 'ANTRENOR', 'ADMIN'
}
