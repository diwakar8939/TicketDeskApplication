package com.diwakar.ticketdesk.ai;

import com.diwakar.ticketdesk.entity.Category;
import com.diwakar.ticketdesk.entity.Priority;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Locale;

// A simple rule-based "AI" that needs no internet and no API key.
// It is the DEFAULT (app.ai.provider=fake), so the whole project runs and can be demoed for free.
//
// Demo triggers: put [ai-down] in a ticket to pretend the AI is down (temporary failure),
//                put [ai-invalid] to pretend the AI sent a bad answer (permanent failure).
@Component
@ConditionalOnProperty(name = "app.ai.provider", havingValue = "fake", matchIfMissing = true)
public class FakeTicketClassifier implements TicketClassifier {

    @Override
    public ClassificationResult classify(String title, String description) {
        String text = (title + " " + description).toLowerCase(Locale.ROOT);

        if (text.contains("[ai-down]")) {
            throw new AiClassificationException("The fake AI is pretending to be down", true);
        }
        if (text.contains("[ai-invalid]")) {
            throw new AiClassificationException("The fake AI returned an invalid answer", false);
        }

        // Category: the first rule that matches wins. No match = GENERAL with LOW confidence.
        Category category = Category.GENERAL;
        double confidence = 0.4;
        if (containsAny(text, "refund", "invoice", "charge", "payment", "billing")) {
            category = Category.BILLING;
            confidence = 0.85;
        } else if (containsAny(text, "password", "login", "log in", "sign in", "locked", "account")) {
            category = Category.ACCOUNT;
            confidence = 0.85;
        } else if (containsAny(text, "error", "crash", "bug", "broken", "exception", "not working")) {
            category = Category.BUG;
            confidence = 0.85;
        } else if (containsAny(text, "feature", "suggest", "would be nice", "wish")) {
            category = Category.FEATURE_REQUEST;
            confidence = 0.8;
        }

        Priority priority = Priority.MEDIUM;
        if (containsAny(text, "urgent", "asap", "outage", "production down", "data loss")) {
            priority = Priority.URGENT;
        } else if (containsAny(text, "cannot", "can't", "crash", "error", "broken")) {
            priority = Priority.HIGH;
        } else if (containsAny(text, "question", "how do i", "how to")) {
            priority = Priority.LOW;
        }

        String summary = title.length() > 100 ? title.substring(0, 100) : title;

        return new ClassificationResult(category, priority, summary, confidence, "{fake answer}", "fake-rule-based");
    }

    private boolean containsAny(String text, String... words) {
        for (String word : words) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }
}
