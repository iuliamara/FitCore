package com.fitcore.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.ToString;
import lombok.EqualsAndHashCode;
import com.fasterxml.jackson.annotation.JsonIgnore;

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
    @JsonIgnore
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private String parola;
    @JsonIgnore
    private String passwordEncoding = "BCRYPT";
    @JsonIgnore
    private boolean passwordResetRequired;
    private String rol; // 'CLIENT', 'ANTRENOR', 'ADMIN'
}
