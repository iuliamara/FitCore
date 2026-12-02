package com.fitcore.model;

import jakarta.persistence.*;
import java.util.HashSet;
import java.util.Set;
import lombok.Data;

@Entity @Table(name = "tipuri_abonament") @Data
public class TipAbonament {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(columnDefinition = "INTEGER")
    private Long id;
    private String denumire;
    @Column(columnDefinition = "INTEGER") private Long pretBani;
    private String moneda = "RON";
    private Integer durataZile;
    private String beneficii;
    @Convert(converter = BooleanToIntegerConverter.class) private Boolean esteActiv = true;
    @Convert(converter = BooleanToIntegerConverter.class) private Boolean termeniConfirmati = true;
    @Column(columnDefinition = "INTEGER") private Long creatLa;
    @Column(columnDefinition = "INTEGER") private Long modificatLa;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "offer_entitlements", joinColumns = @JoinColumn(name = "offer_id"))
    @Column(name = "code") @Enumerated(EnumType.STRING)
    private Set<Entitlement> entitlements = new HashSet<>();
    public boolean disponibil() {
        return Boolean.TRUE.equals(esteActiv) && Boolean.TRUE.equals(termeniConfirmati)
                && pretBani != null && pretBani > 0 && !entitlements.isEmpty();
    }
}
