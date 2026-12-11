package com.fitcore.repository;

import com.fitcore.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);
    
    List<User> findByRol(String rol);
    long countByRol(String rol);
}
