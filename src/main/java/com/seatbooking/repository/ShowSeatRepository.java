package com.seatbooking.repository;

import com.seatbooking.domain.SeatStatus;
import com.seatbooking.domain.ShowSeat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ShowSeatRepository extends JpaRepository<ShowSeat, Long> {

    List<ShowSeat> findByShowIdOrderBySeatCodeAsc(Long showId);

    Optional<ShowSeat> findByIdAndShowId(Long seatId, Long showId);

    @Modifying
    @Query("UPDATE ShowSeat s SET s.status = :status WHERE s.id = :seatId")
    int markBookedWithoutVersionCheck(Long seatId, SeatStatus status);
}
