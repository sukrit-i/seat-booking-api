INSERT INTO shows (title, venue, starts_at) VALUES
    ('Interstellar IMAX', 'IMAX Hall 1', TIMESTAMPTZ '2026-12-25 18:00:00+00'),
    ('Dune: Part Two', 'Screen 2', TIMESTAMPTZ '2026-12-26 20:00:00+00');

INSERT INTO show_seats (show_id, seat_code, price_cents, status)
SELECT s.id, seats.seat_code, seats.price_cents, 'AVAILABLE'
FROM shows s
CROSS JOIN (
    VALUES
        ('A1', 1500),
        ('A2', 1500),
        ('A3', 1500),
        ('A4', 1500),
        ('A5', 1500),
        ('B1', 1200),
        ('B2', 1200),
        ('B3', 1200),
        ('B4', 1200),
        ('B5', 1200)
) AS seats(seat_code, price_cents);
