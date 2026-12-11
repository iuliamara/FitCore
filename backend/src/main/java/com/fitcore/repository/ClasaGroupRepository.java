package com.fitcore.repository;

import com.fitcore.model.ClasaGroup;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface ClasaGroupRepository extends JpaRepository<ClasaGroup, Long> {
    // Take SQLite's writer lock before reading data for a reservation or class mutation.
    @Modifying
    @Query(value = "UPDATE clase_grup SET id = id WHERE id = :id", nativeQuery = true)
    void lockForMutation(@Param("id") Long id);

    List<ClasaGroup> findByTrainerId(Long trainerId);

    long countByTrainerId(Long trainerId);
    long countByDataOraAfter(LocalDateTime dateTime);

    List<ClasaGroup> findByTrainerIdAndDataOraAfter(Long trainerId, LocalDateTime dateTime);

    @Query("SELECT c FROM ClasaGroup c WHERE c.trainerId = :trainerId AND DATE(c.dataOra) = :date")
    List<ClasaGroup> findByTrainerIdAndDate(@Param("trainerId") Long trainerId, @Param("date") LocalDate date);
}
