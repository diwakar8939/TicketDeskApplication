package com.diwakar.ticketdesk.ai;

import com.diwakar.ticketdesk.entity.Category;
import com.diwakar.ticketdesk.entity.Priority;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

// Turns the AI's text answer into a ClassificationResult, and REJECTS anything suspicious.
// Rule: if anything is wrong, we do not guess. We throw an exception and the ticket stays as it is.
// This is plain Java with no Spring, so it is very easy to unit test.
public final class ClassificationParser {

    public static final int MAX_SUMMARY_LENGTH = 300;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ClassificationParser() {
    }

    // The categories the AI is allowed to choose. UNCLASSIFIED is ours, the AI may not pick it.
    public static List<Category> allowedCategories() {
        List<Category> allowed = new ArrayList<>();
        for (Category category : Category.values()) {
            if (category != Category.UNCLASSIFIED) {
                allowed.add(category);
            }
        }
        return allowed;
    }

    public static ClassificationResult parse(String rawText, String modelName) {
        if (rawText == null || rawText.isBlank()) {
            throw invalid("The AI returned an empty answer");
        }

        JsonNode node = readJson(rawText);

        Category category = readCategory(node);
        Priority priority = readPriority(node);
        String summary = readSummary(node);
        double confidence = readConfidence(node);

        return new ClassificationResult(category, priority, summary, confidence, rawText, modelName);
    }

    // Models sometimes wrap the JSON in ```json fences or add a sentence before or after it.
    // Taking the text from the first { to the last } removes both.
    private static JsonNode readJson(String rawText) {
        String text = rawText.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw invalid("The AI answer contains no JSON object");
        }

        try {
            JsonNode node = MAPPER.readTree(text.substring(start, end + 1));
            if (node == null || !node.isObject()) {
                throw invalid("The AI answer is not a JSON object");
            }
            return node;
        } catch (JsonProcessingException e) {
            throw invalid("The AI answer is not valid JSON");
        }
    }

    private static Category readCategory(JsonNode node) {
        String text = normalize(readText(node, "category"));
        try {
            Category category = Category.valueOf(text);
            if (category == Category.UNCLASSIFIED) {
                throw invalid("The AI chose a category that is not allowed");
            }
            return category;
        } catch (IllegalArgumentException e) {
            throw invalid("The AI chose an unknown category");
        }
    }

    private static Priority readPriority(JsonNode node) {
        String text = normalize(readText(node, "priority"));
        try {
            return Priority.valueOf(text);
        } catch (IllegalArgumentException e) {
            throw invalid("The AI chose an unknown priority");
        }
    }

    private static String readSummary(JsonNode node) {
        String summary = readText(node, "summary");
        if (summary.isEmpty()) {
            throw invalid("The AI summary is empty");
        }
        if (summary.length() > MAX_SUMMARY_LENGTH) {
            throw invalid("The AI summary is too long");
        }
        return summary;
    }

    private static double readConfidence(JsonNode node) {
        JsonNode value = node.get("confidence");
        if (value == null || !value.isNumber()) {
            throw invalid("Field 'confidence' is missing or is not a number");
        }
        double confidence = value.asDouble();
        if (Double.isNaN(confidence) || confidence < 0.0 || confidence > 1.0) {
            throw invalid("Field 'confidence' must be between 0 and 1");
        }
        return confidence;
    }

    private static String readText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || !value.isTextual()) {
            throw invalid("Field '" + field + "' is missing or is not text");
        }
        return value.asText().trim();
    }

    // "Feature request" and "feature-request" both become FEATURE_REQUEST
    private static String normalize(String text) {
        return text.toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
    }

    // Our own message only. We never copy the AI's text into the error.
    private static AiClassificationException invalid(String message) {
        return new AiClassificationException(message, false);
    }
}
