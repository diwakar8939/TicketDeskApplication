package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.CreateTicketRequest;
import com.diwakar.ticketdesk.dto.TicketResponse;
import com.diwakar.ticketdesk.dto.UpdateTicketRequest;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.TicketStatus;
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

    // ---------------------------------------------------------------
    // Create
    // ---------------------------------------------------------------
    @Transactional
    public TicketResponse createTicket(CreateTicketRequest request) {
        User currentUser = currentUserService.getCurrentUser();

        Ticket ticket = new Ticket();
        ticket.setTitle(request.getTitle().trim());
        ticket.setDescription(request.getDescription().trim());
        ticket.setCreatedBy(currentUser);

        Ticket saved = ticketRepository.save(ticket);
        return toResponse(saved);
    }

    // ---------------------------------------------------------------
    // Read
    // ---------------------------------------------------------------
    @Transactional(readOnly = true)
    public TicketResponse getTicket(Long id) {
        User currentUser = currentUserService.getCurrentUser();

        // Returns the ticket only if this user is allowed to see it, otherwise 404
        Ticket ticket = findTicketForUser(id, currentUser);

        return toResponse(ticket);
    }

    @Transactional(readOnly = true)
    public List<TicketResponse> getTickets() {
        User currentUser = currentUserService.getCurrentUser();

        List<Ticket> tickets;
        if (currentUser.getRole() == Role.ADMIN) {
            tickets = ticketRepository.findAllByOrderByCreatedAtDesc();
        } else if (currentUser.getRole() == Role.AGENT) {
            tickets = ticketRepository.findByAssignedToOrAssignedToIsNullOrderByCreatedAtDesc(currentUser);
        } else {
            tickets = ticketRepository.findByCreatedByOrderByCreatedAtDesc(currentUser);
        }

        List<TicketResponse> responses = new ArrayList<>();
        for (Ticket ticket : tickets) {
            responses.add(toResponse(ticket));
        }
        return responses;
    }

    // ---------------------------------------------------------------
    // Edit (title and description only)
    // ---------------------------------------------------------------
    @Transactional
    public TicketResponse updateTicket(Long id, UpdateTicketRequest request) {
        User currentUser = currentUserService.getCurrentUser();

        // A customer who does not own this ticket gets 404 here, so they never reach the checks below
        Ticket ticket = findTicketForUser(id, currentUser);

        // Agents work on tickets, they do not rewrite what the customer wrote
        if (currentUser.getRole() == Role.AGENT) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Agents cannot edit ticket details");
        }

        // A customer may edit only while the ticket is still OPEN (admins can always edit)
        if (currentUser.getRole() == Role.CUSTOMER && ticket.getStatus() != TicketStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A ticket can only be edited while it is OPEN");
        }

        ticket.setTitle(request.getTitle().trim());
        ticket.setDescription(request.getDescription().trim());

        Ticket saved = ticketRepository.save(ticket);
        return toResponse(saved);
    }

    // ---------------------------------------------------------------
    // Delete (admin only)
    // ---------------------------------------------------------------
    @Transactional
    public void deleteTicket(Long id) {
        User currentUser = currentUserService.getCurrentUser();

        // SecurityConfig already blocks non-admins. This second check protects us if that rule is ever changed.
        if (currentUser.getRole() != Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only an admin can delete tickets");
        }

        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found"));

        ticketRepository.delete(ticket);
    }

    // ---------------------------------------------------------------
    // Access rules (all in one place)
    // ---------------------------------------------------------------

    // Finds a ticket, but only if the user is allowed to see it.
    // "Does not exist" and "not yours" give the SAME 404 message,
    // so a customer cannot learn which ticket ids exist by guessing.
    private Ticket findTicketForUser(Long id, User user) {
        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found"));

        if (!canView(ticket, user)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found");
        }
        return ticket;
    }

    // The same rules the list endpoint uses
    private boolean canView(Ticket ticket, User user) {
        if (user.getRole() == Role.ADMIN) {
            return true;
        }

        if (user.getRole() == Role.AGENT) {
            // assigned to this agent, or not assigned to anyone yet
            return ticket.getAssignedTo() == null
                    || ticket.getAssignedTo().getId().equals(user.getId());
        }

        // Customer: only their own tickets
        return ticket.getCreatedBy().getId().equals(user.getId());
    }

    // ---------------------------------------------------------------
    // Mapping
    // ---------------------------------------------------------------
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

        if (ticket.getAssignedTo() != null) {
            response.setAssignedToName(ticket.getAssignedTo().getName());
            response.setAssignedToEmail(ticket.getAssignedTo().getEmail());
        }
        return response;
    }
}
