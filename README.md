# seat-booking-api

A small Spring Boot API for listing show seats and booking one seat at a time. The project is intentionally PostgreSQL-only so the booking race, locking, and idempotency flow stay easy to explain in an interview.

## Tech stack

- Java 21
- Spring Boot 4.2.1
- PostgreSQL 18
- Flyway
- JUnit 5

## API

| Method | Path | Notes |
| --- | --- | --- |
| `GET` | `/api/v1/shows/{showId}/seats` | Lists seats for a show, ordered by `seatCode`. |
| `POST` | `/api/v1/bookings` | Books a seat. Requires `Idempotency-Key`. Returns `201` for a new booking and `200` for a replay. |
| `GET` | `/api/v1/bookings/{bookingId}` | Returns one booking, or `404` if it does not exist. |

## Quick start (Windows PowerShell)

PostgreSQL runs in Docker on `localhost:5434`. The API listens on port `8081`.

```powershell
docker compose up -d
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
```

List seats:

```powershell
Invoke-RestMethod -Uri http://localhost:8081/api/v1/shows/1/seats
```

Book a seat, then replay the same double-click with the same `Idempotency-Key`:

```powershell
$headers = @{ "Idempotency-Key" = "demo-key-1" }
$body = @{ showId = 1; seatId = 6; userId = "interview-user" } | ConvertTo-Json

Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/v1/bookings -Headers $headers -ContentType "application/json" -Body $body
Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/v1/bookings -Headers $headers -ContentType "application/json" -Body $body
```

The second call returns the same booking instead of creating another row.

Look up the booking:

```powershell
Invoke-RestMethod -Uri http://localhost:8081/api/v1/bookings/1
```

## How Double-Booking Was Fixed

These are the measured 10-thread results from `BookingConcurrencyTest` against the same `(showId=1, seatId=1)` seat:

| Approach | Result |
| --- | --- |
| Naive / No Lock (pre-V3) | `succeeded=10`, `failed=0`, `bookingCount=10` |
| Pessimistic (`SELECT ... FOR UPDATE`) | `succeeded=1`, `failed=9` (`SeatAlreadyBookedException`), `bookingCount=1` |
| Optimistic (`@Version`) | `succeeded=1`, `failed=9` (`ObjectOptimisticLockingFailureException`), `bookingCount=1` |
| DB safety net | `UNIQUE (show_id, seat_id)` (`uq_bookings_show_seat`) |

`POST /api/v1/bookings` uses the pessimistic path. The optimistic method is kept so the `@Version` conflict is easy to demonstrate in tests.

## Design Notes & Future Improvements

Idempotency lookup runs outside the inner booking transaction. The first request stores the key with the booking. A later retry finds that row and returns it. Concurrent retries can still race past the first lookup, so a unique `idempotency_key` conflict is handled after the inner transaction rolls back, then the existing booking is reloaded.

The inner booking work uses `TransactionTemplate` instead of calling `this.bookWithPessimisticLock(...)` from a non-transactional method. A same-class call would skip Spring's `@Transactional` proxy.

Possible next steps: 5-minute Redis TTL holds with `SET NX EX`, rate limiting, and GitHub Actions CI.
