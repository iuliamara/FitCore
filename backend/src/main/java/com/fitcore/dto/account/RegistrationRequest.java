package com.fitcore.dto.account;

import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;
import java.util.Locale;

@Getter @Setter
public class RegistrationRequest extends StrictRequest {
    @NotBlank @Size(max = 255) private String nume;
    @NotBlank @Email @Size(max = 255) private String email;
    @ValidPassword private String password;
    public void setEmail(String email) { this.email = email == null ? null : email.strip().toLowerCase(Locale.ROOT); }
}
