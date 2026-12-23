package com.seatbooking.service;

import com.seatbooking.domain.Booking;
import com.seatbooking.domain.SeatStatus;
import com.seatbooking.domain.ShowSeat;
import com.seatbooking.dto.BookingResponse;
import com.seatbooking.dto.CreateBookingRequest;
import com.seatbooking.exception.ResourceNotFoundException;
import com.seatbooking.exception.SeatAlreadyBookedException;
import com.seatbooking.repository.BookingRepository;
import com.seatbooking.repository.ShowSeatRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    public BookingResponse bookWithPessimisticLock(CreateBookingRequest req, String idempotencyKey) {
        ShowSeat seat = showSeatRepository.findByIdAndShowIdForUpdate(req.seatId(), req.showId())
                .orElseThrow(() -> new ResourceNotFoundException("Seat not found"));

        if (seat.getStatus() != SeatStatus.AVAILABLE) {
            throw new SeatAlreadyBookedException("Seat already booked");
        }

        return bookSeat(seat, req, idempotencyKey);
    }

    @Transactional
    public BookingResponse bookWithOptimisticLock(CreateBookingRequest req, String idempotencyKey) {
        ShowSeat seat = showSeatRepository.findByIdAndShowId(req.seatId(), req.showId())
                .orElseThrow(() -> new ResourceNotFoundException("Seat not found"));

        if (seat.getStatus() != SeatStatus.AVAILABLE) {
            throw new SeatAlreadyBookedException("Seat already booked");
        }

        try {
            Thread.sleep(30);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }

        return bookSeat(seat, req, idempotencyKey);
    }

    private BookingResponse bookSeat(ShowSeat seat, CreateBookingRequest req, String idempotencyKey) {
        seat.setStatus(SeatStatus.BOOKED);
        showSeatRepository.saveAndFlush(seat);

        Booking booking = bookingRepository.saveAndFlush(new Booking(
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
