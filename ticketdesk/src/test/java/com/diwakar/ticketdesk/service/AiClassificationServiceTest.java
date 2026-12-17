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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// The AI is a FAKE here (a Mockito mock), so we decide exactly what it answers.
// We test what our code does when the AI is good, unsure, invalid, slow or broken.
@ExtendWith(MockitoExtension.class)
class AiClassificationServiceTest {

    @Mock
    private AiClassificationRepository classificationRepository;

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private TicketHistoryService historyService;

    @Mock
    private TicketClassifier classifier;

    @Mock
    private PlatformTransactionManager transactionManager;

    private AiClassificationService service;
    private Ticket ticket;
    private AiClassification classification;

    @BeforeEach
    void setUp() {
        // threshold 0.6, 3 quick tries per run, no waiting between tries, at most 5 runs
        service = new AiClassificationService(classificationRepository, ticketRepository, historyService,
                classifier, transactionManager, 0.6, 3, 0, 5);

        ticket = new Ticket();
        ticket.setId(10L);
        ticket.setTitle("Refund please");
        ticket.setDescription("I was charged twice");

        classification = new AiClassification(ticket);
        classification.setId(1L);

        lenient().when(classificationRepository.findById(1L)).thenReturn(Optional.of(classification));
    }

    private ClassificationResult result(Category category, Priority priority, double confidence) {
        return new ClassificationResult(category, priority, "A short summary", confidence, "{}", "test-model");
    }

    private AiClassificationException temporaryProblem() {
        return new AiClassificationException("timeout", true);
    }

    // ---------- good and unsure answers ----------

    @Test
    void confidentResultIsAppliedToTheTicket() {
        when(classifier.classify("Refund please", "I was charged twice"))
                .thenReturn(result(Category.BILLING, Priority.HIGH, 0.9));

        service.process(1L);

        assertEquals(ClassificationStatus.COMPLETED, classification.getStatus());
        assertTrue(classification.isApplied());
        assertEquals(Category.BILLING, ticket.getCategory());
        assertEquals(Priority.HIGH, ticket.getPriority());
        assertFalse(ticket.isNeedsReview());
        // "isNull()" = no person did it, the system did
        verify(historyService).record(eq(ticket), eq(HistoryAction.AI_CLASSIFIED), anyString(), anyString(), isNull());
    }

    @Test
    void unsureResultIsKeptButNotAppliedAndTheTicketIsFlagged() {
        when(classifier.classify(anyString(), anyString()))
                .thenReturn(result(Category.BILLING, Priority.URGENT, 0.4));

        service.process(1L);

        assertEquals(ClassificationStatus.COMPLETED, classification.getStatus());
        assertEquals(Category.BILLING, classification.getCategory());      // the suggestion is kept
        assertFalse(classification.isApplied());
        assertEquals(Category.UNCLASSIFIED, ticket.getCategory());          // the ticket is untouched
        assertEquals(Priority.MEDIUM, ticket.getPriority());
        assertTrue(ticket.isNeedsReview());
        verify(historyService).record(eq(ticket), eq(HistoryAction.AI_CLASSIFIED), isNull(), anyString(), isNull());
    }

    @Test
    void aHumanDecisionIsNeverOverwritten() {
        ticket.setCategory(Category.BUG);     // a person already chose
        when(classifier.classify(anyString(), anyString()))
                .thenReturn(result(Category.BILLING, Priority.HIGH, 0.95));

        service.process(1L);

        assertEquals(Category.BUG, ticket.getCategory());
        assertFalse(classification.isApplied());
        verify(historyService, never()).record(any(), any(), any(), any(), any());
    }

    // ---------- failures ----------

    @Test
    void invalidAnswerIsNotRetried() {
        when(classifier.classify(anyString(), anyString()))
                .thenThrow(new AiClassificationException("The AI chose an unknown category", false));

        service.process(1L);

        verify(classifier, times(1)).classify(anyString(), anyString());      // tried only once
        assertEquals(ClassificationStatus.FAILED, classification.getStatus());
        assertEquals("The AI chose an unknown category", classification.getFailureReason());
        assertEquals(Category.UNCLASSIFIED, ticket.getCategory());
    }

    @Test
    void temporaryProblemIsRetriedThenFails() {
        when(classifier.classify(anyString(), anyString())).thenThrow(temporaryProblem());

        service.process(1L);

        verify(classifier, times(3)).classify(anyString(), anyString());      // 3 quick tries
        assertEquals(ClassificationStatus.FAILED, classification.getStatus());
        assertEquals(1, classification.getAttempts());                         // but only ONE run counted
        assertFalse(ticket.isNeedsReview());                                   // the retry job will try again later
        verify(historyService, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void temporaryProblemThenSuccessIsCompleted() {
        when(classifier.classify(anyString(), anyString()))
                .thenThrow(temporaryProblem())
                .thenReturn(result(Category.BUG, Priority.HIGH, 0.8));

        service.process(1L);

        verify(classifier, times(2)).classify(anyString(), anyString());
        assertEquals(ClassificationStatus.COMPLETED, classification.getStatus());
        assertEquals(Category.BUG, ticket.getCategory());
    }

    @Test
    void ticketIsFlaggedAndHistoryWrittenWhenTheLastAllowedRunFails() {
        classification.setAttempts(4);      // this will be run number 5 of 5
        when(classifier.classify(anyString(), anyString())).thenThrow(temporaryProblem());

        service.process(1L);

        assertEquals(5, classification.getAttempts());
        assertEquals(ClassificationStatus.FAILED, classification.getStatus());
        assertEquals(Category.UNCLASSIFIED, ticket.getCategory());
        assertTrue(ticket.isNeedsReview());
        verify(historyService).record(eq(ticket), eq(HistoryAction.AI_FAILED), isNull(), anyString(), isNull());
    }

    @Test
    void anUnexpectedErrorNeverEscapes() {
        when(classifier.classify(anyString(), anyString())).thenThrow(new IllegalStateException("boom"));

        service.process(1L);      // must not throw

        assertEquals(ClassificationStatus.FAILED, classification.getStatus());
        assertNotNull(classification.getFailureReason());
        assertTrue(classification.getFailureReason().contains("IllegalStateException"));
    }

    // ---------- things we must NOT do ----------

    @Test
    void aCompletedClassificationIsNotRunAgain() {
        classification.setStatus(ClassificationStatus.COMPLETED);

        service.process(1L);

        verify(classifier, never()).classify(any(), any());
    }

    @Test
    void aClassificationOutOfAttemptsIsNotRunAgain() {
        classification.setStatus(ClassificationStatus.FAILED);
        classification.setAttempts(5);

        service.process(1L);

        verify(classifier, never()).classify(any(), any());
    }
}
