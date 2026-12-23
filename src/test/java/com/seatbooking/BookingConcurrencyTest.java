package com.seatbooking;

import com.seatbooking.dto.CreateBookingRequest;
import com.seatbooking.exception.SeatAlreadyBookedException;
import com.seatbooking.service.BookingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
class BookingConcurrencyTest {

    @Autowired
    private BookingService bookingService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    @AfterEach
    void resetSeatAndBookings() {
        // Pre-V3 naive result: succeeded=10, failed=0, bookingCount=10
        jdbcTemplate.update("DELETE FROM bookings WHERE show_id = 1 AND seat_id = 1");
        jdbcTemplate.update("UPDATE show_seats SET status = 'AVAILABLE', version = 0 WHERE show_id = 1 AND id = 1");
    }

    @Test
    void pessimisticLockAllowsOnlyOneBooking() throws Exception {
        ConcurrentResult result = runConcurrent(true);

        System.out.println("pessimistic succeeded=" + result.succeeded);
        System.out.println("pessimistic failed=" + result.failures.size());
        System.out.println("pessimistic failureTypes=" + result.failureTypes());
        System.out.println("pessimistic bookingCount=" + result.bookingCount);

        assertEquals(1, result.succeeded);
        assertEquals(9, result.failures.size());
        assertTrue(result.failures.stream().allMatch(SeatAlreadyBookedException.class::isInstance));
        assertEquals(1, result.bookingCount);
    }

    @Test
    void optimisticLockAllowsOnlyOneBooking() throws Exception {
        ConcurrentResult result = runConcurrent(false);

        long optimisticConflicts = result.failures.stream()
                .filter(ObjectOptimisticLockingFailureException.class::isInstance)
                .count();
        long alreadyBooked = result.failures.stream()
                .filter(SeatAlreadyBookedException.class::isInstance)
                .count();

        System.out.println("optimistic succeeded=" + result.succeeded);
        System.out.println("optimistic failed=" + result.failures.size());
        System.out.println("optimistic ObjectOptimisticLockingFailureException=" + optimisticConflicts);
        System.out.println("optimistic SeatAlreadyBookedException=" + alreadyBooked);
        System.out.println("optimistic bookingCount=" + result.bookingCount);

        assertEquals(1, result.succeeded);
        assertEquals(9, result.failures.size());
        assertTrue(result.failures.stream().allMatch(ex ->
                ex instanceof ObjectOptimisticLockingFailureException
                        || ex instanceof SeatAlreadyBookedException));
        assertEquals(1, result.bookingCount);
    }

    private ConcurrentResult runConcurrent(boolean pessimistic) throws Exception {
        int threadCount = 10;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch readyLatch = new CountDownLatch(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<Throwable>> futures = new ArrayList<>();

        for (int i = 1; i <= threadCount; i++) {
            String userId = "user-" + i;
            futures.add(executor.submit(() -> {
                readyLatch.countDown();
                try {
                    startLatch.await();
                    CreateBookingRequest request = new CreateBookingRequest(1L, 1L, userId);
                    String idempotencyKey = UUID.randomUUID().toString();
                    if (pessimistic) {
                        bookingService.bookWithPessimisticLock(request, idempotencyKey);
                    } else {
                        bookingService.bookWithOptimisticLock(request, idempotencyKey);
                    }
                    return null;
                } catch (Throwable ex) {
                    return unwrap(ex);
                }
            }));
        }

        readyLatch.await();
        startLatch.countDown();
        executor.shutdown();
        assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));

        int succeeded = 0;
        List<Throwable> failures = new ArrayList<>();
        for (Future<Throwable> future : futures) {
            Throwable failure = future.get();
            if (failure == null) {
                succeeded++;
            } else {
                failures.add(failure);
            }
        }

        Integer bookingCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bookings WHERE show_id = 1 AND seat_id = 1",
                Integer.class
        );

        return new ConcurrentResult(succeeded, failures, bookingCount == null ? 0 : bookingCount);
    }

    private Throwable unwrap(Throwable ex) {
        Throwable current = ex;
        while (current.getCause() != null && current.getCause() != current) {
            if (current instanceof SeatAlreadyBookedException
                    || current instanceof ObjectOptimisticLockingFailureException) {
                return current;
            }
            current = current.getCause();
        }
        return current;
    }

    private record ConcurrentResult(int succeeded, List<Throwable> failures, int bookingCount) {
        String failureTypes() {
            return failures.stream()
                    .map(ex -> ex.getClass().getSimpleName())
                    .toList()
                    .toString();
        }
    }
}
