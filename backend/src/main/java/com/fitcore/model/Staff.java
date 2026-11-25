package com.fitcore.model;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Entity
@Table(name = "staff")
@Data
@EqualsAndHashCode(callSuper = true) // Important pentru mostenire în Java
public class Staff extends User {
    private String nivelAcces; 
}