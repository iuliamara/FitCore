package com.fitcore.dto.account;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class ProfileRequest extends StrictRequest {
    @NotBlank @Size(max = 255) private String nume;
    @NotNull @DecimalMin(value = "0", inclusive = false) @DecimalMax("500") private Double greutate;
    @NotNull @DecimalMin(value = "0", inclusive = false) @DecimalMax("300") private Double inaltime;
    @NotBlank @Size(max = 255) private String obiectiv;
}
