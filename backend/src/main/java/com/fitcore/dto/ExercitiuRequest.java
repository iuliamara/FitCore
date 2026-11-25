package com.fitcore.dto;

public class ExercitiuRequest {
    private String nume;
    private Integer serii;
    private Integer repetari;

    public String getNume() {
        return nume;
    }

    public void setNume(String nume) {
        this.nume = nume;
    }

    public Integer getSerii() {
        return serii;
    }

    public void setSerii(Integer serii) {
        this.serii = serii;
    }

    public Integer getRepetari() {
        return repetari;
    }

    public void setRepetari(Integer repetari) {
        this.repetari = repetari;
    }
}
