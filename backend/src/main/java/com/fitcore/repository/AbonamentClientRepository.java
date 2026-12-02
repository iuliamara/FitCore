package com.fitcore.repository;
import com.fitcore.model.AbonamentClient;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface AbonamentClientRepository extends JpaRepository<AbonamentClient, Long> {
    List<AbonamentClient> findByClientIdOrderByInceputLaDescIdDesc(Long clientId);
    boolean existsByPredecessorId(Long membershipId);
}
