package com.diwakar.ticketdesk.repository;

import com.diwakar.ticketdesk.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// Spring writes the code for this interface automatically.
// We get save(), findById(), findAll(), delete() for free.
public interface UserRepository extends JpaRepository<User, Long> {

    // Spring reads the method name and builds the query: SELECT * FROM users WHERE email = ?
    Optional<User> findByEmail(String email);

    // Used to check for duplicate emails before registering
    boolean existsByEmail(String email);
}
