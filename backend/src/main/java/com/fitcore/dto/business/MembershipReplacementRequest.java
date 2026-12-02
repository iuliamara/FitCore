package com.fitcore.dto.business;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.constraints.*;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class MembershipReplacementRequest extends MembershipTransitionRequest {
    @NotNull @Positive @JsonDeserialize(using=StrictScalars.Id.class) private Long tipId;
}
