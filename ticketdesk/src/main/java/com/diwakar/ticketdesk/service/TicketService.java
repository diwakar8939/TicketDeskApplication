package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.CreateTicketRequest;
import com.diwakar.ticketdesk.dto.TicketResponse;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.TicketRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

@Service
public class TicketService {

    private final TicketRepository ticketRepository;
    private final CurrentUserService currentUserService;

    public TicketService(TicketRepository ticketRepository, CurrentUserService currentUserService) {
        this.ticketRepository = ticketRepository;
        this.currentUserService = currentUserService;
    }

    // Create a ticket. The owner comes from the login token, NEVER from the request body.
    @Transactional
    public TicketResponse createTicket(CreateTicketRequest request) {
        User currentUser = currentUserService.getCurrentUser();

        Ticket ticket = new Ticket();
        ticket.setTitle(request.getTitle().trim());
        ticket.setDescription(request.getDescription().trim());
        ticket.setCreatedBy(currentUser);
        // status = OPEN, priority = MEDIUM, category = GENERAL are already set inside Ticket

        Ticket saved = ticketRepository.save(ticket);
        return toResponse(saved);
    }

    // Read one ticket.
    // @Transactional keeps the database session open until we finish building the response.
    // Without it, reading ticket.getCreatedBy() would crash with LazyInitializationException.
    @Transactional(readOnly = true)
    public TicketResponse getTicket(Long id) {
        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found"));

        // TODO Day 3: check that the current user is allowed to see this ticket.
        // Until then, ANY logged-in user can read ANY ticket by guessing the id.

        return toResponse(ticket);
    }

    // The list depends on who is asking
    @Transactional(readOnly = true)
    public List<TicketResponse> getTickets() {
        User currentUser = currentUserService.getCurrentUser();

        List<Ticket> tickets;
        if (currentUser.getRole() == Role.ADMIN) {
            tickets = ticketRepository.findAllByOrderByCreatedAtDesc();
        } else if (currentUser.getRole() == Role.AGENT) {
            // tickets assigned to this agent, plus tickets nobody has taken yet
            tickets = ticketRepository.findByAssignedToOrAssignedToIsNullOrderByCreatedAtDesc(currentUser);
        } else {
            // customers see only their own tickets
            tickets = ticketRepository.findByCreatedByOrderByCreatedAtDesc(currentUser);
        }

        List<TicketResponse> responses = new ArrayList<>();
        for (Ticket ticket : tickets) {
            responses.add(toResponse(ticket));
        }
        return responses;
    }

    // Copies the safe fields from Ticket to TicketResponse
    private TicketResponse toResponse(Ticket ticket) {
        TicketResponse response = new TicketResponse();
        response.setId(ticket.getId());
        response.setTitle(ticket.getTitle());
        response.setDescription(ticket.getDescription());
        response.setStatus(ticket.getStatus());
        response.setPriority(ticket.getPriority());
        response.setCategory(ticket.getCategory());
        response.setCreatedAt(ticket.getCreatedAt());
        response.setUpdatedAt(ticket.getUpdatedAt());

        response.setCreatedByName(ticket.getCreatedBy().getName());
        response.setCreatedByEmail(ticket.getCreatedBy().getEmail());

        // assignedTo can be null, so check first
        if (ticket.getAssignedTo() != null) {
            response.setAssignedToName(ticket.getAssignedTo().getName());
            response.setAssignedToEmail(ticket.getAssignedTo().getEmail());
        }
        return response;
    }
}
