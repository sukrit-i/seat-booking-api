package com.seatbooking;

import com.seatbooking.dto.CreateBookingRequest;
import com.seatbooking.service.BookingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class BookingConcurrencyTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void resetSeatAndBookings() {
        jdbcTemplate.update("DELETE FROM bookings WHERE show_id = 1 AND seat_id = 1");
        jdbcTemplate.update("UPDATE show_seats SET status = 'AVAILABLE', version = 0 WHERE show_id = 1 AND id = 1");
    }

    @Test
    void bookWithoutLockAllowsDoubleBooking() throws InterruptedException {
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();

        for (int i = 1; i <= threadCount; i++) {
            String userId = "user-" + i;
            executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    bookingService.bookWithoutLock(
                            new CreateBookingRequest(1L, 1L, userId),
                            UUID.randomUUID().toString()
                    );
                    succeeded.incrementAndGet();
                } catch (Exception ex) {
                    failed.incrementAndGet();
                }
            });
        }

        readyLatch.await();
        startLatch.countDown();
        executor.shutdown();
        assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));

        Integer bookingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE show_id = 1 AND seat_id = 1",
                Integer.class
        );

        System.out.println("succeeded=" + succeeded.get());
        System.out.println("failed=" + failed.get());
        System.out.println("bookingCount=" + bookingCount);

        assertTrue(bookingCount != null && bookingCount > 1);
    }
}
