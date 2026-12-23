package com.seatbooking.repository;

import com.seatbooking.domain.ShowSeat;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ShowSeatRepository extends JpaRepository<ShowSeat, Long> {

    List<ShowSeat> findByShowIdOrderBySeatCodeAsc(Long showId);

    Optional<ShowSeat> findByIdAndShowId(Long seatId, Long showId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM ShowSeat s WHERE s.id = :seatId AND s.showId = :showId")
    Optional<ShowSeat> findByIdAndShowIdForUpdate(Long seatId, Long showId);
}
