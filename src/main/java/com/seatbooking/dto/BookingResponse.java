package com.seatbooking.dto;

import java.time.Instant;

public record BookingResponse(
        Long bookingId,
        Long showId,
        Long seatId,
        String userId,
        int amountCents,
        Instant createdAt
) {
}
