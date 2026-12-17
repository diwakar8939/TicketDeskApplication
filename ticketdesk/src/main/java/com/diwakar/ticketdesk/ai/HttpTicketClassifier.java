package com.diwakar.ticketdesk.ai;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.List;
import java.util.Map;

// The REAL classifier. It talks to any service that offers an "OpenAI-compatible" chat API
// (POST {baseUrl}/chat/completions). Which service is decided ONLY by settings in application.properties:
//   app.ai.provider=http   app.ai.base-url=...   app.ai.model=...   app.ai.api-key (from the AI_API_KEY variable)
// This class only sends the request. Checking the answer is the job of ClassificationParser.
@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "http")
public class HttpTicketClassifier implements TicketClassifier {

    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public HttpTicketClassifier(@Value("${app.ai.base-url}") String baseUrl,
                                @Value("${app.ai.api-key:}") String apiKey,
                                @Value("${app.ai.model}") String model,
                                @Value("${app.ai.timeout-seconds:10}") int timeoutSeconds) {
        // A slow AI must never freeze us, so both timeouts are set
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(timeoutSeconds));
        requestFactory.setReadTimeout(Duration.ofSeconds(timeoutSeconds));

        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    public ClassificationResult classify(String title, String description) {
        Map<String, Object> body = Map.of(
                "model", model,
                "temperature", 0,
                "messages", List.of(
                        Map.of("role", "system", "content", TicketPrompt.systemPrompt()),
                        Map.of("role", "user", "content", TicketPrompt.userMessage(title, description))));

        JsonNode response;
        try {
            response = restClient.post()
                    .uri("/chat/completions")
                    .headers(headers -> {
                        if (!apiKey.isBlank()) {
                            headers.setBearerAuth(apiKey);   // the key is only ever sent, never logged
                        }
                    })
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (HttpStatusCodeException e) {
            // 429 (rate limit), 408 and 5xx errors are temporary. Other 4xx errors (bad key, bad request) are not.
            int code = e.getStatusCode().value();
            boolean temporary = code == 429 || code == 408 || code >= 500;
            throw new AiClassificationException("The AI service answered with HTTP " + code, temporary);
        } catch (ResourceAccessException e) {
            // timeout or no connection
            throw new AiClassificationException("The AI service did not answer in time or could not be reached", true);
        } catch (RestClientException e) {
            throw new AiClassificationException("The AI service answer could not be read", false);
        }

        String content = response == null ? "" :
                response.path("choices").path(0).path("message").path("content").asText("");

        // Validate EVERYTHING before anyone is allowed to use it
        return ClassificationParser.parse(content, model);
    }
}
