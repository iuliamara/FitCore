package com.fitcore.dto.business;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class ClassRequest extends BusinessRequest {
    @NotBlank @Size(max = 255) @JsonDeserialize(using = StrictScalars.Text.class) private String tip;
    @NotNull @JsonDeserialize(using = StrictScalars.Time.class) private LocalDateTime dataOra;
    @NotNull @Positive @JsonDeserialize(using = StrictScalars.Count.class) private Integer capacitateMaxima;
}
