package com.fitcore.repository;

import com.fitcore.model.Colaborare;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ColaborareRepository extends JpaRepository<Colaborare, Long> {
    @Modifying
    @Query(value = "UPDATE colaborari SET id = id WHERE id = :id AND trainer_id = :trainer", nativeQuery = true)
    int lockOwnedForMutation(@Param("id") Long id, @Param("trainer") Long trainer);

    @Modifying
    @Query(value = """
            UPDATE colaborari SET status = 'rejected'
            WHERE client_id = :client AND id <> :selected AND status IN ('pending', 'accepted')
            """, nativeQuery = true)
    void rejectCompetingRequests(@Param("client") Long client, @Param("selected") Long selected);
    Optional<Colaborare> findFirstByClientIdAndStatusOrderByCreatedAtDesc(Long clientId, String status);
    boolean existsByClientIdAndStatusIn(Long clientId, List<String> statuses);
    List<Colaborare> findByTrainerIdAndStatus(Long trainerId, String status);
    List<Colaborare> findByClientIdAndStatusIn(Long clientId, List<String> statuses);
    boolean existsByTrainerIdAndClientIdAndStatus(Long trainerId, Long clientId, String status);
}
