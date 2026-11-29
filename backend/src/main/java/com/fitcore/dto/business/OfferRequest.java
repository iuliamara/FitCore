package com.fitcore.dto.business;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class OfferRequest extends BusinessRequest {
    @NotBlank @Size(max = 255) @JsonDeserialize(using = StrictScalars.Text.class) private String denumire;
    @NotNull @DecimalMin("0") @JsonDeserialize(using = StrictScalars.Amount.class) private Double pret;
    @NotNull @Positive @JsonDeserialize(using = StrictScalars.Count.class) private Integer durataZile;
    @Size(max = 255) @JsonDeserialize(using = StrictScalars.Text.class) private String beneficii;
}
