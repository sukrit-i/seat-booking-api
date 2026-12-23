# Seat Booking API

This project is a small backend service for browsing seats at a show and booking one seat at a time.

It is built to keep bookings accurate. If two people try to book the same seat at the same moment, only one booking should succeed. If a customer accidentally clicks **Book** twice, the second click should return the same booking instead of creating a duplicate.

## What you can do

| Action | Request | What it does |
| --- | --- | --- |
| See available seats | `GET /api/v1/shows/{showId}/seats` | Returns every seat for a show, in seat-code order. |
| Book a seat | `POST /api/v1/bookings` | Books one seat. Send an `Idempotency-Key` header so a repeated click is safe. |
| Look up a booking | `GET /api/v1/bookings/{bookingId}` | Returns that booking, or a “not found” error if the id does not exist. |

A successful first booking returns **201 Created**. If the same request is sent again with the same `Idempotency-Key`, the API returns **200 OK** and the original booking.

## Built with

- **Java 21** — the programming language
- **Spring Boot 4.2.1** — the web framework that serves the API
- **PostgreSQL 18** — the database that stores shows, seats, and bookings
- **Flyway** — applies database changes in a controlled order
- **JUnit 5** — runs the automated tests

## Run it on Windows

You need Docker, Java 21, and PowerShell.

1. Start the database:

```powershell
docker compose up -d
```

2. Run the tests:

```powershell
.\mvnw.cmd test
```

3. Start the API:

```powershell
.\mvnw.cmd spring-boot:run
```

The database listens on `localhost:5434`. The API listens on `http://localhost:8081`.

### Try the API

See the seats for show `1`:

```powershell
Invoke-RestMethod -Uri http://localhost:8081/api/v1/shows/1/seats
```

Book seat `6` for show `1`. The `Idempotency-Key` is a unique label for this booking attempt:

```powershell
$headers = @{ "Idempotency-Key" = "demo-key-1" }
$body = @{ showId = 1; seatId = 6; userId = "demo-user" } | ConvertTo-Json

Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/v1/bookings -Headers $headers -ContentType "application/json" -Body $body
```

Send the exact same request again. You should get the same booking back, not a second one:

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8081/api/v1/bookings -Headers $headers -ContentType "application/json" -Body $body
```

Look up a booking by id. Replace `1` with the `bookingId` from the booking response:

```powershell
Invoke-RestMethod -Uri http://localhost:8081/api/v1/bookings/1
```

## How double-booking was prevented

A double-booking happens when two requests both see a seat as free and both save a booking for it.

To check this, a test sent **10 booking requests at the same time** for the same seat (`show 1`, `seat 1`).

| Approach | What happened |
| --- | --- |
| No protection | All 10 requests succeeded. The database stored **10 bookings** for one seat. |
| Database lock | The first request locked the seat row. The other 9 waited, then saw the seat was taken. **1 booking** was stored. |
| Version check | Each seat has a version number. The first update succeeded. The other 9 failed because the version had already changed. **1 booking** was stored. |
| Database rule | The database also refuses a second booking for the same show and seat: `UNIQUE (show_id, seat_id)`. |

The live booking API uses the database lock. The version-check path is kept so the tests can show both safe approaches.

The measured test output was:

- No protection: `succeeded=10`, `failed=0`, `bookingCount=10`
- Database lock: `succeeded=1`, `failed=9` (`SeatAlreadyBookedException`), `bookingCount=1`
- Version check: `succeeded=1`, `failed=9` (`ObjectOptimisticLockingFailureException`), `bookingCount=1`

## Why repeated clicks are safe

Each booking stores the `Idempotency-Key` that created it.

1. The API first looks up that key.
2. If the key already exists and the request is the same, it returns the original booking.
3. If the key exists but the show, seat, or user is different, it returns a conflict error.
4. If the key is new, it books the seat and saves the key with the booking.

The lookup happens *before* the booking transaction starts. That way a retry can return the saved booking without trying to book the seat again.

If two identical retries arrive together, both may miss the first lookup. One booking still wins. The other request then finds the saved key and returns that same booking.

## Possible next steps

- Hold a seat for a few minutes before payment, for example with a short-lived Redis lock
- Limit how many booking requests one client can send
- Run the tests automatically on GitHub Actions
