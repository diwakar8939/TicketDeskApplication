package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.AssignTicketRequest;
import com.diwakar.ticketdesk.dto.ChangeStatusRequest;
import com.diwakar.ticketdesk.dto.TicketResponse;
import com.diwakar.ticketdesk.dto.UpdateTicketRequest;
import com.diwakar.ticketdesk.entity.HistoryAction;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.TicketStatus;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.exception.InvalidStatusTransitionException;
import com.diwakar.ticketdesk.exception.TicketNotFoundException;
import com.diwakar.ticketdesk.repository.TicketRepository;
import com.diwakar.ticketdesk.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Tests the business rules of TicketService with FAKE repositories (no database).
@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private TicketHistoryService historyService;

    @InjectMocks
    private TicketService ticketService;

    // ---------- helpers ----------

    private User user(Long id, String name, Role role) {
        User user = new User();
        user.setId(id);
        user.setName(name);
        user.setEmail(name.toLowerCase() + "@example.com");
        user.setRole(role);
        return user;
    }

    private Ticket ticket(Long id, User owner, TicketStatus status, User assignedTo) {
        Ticket ticket = new Ticket();
        ticket.setId(id);
        ticket.setTitle("Title");
        ticket.setDescription("Description");
        ticket.setCreatedBy(owner);
        ticket.setStatus(status);
        ticket.setAssignedTo(assignedTo);
        return ticket;
    }

    private ChangeStatusRequest statusRequest(TicketStatus status) {
        ChangeStatusRequest request = new ChangeStatusRequest();
        request.setStatus(status);
        return request;
    }

    private UpdateTicketRequest updateRequest() {
        UpdateTicketRequest request = new UpdateTicketRequest();
        request.setTitle("New title");
        request.setDescription("New description");
        return request;
    }

    // ---------- who can see a ticket ----------

    @Test
    void customerCanViewOwnTicket() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        Ticket ticket = ticket(10L, customer, TicketStatus.OPEN, null);
        when(currentUserService.getCurrentUser()).thenReturn(customer);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        TicketResponse response = ticketService.getTicket(10L);

        assertEquals(10L, response.getId());
    }

    @Test
    void customerCannotViewAnotherCustomersTicket() {
        User owner = user(1L, "Owner", Role.CUSTOMER);
        User stranger = user(2L, "Stranger", Role.CUSTOMER);
        Ticket ticket = ticket(10L, owner, TicketStatus.OPEN, null);
        when(currentUserService.getCurrentUser()).thenReturn(stranger);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        assertThrows(TicketNotFoundException.class, () -> ticketService.getTicket(10L));
    }

    @Test
    void agentCannotViewTicketAssignedToAnotherAgent() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User agentOne = user(3L, "AgentOne", Role.AGENT);
        User agentTwo = user(4L, "AgentTwo", Role.AGENT);
        Ticket ticket = ticket(10L, customer, TicketStatus.ASSIGNED, agentOne);
        when(currentUserService.getCurrentUser()).thenReturn(agentTwo);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        assertThrows(TicketNotFoundException.class, () -> ticketService.getTicket(10L));
    }

    @Test
    void agentCanViewUnassignedTicket() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User agent = user(3L, "Agent", Role.AGENT);
        Ticket ticket = ticket(10L, customer, TicketStatus.OPEN, null);
        when(currentUserService.getCurrentUser()).thenReturn(agent);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        TicketResponse response = ticketService.getTicket(10L);

        assertEquals(10L, response.getId());
    }

    // ---------- editing and deleting ----------

    @Test
    void customerCanEditOwnOpenTicketAndHistoryIsRecorded() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        Ticket ticket = ticket(10L, customer, TicketStatus.OPEN, null);
        when(currentUserService.getCurrentUser()).thenReturn(customer);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TicketResponse response = ticketService.updateTicket(10L, updateRequest());

        assertEquals("New title", response.getTitle());
        verify(historyService).record(eq(ticket), eq(HistoryAction.EDITED), anyString(), anyString(), eq(customer));
    }

    @Test
    void customerCannotEditTicketAfterItIsAssigned() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User agent = user(3L, "Agent", Role.AGENT);
        Ticket ticket = ticket(10L, customer, TicketStatus.ASSIGNED, agent);
        when(currentUserService.getCurrentUser()).thenReturn(customer);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        ResponseStatusException exception =
                assertThrows(ResponseStatusException.class, () -> ticketService.updateTicket(10L, updateRequest()));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }

    @Test
    void agentCannotEditTicketDetails() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User agent = user(3L, "Agent", Role.AGENT);
        Ticket ticket = ticket(10L, customer, TicketStatus.OPEN, null);
        when(currentUserService.getCurrentUser()).thenReturn(agent);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        ResponseStatusException exception =
                assertThrows(ResponseStatusException.class, () -> ticketService.updateTicket(10L, updateRequest()));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }

    @Test
    void onlyAdminCanDeleteTickets() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        when(currentUserService.getCurrentUser()).thenReturn(customer);

        ResponseStatusException exception =
                assertThrows(ResponseStatusException.class, () -> ticketService.deleteTicket(10L));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(ticketRepository, never()).delete(any(Ticket.class));
    }

    // ---------- assigning ----------

    @Test
    void agentAssignsOpenTicketToThemselves() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User agent = user(3L, "Agent", Role.AGENT);
        Ticket ticket = ticket(10L, customer, TicketStatus.OPEN, null);
        when(currentUserService.getCurrentUser()).thenReturn(agent);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TicketResponse response = ticketService.assignTicket(10L, new AssignTicketRequest());

        assertEquals(TicketStatus.ASSIGNED, response.getStatus());
        assertEquals("agent@example.com", response.getAssignedToEmail());
        verify(historyService).record(eq(ticket), eq(HistoryAction.ASSIGNED), isNull(), eq("agent@example.com"), eq(agent));
    }

    @Test
    void customerCannotAssignTickets() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        Ticket ticket = ticket(10L, customer, TicketStatus.OPEN, null);
        when(currentUserService.getCurrentUser()).thenReturn(customer);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        ResponseStatusException exception =
                assertThrows(ResponseStatusException.class, () -> ticketService.assignTicket(10L, null));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(historyService, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void ticketThatIsNotOpenCannotBeAssignedAgain() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User agent = user(3L, "Agent", Role.AGENT);
        Ticket ticket = ticket(10L, customer, TicketStatus.ASSIGNED, agent);
        when(currentUserService.getCurrentUser()).thenReturn(agent);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        assertThrows(InvalidStatusTransitionException.class, () -> ticketService.assignTicket(10L, null));
    }

    // ---------- changing status ----------

    @Test
    void assignedAgentCanStartWorkAndHistoryIsRecorded() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User agent = user(3L, "Agent", Role.AGENT);
        Ticket ticket = ticket(10L, customer, TicketStatus.ASSIGNED, agent);
        when(currentUserService.getCurrentUser()).thenReturn(agent);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TicketResponse response = ticketService.changeStatus(10L, statusRequest(TicketStatus.IN_PROGRESS));

        assertEquals(TicketStatus.IN_PROGRESS, response.getStatus());
        verify(historyService).record(eq(ticket), eq(HistoryAction.STATUS_CHANGED),
                eq("ASSIGNED"), eq("IN_PROGRESS"), eq(agent));
    }

    @Test
    void customerCannotStartWork() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User agent = user(3L, "Agent", Role.AGENT);
        Ticket ticket = ticket(10L, customer, TicketStatus.ASSIGNED, agent);
        when(currentUserService.getCurrentUser()).thenReturn(customer);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> ticketService.changeStatus(10L, statusRequest(TicketStatus.IN_PROGRESS)));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        verify(historyService, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void customerCanCloseResolvedTicket() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User agent = user(3L, "Agent", Role.AGENT);
        Ticket ticket = ticket(10L, customer, TicketStatus.RESOLVED, agent);
        when(currentUserService.getCurrentUser()).thenReturn(customer);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));
        when(ticketRepository.save(any(Ticket.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TicketResponse response = ticketService.changeStatus(10L, statusRequest(TicketStatus.CLOSED));

        assertEquals(TicketStatus.CLOSED, response.getStatus());
    }

    @Test
    void agentCannotCloseResolvedTicket() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User agent = user(3L, "Agent", Role.AGENT);
        Ticket ticket = ticket(10L, customer, TicketStatus.RESOLVED, agent);
        when(currentUserService.getCurrentUser()).thenReturn(agent);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> ticketService.changeStatus(10L, statusRequest(TicketStatus.CLOSED)));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }

    @Test
    void invalidMoveIsRejectedEvenForAdmin() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User admin = user(9L, "Admin", Role.ADMIN);
        Ticket ticket = ticket(10L, customer, TicketStatus.OPEN, null);
        when(currentUserService.getCurrentUser()).thenReturn(admin);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        assertThrows(InvalidStatusTransitionException.class,
                () -> ticketService.changeStatus(10L, statusRequest(TicketStatus.CLOSED)));
    }

    @Test
    void assignedStatusCannotBeSetThroughTheStatusEndpoint() {
        User customer = user(1L, "Customer", Role.CUSTOMER);
        User admin = user(9L, "Admin", Role.ADMIN);
        Ticket ticket = ticket(10L, customer, TicketStatus.OPEN, null);
        when(currentUserService.getCurrentUser()).thenReturn(admin);
        when(ticketRepository.findById(10L)).thenReturn(Optional.of(ticket));

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> ticketService.changeStatus(10L, statusRequest(TicketStatus.ASSIGNED)));

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
    }
}
