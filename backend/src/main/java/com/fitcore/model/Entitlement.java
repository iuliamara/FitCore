package com.fitcore.model;
public enum Entitlement {
    GYM_ACCESS, GROUP_CLASS_BOOKING, PERSONAL_TRAINER_REQUEST, PERSONALIZED_TRAINING_PROGRAM;
    @com.fasterxml.jackson.annotation.JsonCreator
    public static Entitlement parse(com.fasterxml.jackson.databind.JsonNode value) {
        if (!value.isTextual()) throw new IllegalArgumentException("Invalid entitlement");
        return valueOf(value.textValue());
    }
}
