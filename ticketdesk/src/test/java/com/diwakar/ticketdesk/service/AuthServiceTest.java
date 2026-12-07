package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.LoginRequest;
import com.diwakar.ticketdesk.dto.LoginResponse;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.UserRepository;
import com.diwakar.ticketdesk.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @InjectMocks
    private AuthService authService;

    private LoginRequest loginRequest(String password) {
        LoginRequest request = new LoginRequest();
        request.setEmail("user@example.com");
        request.setPassword(password);
        return request;
    }

    private User existingUser() {
        User user = new User();
        user.setEmail("user@example.com");
        user.setPassword("HASHED");
        user.setRole(Role.CUSTOMER);
        return user;
    }

    @Test
    void loginReturnsTokenWhenPasswordIsCorrect() {
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(existingUser()));
        when(passwordEncoder.matches("secret123", "HASHED")).thenReturn(true);
        when(jwtService.generateToken("user@example.com", Role.CUSTOMER)).thenReturn("FAKE_TOKEN");

        LoginResponse response = authService.login(loginRequest("secret123"));

        assertEquals("FAKE_TOKEN", response.getToken());
        assertEquals(Role.CUSTOMER, response.getRole());
    }

    @Test
    void loginFailsWhenPasswordIsWrong() {
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.of(existingUser()));
        when(passwordEncoder.matches("wrong", "HASHED")).thenReturn(false);

        ResponseStatusException exception =
                assertThrows(ResponseStatusException.class, () -> authService.login(loginRequest("wrong")));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
    }

    @Test
    void loginFailsWhenEmailDoesNotExist() {
        when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.empty());

        ResponseStatusException exception =
                assertThrows(ResponseStatusException.class, () -> authService.login(loginRequest("secret123")));

        assertEquals(HttpStatus.UNAUTHORIZED, exception.getStatusCode());
    }
}
