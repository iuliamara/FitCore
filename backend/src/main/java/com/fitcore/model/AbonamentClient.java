package com.fitcore.model;

import jakarta.persistence.*;
import java.util.HashSet;
import java.util.Set;
import lombok.Data;

@Entity @Table(name = "abonamente_clienti") @Data
public class AbonamentClient {
    public enum Stare { OPEN, ENDED, REPLACED }
    public enum Sursa { LEGACY, DEMO_SEED, LOCAL_SIMULATION, VERIFIED_BILLING }
    public enum Termeni { CAPTURED, LEGACY_ESTIMATE }
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(columnDefinition = "INTEGER")
    private Long id;
    @ManyToOne @JoinColumn(name = "client_id") private Client client;
    @ManyToOne @JoinColumn(name = "tip_id") private TipAbonament tip;
    @Column(columnDefinition = "INTEGER") private Long inceputLa;
    @Column(columnDefinition = "INTEGER") private Long expiraLa;
    @Column(columnDefinition = "INTEGER") private Long incheiatLa;
    @Column(columnDefinition = "INTEGER") private Long creatLa;
    @Enumerated(EnumType.STRING) private Stare stare;
    @Enumerated(EnumType.STRING) private Sursa sursa;
    @Enumerated(EnumType.STRING) private Termeni termeni;
    private String denumireSnapshot;
    private String beneficiiSnapshot;
    @Column(columnDefinition = "INTEGER") private Long pretBaniSnapshot;
    private String monedaSnapshot;
    private Integer durataZileSnapshot;
    @Column(columnDefinition = "INTEGER") private Long predecessorId;
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "membership_entitlements", joinColumns = @JoinColumn(name = "membership_id"))
    @Column(name = "code") @Enumerated(EnumType.STRING)
    private Set<Entitlement> entitlements = new HashSet<>();

    public static AbonamentClient capture(Client client, TipAbonament offer, long start, long end, long created, Sursa source) {
        var membership = new AbonamentClient();
        membership.client = client; membership.tip = offer;
        membership.inceputLa = start; membership.expiraLa = end; membership.creatLa = created;
        membership.stare = Stare.OPEN; membership.sursa = source; membership.termeni = Termeni.CAPTURED;
        membership.denumireSnapshot = offer.getDenumire(); membership.beneficiiSnapshot = offer.getBeneficii();
        membership.pretBaniSnapshot = offer.getPretBani(); membership.monedaSnapshot = offer.getMoneda();
        membership.durataZileSnapshot = offer.getDurataZile();
        membership.entitlements = new HashSet<>(offer.getEntitlements());
        return membership;
    }
}
