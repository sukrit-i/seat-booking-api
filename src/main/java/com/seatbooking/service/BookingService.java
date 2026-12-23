package com.seatbooking.service;

import com.seatbooking.domain.Booking;
import com.seatbooking.domain.SeatStatus;
import com.seatbooking.domain.ShowSeat;
import com.seatbooking.dto.BookingResponse;
import com.seatbooking.dto.BookingResult;
import com.seatbooking.dto.CreateBookingRequest;
import com.seatbooking.exception.IdempotencyConflictException;
import com.seatbooking.exception.ResourceNotFoundException;
import com.seatbooking.exception.SeatAlreadyBookedException;
import com.seatbooking.repository.BookingRepository;
import com.seatbooking.repository.ShowSeatRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.Optional;

@Service
public class BookingService {

    private final ShowSeatRepository showSeatRepository;
    private final BookingRepository bookingRepository;
    private final TransactionTemplate transactionTemplate;

    public BookingService(
            ShowSeatRepository showSeatRepository,
            BookingRepository bookingRepository,
            PlatformTransactionManager transactionManager
    ) {
        this.showSeatRepository = showSeatRepository;
        this.bookingRepository = bookingRepository;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public BookingResponse getBooking(Long bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Booking not found"));
        return toResponse(booking);
    }

    public BookingResult createBooking(CreateBookingRequest req, String idempotencyKey) {
        Optional<Booking> existing = bookingRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return replayOrConflict(existing.get(), req);
        }

        try {
            BookingResponse response = transactionTemplate.execute(status ->
                    bookWithPessimisticLock(req, idempotencyKey));
            return new BookingResult(response, false);
        } catch (DataIntegrityViolationException | SeatAlreadyBookedException ex) {
            Optional<Booking> raced = bookingRepository.findByIdempotencyKey(idempotencyKey);
            if (raced.isPresent()) {
                return replayOrConflict(raced.get(), req);
            }
            if (ex instanceof SeatAlreadyBookedException seatAlreadyBooked) {
                throw seatAlreadyBooked;
            }
            throw new SeatAlreadyBookedException("Seat already booked");
        }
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

        return toResponse(booking);
    }

    private BookingResult replayOrConflict(Booking booking, CreateBookingRequest req) {
        if (booking.getShowId().equals(req.showId())
                && booking.getSeatId().equals(req.seatId())
                && booking.getUserId().equals(req.userId())) {
            return new BookingResult(toResponse(booking), true);
        }
        throw new IdempotencyConflictException("Idempotency-Key was already used with a different request");
    }

    private BookingResponse toResponse(Booking booking) {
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
