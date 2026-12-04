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

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    // Public registration: ALWAYS a customer
    public UserResponse register(RegisterRequest request) {
        return createUser(request, Role.CUSTOMER);
    }

    // Used by the admin to create agents
    public UserResponse createAgent(RegisterRequest request) {
        return createUser(request, Role.AGENT);
    }

    // One shared method that does the real work for both cases
    private UserResponse createUser(RegisterRequest request, Role role) {

        String email = request.getEmail().trim().toLowerCase();

        if (userRepository.existsByEmail(email)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already registered");
        }

        User user = new User();
        user.setName(request.getName().trim());
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setRole(role);

        User saved = userRepository.save(user);
        return toResponse(saved);
    }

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
