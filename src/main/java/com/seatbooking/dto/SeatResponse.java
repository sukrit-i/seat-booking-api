package com.seatbooking.dto;

import com.seatbooking.domain.SeatStatus;

public record SeatResponse(Long seatId, String seatCode, int priceCents, SeatStatus status) {
}
