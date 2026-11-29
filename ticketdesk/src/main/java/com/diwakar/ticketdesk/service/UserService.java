package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.RegisterRequest;
import com.diwakar.ticketdesk.dto.UserResponse;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

// The service holds the business logic. Controllers only receive requests and call the service.
@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    // Spring gives us these two objects automatically (this is called dependency injection)
    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public UserResponse register(RegisterRequest request) {

        // Make the email lowercase so "A@x.com" and "a@x.com" count as the same email
        String email = request.getEmail().trim().toLowerCase();

        // 1. Stop duplicate emails
        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }

        // 2. Build the user
        User user = new User();
        user.setName(request.getName().trim());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(request.getPassword()));   // hash it, never store plain text
        user.setRole(Role.CUSTOMER);   // public registration is ALWAYS a customer

        // 3. Save and return a safe response
        User saved = userRepository.save(user);
        return toResponse(saved);
    }

    // Copies the safe fields from User to UserResponse (skips the password)
    private UserResponse toResponse(User user) {
        UserResponse response = new UserResponse();
        response.setId(user.getId());
        response.setName(user.getName());
        response.setEmail(user.getEmail());
        response.setRole(user.getRole());
        response.setCreatedAt(user.getCreatedAt());
        return response;
    }
}
