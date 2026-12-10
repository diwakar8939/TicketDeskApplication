package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

// A small helper that answers one question: "Who is making this request?"
// Our JWT filter stored only the email, so we look up the full User in the database.
@Service
public class CurrentUserService {

    private final UserRepository userRepository;

    public CurrentUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public User getCurrentUser() {
        // The JwtAuthenticationFilter put the logged-in email here
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "You must log in first");
        }

        String email = authentication.getName();

        // If the user was deleted after the token was created, the token no longer works
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User no longer exists"));
    }
}
