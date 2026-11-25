package com.fitcore.dto;

import java.util.List;

public class PlanAntrenamentRequest {
    private Long clientId;
    private Long trainerId;
    private String tipPlan;
    private List<ExercitiuRequest> exercitii;

    public Long getClientId() {
        return clientId;
    }

    public void setClientId(Long clientId) {
        this.clientId = clientId;
    }

    public Long getTrainerId() {
        return trainerId;
    }

    public void setTrainerId(Long trainerId) {
        this.trainerId = trainerId;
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
