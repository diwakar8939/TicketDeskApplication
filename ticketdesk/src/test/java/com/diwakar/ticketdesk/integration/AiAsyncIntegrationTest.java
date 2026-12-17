package com.diwakar.ticketdesk.integration;

import com.diwakar.ticketdesk.entity.AiClassification;
import com.diwakar.ticketdesk.entity.ClassificationStatus;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.AiClassificationRepository;
import com.diwakar.ticketdesk.repository.TicketHistoryRepository;
import com.diwakar.ticketdesk.repository.TicketRepository;
import com.diwakar.ticketdesk.repository.UserRepository;
import com.diwakar.ticketdesk.service.AiClassificationRetryJob;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The ONE test class that uses REAL background threads (app.ai.async=true).
// It has its own database name, so it never mixes with the other integration tests.
// Awaitility keeps checking until the background work is done (or 10 seconds pass).
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "app.ai.async=true",
        "app.ai.retry.max-runs=2",
        "spring.datasource.url=jdbc:h2:mem:asyncdb;MODE=MySQL"
})
class AiAsyncIntegrationTest {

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

    @Autowired
    private AiClassificationRetryJob retryJob;

    @BeforeEach
    void setUp() {
        cleanDatabase();
    }

    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    private void cleanDatabase() {
        classificationRepository.deleteAll();
        historyRepository.deleteAll();
        ticketRepository.deleteAll();
        userRepository.deleteAll();
    }

    // ---------- helpers ----------

    private String tokenFor(String name, String email, Role role) throws Exception {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode("secret123"));
        user.setRole(role);
        userRepository.save(user);

        String body = """
                {"email": "%s", "password": "secret123"}
                """.formatted(email);

        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(response).get("token").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    // Creates a ticket and returns the JSON the customer received
    private JsonNode createTicket(String token, String title) throws Exception {
        String body = """
                {"title": "%s", "description": "Something is wrong"}
                """.formatted(title);

        String response = mockMvc.perform(post("/api/tickets")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        return objectMapper.readTree(response);
    }

    private AiClassification classificationOf(Long ticketId) {
        return classificationRepository.findByTicketId(ticketId).orElseThrow();
    }

    // ---------- tests ----------

    @Test
    void ticketIsReturnedAtOnceAndClassifiedInTheBackground() throws Exception {
        String token = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);

        JsonNode created = createTicket(token, "Refund for double charge");
        Long ticketId = created.get("id").asLong();

        // The answer the customer got did not wait for the AI
        assertEquals("UNCLASSIFIED", created.get("category").asText());

        // A little later the background thread has filled in the category
        await().atMost(10, TimeUnit.SECONDS).untilAsserted(() ->
                mockMvc.perform(get("/api/tickets/{id}", ticketId).header("Authorization", bearer(token)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.category").value("BILLING")));
    }

    @Test
    void anAiOutageDoesNotBreakTicketsAndRetriesStopAtTheLimit() throws Exception {
        String token = tokenFor("Customer", "customer@example.com", Role.CUSTOMER);

        // The fake AI pretends to be down. The ticket is still created normally.
        Long ticketId = createTicket(token, "[ai-down] Printer is offline").get("id").asLong();

        // Run 1 fails (after its quick retries)
        await().atMost(10, TimeUnit.SECONDS).until(() ->
                classificationOf(ticketId).getStatus() == ClassificationStatus.FAILED
                        && classificationOf(ticketId).getAttempts() == 1);

        // The ticket is still usable and simply stays UNCLASSIFIED
        mockMvc.perform(get("/api/tickets/{id}", ticketId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("UNCLASSIFIED"))
                .andExpect(jsonPath("$.needsReview").value(false));

        // The scheduled job would do this on its timer. We call it by hand.
        retryJob.retryUnfinished();

        // Run 2 is the last allowed run (max-runs=2), so after it fails we give up
        await().atMost(10, TimeUnit.SECONDS).until(() ->
                classificationOf(ticketId).getStatus() == ClassificationStatus.FAILED
                        && classificationOf(ticketId).getAttempts() == 2);

        mockMvc.perform(get("/api/tickets/{id}", ticketId).header("Authorization", bearer(token)))
                .andExpect(jsonPath("$.needsReview").value(true));

        mockMvc.perform(get("/api/tickets/{id}/history", ticketId).header("Authorization", bearer(token)))
                .andExpect(jsonPath("$[?(@.action == 'AI_FAILED')]").isNotEmpty());

        // Another round of the job must NOT try again: the limit has been reached
        retryJob.retryUnfinished();
        await().during(Duration.ofMillis(700)).atMost(Duration.ofSeconds(5)).until(() ->
                classificationOf(ticketId).getAttempts() == 2);
    }
}
