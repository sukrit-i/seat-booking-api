package com.seatbooking;

import com.seatbooking.dto.BookingResult;
import com.seatbooking.dto.CreateBookingRequest;
import com.seatbooking.exception.IdempotencyConflictException;
import com.seatbooking.service.BookingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class BookingIdempotencyTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    @AfterEach
    void resetSeatsAndBookings() {
        jdbcTemplate.update("DELETE FROM bookings WHERE show_id = 1 AND seat_id IN (4, 5)");
        jdbcTemplate.update("UPDATE show_seats SET status = 'AVAILABLE', version = 0 WHERE show_id = 1 AND id IN (4, 5)");
    }

    @Test
    void sequentialReplayReturnsSameBooking() {
        String idempotencyKey = UUID.randomUUID().toString();
        CreateBookingRequest request = new CreateBookingRequest(1L, 4L, "user-replay");

        BookingResult first = bookingService.createBooking(request, idempotencyKey);
        BookingResult second = bookingService.createBooking(request, idempotencyKey);

        Integer bookingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE show_id = 1 AND seat_id = 4",
                Integer.class
        );

        assertFalse(first.replayed());
        assertTrue(second.replayed());
        assertEquals(first.response().bookingId(), second.response().bookingId());
        assertEquals(1, bookingCount);
    }

    @Test
    void concurrentDoubleClickReturnsSameBooking() throws Exception {
        int threadCount = 5;
        String idempotencyKey = UUID.randomUUID().toString();
        CreateBookingRequest request = new CreateBookingRequest(1L, 5L, "user-double-click");
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<BookingResult>> futures = new ArrayList<>();

        for (int i = 0; i < threadCount; i++) {
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                startLatch.await();
                return bookingService.createBooking(request, idempotencyKey);
            }));
        }

        readyLatch.await();
        startLatch.countDown();
        executor.shutdown();
        assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));

        Long bookingId = null;
        for (Future<BookingResult> future : futures) {
            BookingResult result = future.get();
            if (bookingId == null) {
                bookingId = result.response().bookingId();
            }
            assertEquals(bookingId, result.response().bookingId());
        }

        Integer bookingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE show_id = 1 AND seat_id = 5",
                Integer.class
        );
        assertEquals(1, bookingCount);
    }

    @Test
    void reusedKeyWithDifferentPayloadThrowsConflict() {
        String idempotencyKey = UUID.randomUUID().toString();
        bookingService.createBooking(new CreateBookingRequest(1L, 4L, "user-a"), idempotencyKey);

        assertThrows(
                IdempotencyConflictException.class,
                () -> bookingService.createBooking(new CreateBookingRequest(1L, 5L, "user-a"), idempotencyKey)
        );
    }
}
