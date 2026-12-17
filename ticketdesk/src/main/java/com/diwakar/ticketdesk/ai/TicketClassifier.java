package com.diwakar.ticketdesk.ai;

// "Something that can classify a ticket."
// The rest of the application only knows THIS interface, never a specific AI provider.
// That means we can swap providers by writing one new class, and use a fake one in tests and demos.
public interface TicketClassifier {

    // Returns a validated result, or throws AiClassificationException.
    ClassificationResult classify(String title, String description);
}
