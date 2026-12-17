package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.ai.AiClassificationException;
import com.diwakar.ticketdesk.ai.ClassificationResult;
import com.diwakar.ticketdesk.ai.TicketClassifier;
import com.diwakar.ticketdesk.entity.AiClassification;
import com.diwakar.ticketdesk.entity.Category;
import com.diwakar.ticketdesk.entity.ClassificationStatus;
import com.diwakar.ticketdesk.entity.HistoryAction;
import com.diwakar.ticketdesk.entity.Priority;
import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.repository.AiClassificationRepository;
import com.diwakar.ticketdesk.repository.TicketRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Locale;

// Does the actual classification work, in the background.
//
// One "run" has THREE steps, and the slow AI call is deliberately NOT inside a database transaction:
//   Step 1 (short transaction): count the attempt and read the ticket text
//   Step 2 (no transaction):    call the AI, with a few quick retries for temporary problems
//   Step 3 (short transaction): save the answer (or the failure), update the ticket, write the history
// If the AI is slow, we are not holding a database connection while we wait.
@Service
public class AiClassificationService {

    private static final Logger log = LoggerFactory.getLogger(AiClassificationService.class);

    private final AiClassificationRepository classificationRepository;
    private final TicketRepository ticketRepository;
    private final TicketHistoryService historyService;
    private final TicketClassifier classifier;
    private final TransactionTemplate transaction;
    private final double confidenceThreshold;
    private final int immediateAttempts;
    private final long retryDelayMs;
    private final int maxRuns;

    public AiClassificationService(AiClassificationRepository classificationRepository,
                                   TicketRepository ticketRepository,
                                   TicketHistoryService historyService,
                                   TicketClassifier classifier,
                                   PlatformTransactionManager transactionManager,
                                   @Value("${app.ai.confidence-threshold:0.6}") double confidenceThreshold,
                                   @Value("${app.ai.retry.immediate-attempts:3}") int immediateAttempts,
                                   @Value("${app.ai.retry.delay-ms:1000}") long retryDelayMs,
                                   @Value("${app.ai.retry.max-runs:5}") int maxRuns) {
        this.classificationRepository = classificationRepository;
        this.ticketRepository = ticketRepository;
        this.historyService = historyService;
        this.classifier = classifier;
        this.confidenceThreshold = confidenceThreshold;
        this.immediateAttempts = immediateAttempts;
        this.retryDelayMs = retryDelayMs;
        this.maxRuns = maxRuns;

        // Each short step gets its OWN new transaction. This also makes it safe to start from
        // an "after commit" listener, where the old transaction is already finished.
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    // The entry point for background work.
    // @Async only works when this method is called from ANOTHER bean (the listener or the retry job).
    @Async("aiTaskExecutor")
    public void processAsync(Long classificationId) {
        process(classificationId);
    }

    // Runs one classification from start to finish. It never throws: a problem here must not hurt anyone.
    public void process(Long classificationId) {
        try {
            // Step 1
            Input input = transaction.execute(status -> startRun(classificationId));
            if (input == null) {
                return;     // nothing to do (deleted, already completed, or out of attempts)
            }

            // Step 2 (no database transaction while we wait for the AI)
            Outcome outcome = callClassifierWithRetry(input);

            // Step 3
            transaction.executeWithoutResult(status -> finishRun(classificationId, outcome));

        } catch (Exception e) {
            // Log only the id and the type of problem, never the ticket text
            log.error("Classification {} could not be processed ({})", classificationId, e.getClass().getSimpleName());
        }
    }

    // ---------------------------------------------------------------
    // Step 1
    // ---------------------------------------------------------------
    private Input startRun(Long classificationId) {
        AiClassification classification = classificationRepository.findById(classificationId).orElse(null);
        if (classification == null) {
            return null;
        }
        if (classification.getStatus() == ClassificationStatus.COMPLETED) {
            return null;
        }
        if (classification.getAttempts() >= maxRuns) {
            return null;
        }

        classification.setAttempts(classification.getAttempts() + 1);
        classification.setStatus(ClassificationStatus.PENDING);
        classificationRepository.save(classification);     // also refreshes updatedAt, so the retry job leaves it alone

        Ticket ticket = classification.getTicket();
        return new Input(ticket.getTitle(), ticket.getDescription());
    }

    // ---------------------------------------------------------------
    // Step 2
    // ---------------------------------------------------------------
    private Outcome callClassifierWithRetry(Input input) {
        String lastProblem = "Unknown problem";

        for (int attempt = 1; attempt <= immediateAttempts; attempt++) {
            try {
                ClassificationResult result = classifier.classify(input.title(), input.description());
                return new Outcome(result, null);

            } catch (AiClassificationException e) {
                lastProblem = e.getMessage();
                // Only temporary problems (timeouts, rate limits) are worth another quick try.
                // An invalid answer would most likely be invalid again.
                if (!e.isRetryable() || attempt == immediateAttempts) {
                    break;
                }
                pause(retryDelayMs * attempt);

            } catch (RuntimeException e) {
                lastProblem = "Unexpected problem: " + e.getClass().getSimpleName();
                break;
            }
        }
        return new Outcome(null, lastProblem);
    }

    private void pause(long milliseconds) {
        if (milliseconds <= 0) {
            return;
        }
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---------------------------------------------------------------
    // Step 3
    // ---------------------------------------------------------------
    private void finishRun(Long classificationId, Outcome outcome) {
        AiClassification classification = classificationRepository.findById(classificationId).orElse(null);
        if (classification == null) {
            return;     // the ticket was deleted while we were waiting for the AI
        }

        Ticket ticket = classification.getTicket();

        if (outcome.result() == null) {
            markFailed(classification, ticket, outcome.problem());
        } else {
            markCompleted(classification, ticket, outcome.result());
        }
    }

    private void markCompleted(AiClassification classification, Ticket ticket, ClassificationResult result) {
        // Always keep what the AI suggested
        classification.setCategory(result.getCategory());
        classification.setPriority(result.getPriority());
        classification.setSummary(result.getSummary());
        classification.setConfidence(result.getConfidence());
        classification.setModelName(result.getModelName());
        classification.setRawResponse(shorten(result.getRawResponse(), 4000));
        classification.setStatus(ClassificationStatus.COMPLETED);
        classification.setFailureReason(null);
        classification.setApplied(false);

        boolean someoneAlreadyDecided = ticket.getCategory() != Category.UNCLASSIFIED;
        boolean confident = result.getConfidence() >= confidenceThreshold;

        if (someoneAlreadyDecided) {
            // A human already chose a category (the override flow in Week 4). Never overwrite a human.

        } else if (confident) {
            String before = describe(ticket.getCategory(), ticket.getPriority());

            ticket.setCategory(result.getCategory());
            ticket.setPriority(result.getPriority());
            ticket.setNeedsReview(false);
            ticketRepository.save(ticket);
            classification.setApplied(true);

            historyService.record(ticket, HistoryAction.AI_CLASSIFIED, before,
                    describe(result.getCategory(), result.getPriority()) + " (confidence " + format(result.getConfidence()) + ")",
                    null);      // null = performed by the system

        } else {
            // Not sure enough: keep the suggestion, but ask a human to decide
            ticket.setNeedsReview(true);
            ticketRepository.save(ticket);

            historyService.record(ticket, HistoryAction.AI_CLASSIFIED, null,
                    "Suggestion NOT applied, confidence " + format(result.getConfidence()) + " is below "
                            + format(confidenceThreshold) + ": " + describe(result.getCategory(), result.getPriority()),
                    null);
        }

        classificationRepository.save(classification);
    }

    private void markFailed(AiClassification classification, Ticket ticket, String problem) {
        classification.setStatus(ClassificationStatus.FAILED);
        classification.setFailureReason(shorten(problem, 500));
        classificationRepository.save(classification);

        log.warn("Classification {} failed (attempt {} of {}): {}",
                classification.getId(), classification.getAttempts(), maxRuns, problem);

        // Out of attempts: the ticket stays UNCLASSIFIED, a human is asked to triage it, and the history says so
        if (classification.getAttempts() >= maxRuns) {
            ticket.setNeedsReview(true);
            ticketRepository.save(ticket);

            historyService.record(ticket, HistoryAction.AI_FAILED, null,
                    "Gave up after " + classification.getAttempts() + " attempts: " + problem, null);
        }
    }

    // ---------------------------------------------------------------
    // Small helpers
    // ---------------------------------------------------------------
    private String describe(Category category, Priority priority) {
        return "category=" + category + ", priority=" + priority;
    }

    private String format(double number) {
        return String.format(Locale.ROOT, "%.2f", number);
    }

    private String shorten(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength - 3) + "...";
    }

    // Small private holders for passing values between the three steps
    private record Input(String title, String description) {
    }

    private record Outcome(ClassificationResult result, String problem) {
    }
}
