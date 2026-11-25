package com.fitcore.repository;

import com.fitcore.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    @Query("SELECT u FROM User u WHERE u.email = :email AND u.parola = :parola AND u.rol = :rol")
    Optional<User> findByEmailAndParolaAndRol(@Param("email") String email, @Param("parola") String parola, @Param("rol") String rol);
    
    List<User> findByRol(String rol);
}