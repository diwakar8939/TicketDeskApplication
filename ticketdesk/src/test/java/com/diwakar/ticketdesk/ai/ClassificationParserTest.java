package com.diwakar.ticketdesk.ai;

import com.diwakar.ticketdesk.entity.Category;
import com.diwakar.ticketdesk.entity.Priority;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Plain Java tests: no Spring, no database. We feed in messy "AI answers" and check what comes out.
class ClassificationParserTest {

    private static final String GOOD =
            "{\"category\": \"BILLING\", \"priority\": \"HIGH\", \"summary\": \"Customer was charged twice\", \"confidence\": 0.9}";

    // ---------- answers we accept ----------

    @Test
    void cleanJsonIsParsed() {
        ClassificationResult result = ClassificationParser.parse(GOOD, "test-model");

        assertEquals(Category.BILLING, result.getCategory());
        assertEquals(Priority.HIGH, result.getPriority());
        assertEquals("Customer was charged twice", result.getSummary());
        assertEquals(0.9, result.getConfidence());
        assertEquals("test-model", result.getModelName());
    }

    @Test
    void jsonInsideMarkdownFencesIsParsed() {
        String answer = "```json\n" + GOOD + "\n```";

        ClassificationResult result = ClassificationParser.parse(answer, "m");

        assertEquals(Category.BILLING, result.getCategory());
    }

    @Test
    void extraTextAroundTheJsonIsIgnored() {
        String answer = "Sure! Here is the result: " + GOOD + " Let me know if you need anything else.";

        ClassificationResult result = ClassificationParser.parse(answer, "m");

        assertEquals(Priority.HIGH, result.getPriority());
    }

    @Test
    void categoryAndPriorityAreNormalized() {
        String answer = "{\"category\": \"feature request\", \"priority\": \"high\", \"summary\": \"Wants dark mode\", \"confidence\": 1}";

        ClassificationResult result = ClassificationParser.parse(answer, "m");

        assertEquals(Category.FEATURE_REQUEST, result.getCategory());
        assertEquals(Priority.HIGH, result.getPriority());
        assertEquals(1.0, result.getConfidence());     // a whole number is fine too
    }

    // ---------- answers we reject ----------

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "I am sorry, I cannot help with that.",
            "[1, 2, 3]",
            "{this is not valid json}",
            // unknown category
            "{\"category\": \"WEATHER\", \"priority\": \"HIGH\", \"summary\": \"x\", \"confidence\": 0.9}",
            // the AI is not allowed to choose UNCLASSIFIED
            "{\"category\": \"UNCLASSIFIED\", \"priority\": \"HIGH\", \"summary\": \"x\", \"confidence\": 0.9}",
            // a customer tricked the AI into inventing a value
            "{\"category\": \"ADMIN_OVERRIDE\", \"priority\": \"URGENT\", \"summary\": \"x\", \"confidence\": 0.9}",
            // unknown priority
            "{\"category\": \"BUG\", \"priority\": \"SOMETIMES\", \"summary\": \"x\", \"confidence\": 0.9}",
            // missing fields
            "{\"priority\": \"HIGH\", \"summary\": \"x\", \"confidence\": 0.9}",
            "{\"category\": \"BUG\", \"summary\": \"x\", \"confidence\": 0.9}",
            "{\"category\": \"BUG\", \"priority\": \"HIGH\", \"confidence\": 0.9}",
            "{\"category\": \"BUG\", \"priority\": \"HIGH\", \"summary\": \"x\"}",
            // wrong types
            "{\"category\": 123, \"priority\": \"HIGH\", \"summary\": \"x\", \"confidence\": 0.9}",
            "{\"category\": \"BUG\", \"priority\": \"HIGH\", \"summary\": 5, \"confidence\": 0.9}",
            "{\"category\": \"BUG\", \"priority\": \"HIGH\", \"summary\": \"x\", \"confidence\": \"0.9\"}",
            // empty summary
            "{\"category\": \"BUG\", \"priority\": \"HIGH\", \"summary\": \"  \", \"confidence\": 0.9}",
            // confidence outside 0 to 1
            "{\"category\": \"BUG\", \"priority\": \"HIGH\", \"summary\": \"x\", \"confidence\": 1.5}",
            "{\"category\": \"BUG\", \"priority\": \"HIGH\", \"summary\": \"x\", \"confidence\": -0.1}"
    })
    void badAnswersAreRejectedAndNotRetried(String answer) {
        AiClassificationException exception =
                assertThrows(AiClassificationException.class, () -> ClassificationParser.parse(answer, "m"));

        // The same bad answer would come back again, so it must NOT be marked as retryable
        assertFalse(exception.isRetryable());
    }

    @Test
    void nullAnswerIsRejected() {
        assertThrows(AiClassificationException.class, () -> ClassificationParser.parse(null, "m"));
    }

    @Test
    void tooLongSummaryIsRejected() {
        String longSummary = "x".repeat(ClassificationParser.MAX_SUMMARY_LENGTH + 1);
        String answer = "{\"category\": \"BUG\", \"priority\": \"HIGH\", \"summary\": \"" + longSummary + "\", \"confidence\": 0.9}";

        assertThrows(AiClassificationException.class, () -> ClassificationParser.parse(answer, "m"));
    }

    @Test
    void unclassifiedIsNotOfferedToTheAi() {
        assertFalse(ClassificationParser.allowedCategories().contains(Category.UNCLASSIFIED));
    }
}
