package com.diwakar.ticketdesk.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// Waits until the ticket is REALLY saved (the transaction has committed), then starts the AI work.
// Without AFTER_COMMIT, the background thread could look for a ticket that is not in the database yet.
@Component
public class AiClassificationListener {

    private static final Logger log = LoggerFactory.getLogger(AiClassificationListener.class);

    private final AiClassificationService classificationService;

    public AiClassificationListener(AiClassificationService classificationService) {
        this.classificationService = classificationService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTicketCreated(TicketCreatedEvent event) {
        try {
            classificationService.processAsync(event.classificationId());
        } catch (Exception e) {
            // Whatever goes wrong here (for example the waiting line is full), ticket creation must not fail.
            // The row stays PENDING and the scheduled retry job will pick it up later.
            log.warn("Could not start classification {} now ({}). The retry job will pick it up.",
                    event.classificationId(), e.getClass().getSimpleName());
        }
    }
}
