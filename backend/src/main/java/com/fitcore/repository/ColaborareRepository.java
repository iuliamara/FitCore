package com.fitcore.repository;

import com.fitcore.model.Colaborare;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ColaborareRepository extends JpaRepository<Colaborare, Long> {
    Optional<Colaborare> findFirstByClientIdAndStatusOrderByCreatedAtDesc(Long clientId, String status);
    boolean existsByClientIdAndStatusIn(Long clientId, List<String> statuses);
    List<Colaborare> findByTrainerIdAndStatus(Long trainerId, String status);
    List<Colaborare> findByClientIdAndStatusIn(Long clientId, List<String> statuses);
    boolean existsByTrainerIdAndClientIdAndStatus(Long trainerId, Long clientId, String status);
}
