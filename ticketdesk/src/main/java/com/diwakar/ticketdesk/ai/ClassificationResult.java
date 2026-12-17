package com.diwakar.ticketdesk.ai;

import com.diwakar.ticketdesk.entity.Category;
import com.diwakar.ticketdesk.entity.Priority;

// A VALIDATED answer from the AI. If you hold one of these, the values are safe to use.
public class ClassificationResult {

    private final Category category;
    private final Priority priority;
    private final String summary;
    private final double confidence;
    private final String rawResponse;
    private final String modelName;

    public ClassificationResult(Category category, Priority priority, String summary,
                                double confidence, String rawResponse, String modelName) {
        this.category = category;
        this.priority = priority;
        this.summary = summary;
        this.confidence = confidence;
        this.rawResponse = rawResponse;
        this.modelName = modelName;
    }

    public Category getCategory() {
        return category;
    }

    public Priority getPriority() {
        return priority;
    }

    public String getSummary() {
        return summary;
    }

    public double getConfidence() {
        return confidence;
    }

    public String getRawResponse() {
        return rawResponse;
    }

    public String getModelName() {
        return modelName;
    }
}
