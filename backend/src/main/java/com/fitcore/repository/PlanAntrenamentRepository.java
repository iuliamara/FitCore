package com.fitcore.repository;

import com.fitcore.model.PlanAntrenament;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlanAntrenamentRepository extends JpaRepository<PlanAntrenament, Long> {
    List<PlanAntrenament> findByAntrenorId(Long antrenorId);
    Optional<PlanAntrenament> findFirstByClientIdAndStatusOrderByDataCreareDescIdDesc(Long clientId, String status);
}
