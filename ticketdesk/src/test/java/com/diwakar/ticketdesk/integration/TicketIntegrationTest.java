package com.diwakar.ticketdesk.integration;

import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.AiClassificationRepository;
import com.diwakar.ticketdesk.repository.TicketHistoryRepository;
import com.diwakar.ticketdesk.repository.TicketRepository;
import com.diwakar.ticketdesk.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Starts the whole app with a temporary H2 database.
// In the "test" profile the AI is the built-in fake and runs on the same thread (app.ai.async=false),
// so by the time a request finishes, the classification has finished too.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TicketIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TicketRepository ticketRepository;

    @Autowired
    private TicketHistoryRepository historyRepository;

    @Autowired
    private AiClassificationRepository classificationRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        cleanDatabase();
    }

    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    // ORDER MATTERS: classifications and history point at tickets, tickets point at users
    private void cleanDatabase() {
        classificationRepository.deleteAll();
        historyRepository.deleteAll();
        ticketRepository.deleteAll();
        userRepository.deleteAll();
    }

    // ---------- helpers ----------

    private User createUser(String name, String email, String password, Role role) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(password));
        user.setRole(role);
        return userRepository.save(user);
    }

    private String login(String email, String password) throws Exception {
        String body = """
                {"email": "%s", "password": "%s"}
                """.formatted(email, password);

        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(response).get("token").asText();
    }

    private String tokenFor(String name, String email, Role role) throws Exception {
        createUser(name, email, "secret123", role);
        return login(email, "secret123");
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private Long createTicket(String token, String title) throws Exception {
        String body = """
                {"title": "%s", "description": "Something is wrong"}
                """.formatted(title);

        String response = mockMvc.perform(post("/api/tickets")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(response).get("id").asLong();
    }

    private void assign(String token, Long ticketId) throws Exception {
        mockMvc.perform(patch("/api/tickets/{id}/assign", ticketId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk());
    }

    private void changeStatus(String token, Long ticketId, String newStatus) throws Exception {
        mockMvc.perform(patch("/api/tickets/{id}/status", ticketId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"" + newStatus + "\"}"))
                .andExpect(status().isOk());
    }

    // ---------- tickets ----------

    @Test
    void ticketIsCreatedByServerRulesNotByTheClient() throws Exception {
        String token = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);

        // The client tries to sneak in status CLOSED. It must be ignored.
        // The answer comes back BEFORE the AI has classified anything: category is still UNCLASSIFIED.
        mockMvc.perform(post("/api/tickets")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"Cannot log in\", \"description\": \"Error on sign in\", \"status\": \"CLOSED\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.category").value("UNCLASSIFIED"))
                .andExpect(jsonPath("$.createdByEmail").value("customer@example.com"));
    }

    @Test
    void customerCannotSeeAnotherCustomersTicket() throws Exception {
        String ownerToken = tokenFor("Owner", "owner@example.com", Role.CUSTOMER);
        String strangerToken = tokenFor("Stranger", "stranger@example.com", Role.CUSTOMER);
        Long ticketId = createTicket(ownerToken, "Private ticket");

        mockMvc.perform(get("/api/tickets/{id}", ticketId)
                        .header("Authorization", bearer(strangerToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void customerListShowsOnlyOwnTickets() throws Exception {
        String tokenOne = tokenFor("One", "one@example.com", Role.CUSTOMER);
        String tokenTwo = tokenFor("Two", "two@example.com", Role.CUSTOMER);
        createTicket(tokenOne, "First");
        createTicket(tokenOne, "Second");
        createTicket(tokenTwo, "Third");

        mockMvc.perform(get("/api/tickets").header("Authorization", bearer(tokenOne)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void listIsSplitIntoPages() throws Exception {
        String token = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);
        createTicket(token, "One");
        createTicket(token, "Two");
        createTicket(token, "Three");

        mockMvc.perform(get("/api/tickets?size=2&page=0").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.last").value(false));
    }

    @Test
    void listCanBeFilteredByStatus() throws Exception {
        String customerToken = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);
        String agentToken = tokenFor("Agent", "agent@example.com", Role.AGENT);
        String adminToken = tokenFor("Admin", "admin@example.com", Role.ADMIN);
        Long first = createTicket(customerToken, "First");
        createTicket(customerToken, "Second");
        assign(agentToken, first);

        mockMvc.perform(get("/api/tickets?status=ASSIGNED").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].status").value("ASSIGNED"));

        mockMvc.perform(get("/api/tickets?status=OPEN").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    @Test
    void listCanBeFilteredByCategoryChosenByTheAi() throws Exception {
        String customerToken = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);
        String adminToken = tokenFor("Admin", "admin@example.com", Role.ADMIN);
        createTicket(customerToken, "Refund for double charge");     // the fake AI says BILLING
        createTicket(customerToken, "Printer is broken");            // the fake AI says BUG

        mockMvc.perform(get("/api/tickets?category=BILLING").header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Refund for double charge"));
    }

    @Test
    void badFilterValueReturns400() throws Exception {
        String adminToken = tokenFor("Admin", "admin@example.com", Role.ADMIN);

        mockMvc.perform(get("/api/tickets?status=NOPE").header("Authorization", bearer(adminToken)))
                .andExpect(status().isBadRequest());
    }

    // ---------- history ----------

    @Test
    void fullLifecycleIsRecordedInHistory() throws Exception {
        String customerToken = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);
        String agentToken = tokenFor("Agent", "agent@example.com", Role.AGENT);
        Long ticketId = createTicket(customerToken, "Printer is broken");

        assign(agentToken, ticketId);
        changeStatus(agentToken, ticketId, "IN_PROGRESS");
        changeStatus(agentToken, ticketId, "RESOLVED");
        changeStatus(customerToken, ticketId, "CLOSED");

        // CREATED, AI_CLASSIFIED, ASSIGNED, STATUS_CHANGED, STATUS_CHANGED, STATUS_CHANGED
        mockMvc.perform(get("/api/tickets/{id}/history", ticketId)
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath("$[0].action").value("CREATED"))
                .andExpect(jsonPath("$[1].action").value("AI_CLASSIFIED"))
                .andExpect(jsonPath("$[2].action").value("ASSIGNED"))
                .andExpect(jsonPath("$[3].action").value("STATUS_CHANGED"))
                .andExpect(jsonPath("$[5].newValue").value("CLOSED"))
                .andExpect(jsonPath("$[5].performedByEmail").value("customer@example.com"));
    }

    @Test
    void anotherCustomerCannotReadTheHistory() throws Exception {
        String ownerToken = tokenFor("Owner", "owner@example.com", Role.CUSTOMER);
        String strangerToken = tokenFor("Stranger", "stranger@example.com", Role.CUSTOMER);
        Long ticketId = createTicket(ownerToken, "Private ticket");

        mockMvc.perform(get("/api/tickets/{id}/history", ticketId)
                        .header("Authorization", bearer(strangerToken)))
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidTransitionReturns409() throws Exception {
        String customerToken = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);
        String adminToken = tokenFor("Admin", "admin@example.com", Role.ADMIN);
        Long ticketId = createTicket(customerToken, "Some problem");

        mockMvc.perform(patch("/api/tickets/{id}/status", ticketId)
                        .header("Authorization", bearer(adminToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\": \"CLOSED\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cannot move a ticket from OPEN to CLOSED"));
    }

    @Test
    void onlyAdminCanDeleteAndEverythingGoesWithTheTicket() throws Exception {
        String customerToken = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);
        String adminToken = tokenFor("Admin", "admin@example.com", Role.ADMIN);
        Long ticketId = createTicket(customerToken, "To be deleted");

        mockMvc.perform(delete("/api/tickets/{id}", ticketId)
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/tickets/{id}", ticketId)
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isNoContent());

        assertEquals(0, ticketRepository.count());
        assertEquals(0, historyRepository.count());
        assertEquals(0, classificationRepository.count());
    }

    // ---------- AI classification ----------

    @Test
    void confidentAiResultIsAppliedAndShownInHistoryAsSystem() throws Exception {
        String customerToken = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);
        Long ticketId = createTicket(customerToken, "Refund for double charge");

        mockMvc.perform(get("/api/tickets/{id}", ticketId).header("Authorization", bearer(customerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("BILLING"))
                .andExpect(jsonPath("$.needsReview").value(false));

        mockMvc.perform(get("/api/tickets/{id}/history", ticketId).header("Authorization", bearer(customerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].action").value("AI_CLASSIFIED"))
                .andExpect(jsonPath("$[1].performedByName").value("System"));
    }

    @Test
    void unsureAiResultIsNotAppliedAndTheTicketIsFlaggedForReview() throws Exception {
        String customerToken = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);
        String agentToken = tokenFor("Agent", "agent@example.com", Role.AGENT);
        Long ticketId = createTicket(customerToken, "Something odd happened");     // no keyword: low confidence

        mockMvc.perform(get("/api/tickets/{id}", ticketId).header("Authorization", bearer(customerToken)))
                .andExpect(jsonPath("$.category").value("UNCLASSIFIED"))
                .andExpect(jsonPath("$.needsReview").value(true));

        mockMvc.perform(get("/api/tickets/{id}/classification", ticketId).header("Authorization", bearer(agentToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.category").value("GENERAL"))      // what the AI suggested
                .andExpect(jsonPath("$.applied").value(false));
    }

    @Test
    void anAiProblemNeverBreaksTicketCreation() throws Exception {
        String customerToken = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);
        String agentToken = tokenFor("Agent", "agent@example.com", Role.AGENT);

        // createTicket() itself expects 201 Created, even though the AI will fail
        Long ticketId = createTicket(customerToken, "[ai-invalid] Printer is offline");

        mockMvc.perform(get("/api/tickets/{id}", ticketId).header("Authorization", bearer(customerToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("UNCLASSIFIED"))
                .andExpect(jsonPath("$.status").value("OPEN"));

        mockMvc.perform(get("/api/tickets/{id}/classification", ticketId).header("Authorization", bearer(agentToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.attempts").value(1))
                .andExpect(jsonPath("$.failureReason").value("The fake AI returned an invalid answer"));
    }

    @Test
    void customerCannotSeeTheAiClassification() throws Exception {
        String customerToken = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);
        Long ticketId = createTicket(customerToken, "Refund for double charge");

        mockMvc.perform(get("/api/tickets/{id}/classification", ticketId)
                        .header("Authorization", bearer(customerToken)))
                .andExpect(status().isForbidden());
    }
}
