package com.fitcore.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Entity
@Table(name = "antrenori")
@Data
@EqualsAndHashCode(callSuper = true)
public class Antrenor extends User {
    private String specializare;
}