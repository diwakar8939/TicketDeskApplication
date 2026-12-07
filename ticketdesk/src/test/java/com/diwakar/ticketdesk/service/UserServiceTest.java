package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.RegisterRequest;
import com.diwakar.ticketdesk.dto.UserResponse;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Mockito creates FAKE versions of the repository and encoder,
// so we test only UserService, with no real database.
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserService userService;   // Mockito puts the two fakes into this object

    private RegisterRequest newRequest() {
        RegisterRequest request = new RegisterRequest();
        request.setName("Diwakar");
        request.setEmail("  Diwakar@Example.com ");
        request.setPassword("secret123");
        return request;
    }

    @Test
    void registerCreatesCustomerWithHashedPassword() {
        when(passwordEncoder.encode("secret123")).thenReturn("HASHED");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = userService.register(newRequest());

        // Look at the User that was passed to save()
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        User savedUser = captor.getValue();

        assertEquals("diwakar@example.com", savedUser.getEmail());   // trimmed and lowercase
        assertEquals("HASHED", savedUser.getPassword());             // never the plain password
        assertEquals(Role.CUSTOMER, savedUser.getRole());
        assertEquals(Role.CUSTOMER, response.getRole());
    }

    @Test
    void registerFailsWhenEmailAlreadyExists() {
        when(userRepository.existsByEmail("diwakar@example.com")).thenReturn(true);

        ResponseStatusException exception =
                assertThrows(ResponseStatusException.class, () -> userService.register(newRequest()));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        verify(userRepository, never()).save(any(User.class));   // nothing was saved
    }

    @Test
    void createAgentGivesAgentRole() {
        when(passwordEncoder.encode("secret123")).thenReturn("HASHED");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UserResponse response = userService.createAgent(newRequest());

        assertEquals(Role.AGENT, response.getRole());
    }
}
