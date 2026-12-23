ALTER TABLE bookings ADD CONSTRAINT uq_bookings_show_seat UNIQUE (show_id, seat_id);
