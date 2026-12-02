package com.fitcore.dto.business;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fitcore.model.Entitlement;
import jakarta.validation.constraints.*;
import java.util.Set;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class OfferRequest extends BusinessRequest {
    @NotBlank @Size(max=255) @JsonDeserialize(using=StrictScalars.Text.class) private String denumire;
    @NotNull @Min(1) @Max(999999999999L) @JsonDeserialize(using=StrictScalars.Id.class) private Long pretBani;
    @NotBlank @Pattern(regexp="RON") @JsonDeserialize(using=StrictScalars.Text.class) private String moneda;
    @NotNull @Positive @JsonDeserialize(using=StrictScalars.Count.class) private Integer durataZile;
    @Size(max=255) @JsonDeserialize(using=StrictScalars.Text.class) private String beneficii;
    @NotEmpty private Set<@NotNull Entitlement> entitlements;
}
