package net.juststock.trading.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record RegisterStartReq(
        @NotBlank String fullName,
        @NotBlank
        @Pattern(regexp = "^\\+?[1-9]\\d{7,14}$", message = "Invalid phone number format")
        String phone
) {}
