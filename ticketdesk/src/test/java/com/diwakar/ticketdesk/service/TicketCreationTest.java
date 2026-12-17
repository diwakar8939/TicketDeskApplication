package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.CreateTicketRequest;
import com.diwakar.ticketdesk.dto.TicketResponse;
import com.diwakar.ticketdesk.entity.AiClassification;
import com.diwakar.ticketdesk.entity.Category;
import com.diwakar.ticketdesk.entity.ClassificationStatus;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.TicketStatus;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.AiClassificationRepository;
import com.diwakar.ticketdesk.repository.TicketRepository;
import com.diwakar.ticketdesk.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Creating a ticket must NOT wait for the AI. It only leaves a PENDING note and announces the new ticket.
@ExtendWith(MockitoExtension.class)
class TicketCreationTest {

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private TicketHistoryService historyService;

    @Mock
    private AiClassificationRepository classificationRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private TicketService ticketService;

    @Test
    void newTicketIsUnclassifiedAndWaitsForTheAi() {
        User customer = new User();
        customer.setId(1L);
        customer.setName("Customer");
        customer.setEmail("customer@example.com");
        customer.setRole(Role.CUSTOMER);

        when(currentUserService.getCurrentUser()).thenReturn(customer);
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> {
            Ticket ticket = invocation.getArgument(0);
            ticket.setId(10L);
            return ticket;
        });
        when(classificationRepository.save(any(AiClassification.class))).thenAnswer(invocation -> {
            AiClassification classification = invocation.getArgument(0);
            classification.setId(100L);
            return classification;
        });

        CreateTicketRequest request = new CreateTicketRequest();
        request.setTitle("Refund please");
        request.setDescription("I was charged twice");

        TicketResponse response = ticketService.createTicket(request);

        // The customer gets an immediate answer: not classified yet
        assertEquals(TicketStatus.OPEN, response.getStatus());
        assertEquals(Category.UNCLASSIFIED, response.getCategory());
        assertFalse(response.isNeedsReview());

        // A PENDING classification was saved...
        ArgumentCaptor<AiClassification> classificationCaptor = ArgumentCaptor.forClass(AiClassification.class);
        verify(classificationRepository).save(classificationCaptor.capture());
        assertEquals(ClassificationStatus.PENDING, classificationCaptor.getValue().getStatus());

        // ...and the "ticket created" event was published with its id
        ArgumentCaptor<TicketCreatedEvent> eventCaptor = ArgumentCaptor.forClass(TicketCreatedEvent.class);
        verify(eventPublisher).publishEvent(eventCaptor.capture());
        assertEquals(100L, eventCaptor.getValue().classificationId());
    }
}
