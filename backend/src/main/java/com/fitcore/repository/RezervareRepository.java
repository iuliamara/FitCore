package com.fitcore.repository;

import com.fitcore.model.Rezervare;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface RezervareRepository extends JpaRepository<Rezervare, Long> {
    List<Rezervare> findByClientId(Long clientId);
    boolean existsByClientIdAndClasaId(Long clientId, Long clasaId);
    int countByClasaId(Long clasaId);

    @Modifying
    @Query(value = "UPDATE rezervari SET id = id WHERE id = :id AND client_id = :client", nativeQuery = true)
    int lockOwnedForMutation(@Param("id") Long id, @Param("client") Long client);
}
