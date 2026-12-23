package com.seatbooking.controller;

import com.seatbooking.dto.SeatResponse;
import com.seatbooking.repository.ShowRepository;
import com.seatbooking.repository.ShowSeatRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1/shows")
public class ShowSeatController {

    private final ShowRepository showRepository;
    private final ShowSeatRepository showSeatRepository;

    public ShowSeatController(ShowRepository showRepository, ShowSeatRepository showSeatRepository) {
        this.showRepository = showRepository;
        this.showSeatRepository = showSeatRepository;
    }

    @GetMapping("/{showId}/seats")
    public List<SeatResponse> getSeats(@PathVariable Long showId) {
        if (!showRepository.existsById(showId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Show not found");
        }

        return showSeatRepository.findByShowIdOrderBySeatCodeAsc(showId).stream()
                .map(seat -> new SeatResponse(
                        seat.getId(),
                        seat.getSeatCode(),
                        seat.getPriceCents(),
                        seat.getStatus()))
                .toList();
    }
}
