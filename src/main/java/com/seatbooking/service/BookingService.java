package com.seatbooking.service;

import com.seatbooking.domain.Booking;
import com.seatbooking.domain.SeatStatus;
import com.seatbooking.domain.ShowSeat;
import com.seatbooking.dto.BookingResponse;
import com.seatbooking.dto.CreateBookingRequest;
import com.seatbooking.repository.BookingRepository;
import com.seatbooking.repository.ShowSeatRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@Service
public class BookingService {

    private final ShowSeatRepository showSeatRepository;
    private final BookingRepository bookingRepository;

    public BookingService(ShowSeatRepository showSeatRepository, BookingRepository bookingRepository) {
        this.showSeatRepository = showSeatRepository;
        this.bookingRepository = bookingRepository;
    }

    @Transactional
    public BookingResponse bookWithoutLock(CreateBookingRequest req, String idempotencyKey) {
        ShowSeat seat = showSeatRepository.findByIdAndShowId(req.seatId(), req.showId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Seat not found"));

        if (seat.getStatus() != SeatStatus.AVAILABLE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Seat already booked");
        }

        try {
            Thread.sleep(30);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }

        showSeatRepository.markBookedWithoutVersionCheck(seat.getId(), SeatStatus.BOOKED);

        Booking booking = bookingRepository.save(new Booking(
                req.showId(),
                req.seatId(),
                req.userId(),
                idempotencyKey,
                seat.getPriceCents(),
                Instant.now()
        ));

        return new BookingResponse(
                booking.getId(),
                booking.getShowId(),
                booking.getSeatId(),
                booking.getUserId(),
                booking.getAmountCents(),
                booking.getCreatedAt()
        );
    }
}
