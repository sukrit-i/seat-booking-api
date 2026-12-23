package com.seatbooking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record CreateBookingRequest(
        @NotNull Long showId,
        @NotNull Long seatId,
        @NotBlank String userId
) {
}
