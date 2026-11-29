package com.fitcore.dto.business;

import com.fitcore.model.ClasaGroup;
import java.time.LocalDateTime;

public record ClassResponse(Long id, String tip, LocalDateTime dataOra, Integer capacitateMaxima,
        Integer locuriDisponibile, Long trainerId) {
    public static ClassResponse from(ClasaGroup trainingClass) {
        return new ClassResponse(trainingClass.getId(), trainingClass.getTip(), trainingClass.getDataOra(),
                trainingClass.getCapacitateMaxima(), trainingClass.getLocuriDisponibile(), trainingClass.getTrainerId());
    }
}
