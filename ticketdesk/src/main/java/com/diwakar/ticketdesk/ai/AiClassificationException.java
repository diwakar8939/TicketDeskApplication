package com.diwakar.ticketdesk.ai;

// Thrown when the AI could not give us a usable answer.
// "retryable" tells the caller if trying again can help:
//   true  = temporary problem (timeout, rate limit, server error)
//   false = trying again with the same input will most likely fail the same way (invalid answer, bad request)
public class AiClassificationException extends RuntimeException {

    private final boolean retryable;

    public AiClassificationException(String message, boolean retryable) {
        super(message);
        this.retryable = retryable;
    }

    public boolean isRetryable() {
        return retryable;
    }
}
