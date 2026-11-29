package com.fitcore.dto;

import java.util.List;
import com.fitcore.dto.business.BusinessRequest;
import com.fitcore.dto.business.StrictScalars;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

public class PlanAntrenamentRequest extends BusinessRequest {
    @NotNull @Positive @JsonDeserialize(using = StrictScalars.Id.class)
    private Long clientId;
    @NotBlank @Size(max = 255) @JsonDeserialize(using = StrictScalars.Text.class)
    private String tipPlan;
    @NotEmpty @Valid
    private List<@NotNull ExercitiuRequest> exercitii;

    public Long getClientId() {
        return clientId;
    }

    public void setClientId(Long clientId) {
        this.clientId = clientId;
    }

    public String getTipPlan() {
        return tipPlan;
    }

    public void setTipPlan(String tipPlan) {
        this.tipPlan = tipPlan;
    }

    public List<ExercitiuRequest> getExercitii() {
        return exercitii;
    }

    public void setExercitii(List<ExercitiuRequest> exercitii) {
        this.exercitii = exercitii;
    }
}
