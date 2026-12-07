package com.diwakar.ticketdesk.integration;

import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// An integration test starts the WHOLE application (with a temporary H2 database)
// and sends real HTTP-like requests to it using MockMvc.
// "test" profile = Spring reads application-test.properties, so your real MySQL data is never touched.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    // Start every test with an empty users table
    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    // ---------- helper methods ----------

    private String registerJson(String name, String email, String password) {
        return """
                {"name": "%s", "email": "%s", "password": "%s"}
                """.formatted(name, email, password);
    }

    private String loginJson(String email, String password) {
        return """
                {"email": "%s", "password": "%s"}
                """.formatted(email, password);
    }

    private void registerCustomer(String email, String password) throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("Test User", email, password)))
                .andExpect(status().isCreated());
    }

    // Logs in and returns the token text
    private String loginAndGetToken(String email, String password) throws Exception {
        String responseBody = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(email, password)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return objectMapper.readTree(responseBody).get("token").asText();
    }

    // Registration cannot create admins, so we save one straight into the database
    private void createAdminInDatabase(String email, String password) {
        User admin = new User();
        admin.setName("Test Admin");
        admin.setEmail(email);
        admin.setPassword(passwordEncoder.encode(password));
        admin.setRole(Role.ADMIN);
        userRepository.save(admin);
    }

    // ---------- tests ----------

    @Test
    void registerCreatesCustomerAndHidesPassword() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("Diwakar", "diwakar@example.com", "secret123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("diwakar@example.com"))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void registerWithDuplicateEmailReturns409() throws Exception {
        registerCustomer("diwakar@example.com", "secret123");

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("Someone Else", "diwakar@example.com", "another123")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Email is already registered"));
    }

    @Test
    void registerWithInvalidDataReturns400() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("", "abc", "123")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void loginReturnsToken() throws Exception {
        registerCustomer("diwakar@example.com", "secret123");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("diwakar@example.com", "secret123")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.role").value("CUSTOMER"));
    }

    @Test
    void loginWithWrongPasswordReturns401() throws Exception {
        registerCustomer("diwakar@example.com", "secret123");

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("diwakar@example.com", "wrong-password")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void requestWithoutTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void customerCannotCreateAgent() throws Exception {
        registerCustomer("customer@example.com", "secret123");
        String token = loginAndGetToken("customer@example.com", "secret123");

        mockMvc.perform(post("/api/admin/agents")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("New Agent", "agent@example.com", "agent123")))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanCreateAgent() throws Exception {
        createAdminInDatabase("admin@example.com", "admin123");
        String token = loginAndGetToken("admin@example.com", "admin123");

        mockMvc.perform(post("/api/admin/agents")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerJson("New Agent", "agent@example.com", "agent123")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("AGENT"));
    }
}
