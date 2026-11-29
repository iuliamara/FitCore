package com.fitcore.dto;
import com.fitcore.dto.business.BusinessRequest;
import com.fitcore.dto.business.StrictScalars;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;

public class ExercitiuRequest extends BusinessRequest {
    @NotBlank @Size(max = 255) @JsonDeserialize(using = StrictScalars.Text.class)
    private String nume;
    @NotNull @Positive @JsonDeserialize(using = StrictScalars.Count.class)
    private Integer serii;
    @NotNull @Positive @JsonDeserialize(using = StrictScalars.Count.class)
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
