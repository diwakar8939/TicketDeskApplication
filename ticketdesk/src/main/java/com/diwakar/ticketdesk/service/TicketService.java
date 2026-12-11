package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.AssignTicketRequest;
import com.diwakar.ticketdesk.dto.ChangeStatusRequest;
import com.diwakar.ticketdesk.dto.CreateTicketRequest;
import com.diwakar.ticketdesk.dto.TicketResponse;
import com.diwakar.ticketdesk.dto.UpdateTicketRequest;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.TicketStatus;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.TicketRepository;
import com.diwakar.ticketdesk.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

@Service
public class TicketService {

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;

    public TicketService(TicketRepository ticketRepository,
                         UserRepository userRepository,
                         CurrentUserService currentUserService) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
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
        Ticket ticket = findTicketForUser(id, currentUser);

        if (currentUser.getRole() == Role.AGENT) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Agents cannot edit ticket details");
        }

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

        if (currentUser.getRole() != Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only an admin can delete tickets");
        }

        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found"));

        ticketRepository.delete(ticket);
    }

    // ---------------------------------------------------------------
    // Assign: OPEN -> ASSIGNED
    // ---------------------------------------------------------------
    @Transactional
    public TicketResponse assignTicket(Long id, AssignTicketRequest request) {
        User currentUser = currentUserService.getCurrentUser();
        Ticket ticket = findTicketForUser(id, currentUser);

        // Customers cannot assign tickets
        if (currentUser.getRole() == Role.CUSTOMER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only agents and admins can assign tickets");
        }

        // The workflow rule lives in the enum: only an OPEN ticket can become ASSIGNED
        if (!ticket.getStatus().canMoveTo(TicketStatus.ASSIGNED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only an OPEN ticket can be assigned. This ticket is " + ticket.getStatus());
        }

        // Who gets the ticket?
        User agent;
        if (currentUser.getRole() == Role.AGENT) {
            agent = currentUser;   // an agent can only take a ticket for themselves
        } else {
            // ADMIN: must say which agent
            if (request == null || request.getAgentId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "agentId is required when an admin assigns a ticket");
            }
            agent = userRepository.findById(request.getAgentId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Agent not found"));
            if (agent.getRole() != Role.AGENT) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "That user is not an agent");
            }
        }

        ticket.setAssignedTo(agent);
        ticket.setStatus(TicketStatus.ASSIGNED);

        Ticket saved = ticketRepository.save(ticket);
        return toResponse(saved);
    }

    // ---------------------------------------------------------------
    // Change status: ASSIGNED -> IN_PROGRESS -> RESOLVED -> CLOSED (or back to IN_PROGRESS)
    // ---------------------------------------------------------------
    @Transactional
    public TicketResponse changeStatus(Long id, ChangeStatusRequest request) {
        User currentUser = currentUserService.getCurrentUser();
        Ticket ticket = findTicketForUser(id, currentUser);

        TicketStatus current = ticket.getStatus();
        TicketStatus next = request.getStatus();

        // Rule 1: assigning needs an agent, so it has its own endpoint
        if (next == TicketStatus.ASSIGNED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Use the assign endpoint (PATCH /api/tickets/{id}/assign) to assign a ticket");
        }

        // Rule 2: is this move allowed at all? (the answer comes from the enum)
        if (!current.canMoveTo(next)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot move a ticket from " + current + " to " + next);
        }

        // Rule 3: is THIS user allowed to make the move?
        if (!canChangeStatus(ticket, currentUser)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not allowed to make this change");
        }

        ticket.setStatus(next);

        Ticket saved = ticketRepository.save(ticket);
        return toResponse(saved);
    }

    // ---------------------------------------------------------------
    // Rules
    // ---------------------------------------------------------------

    // Who may move a ticket out of its CURRENT status?
    //   ASSIGNED or IN_PROGRESS -> the assigned agent (or an admin)
    //   RESOLVED                -> the customer who owns the ticket (or an admin)
    private boolean canChangeStatus(Ticket ticket, User user) {
        if (user.getRole() == Role.ADMIN) {
            return true;
        }

        TicketStatus current = ticket.getStatus();

        if (current == TicketStatus.ASSIGNED || current == TicketStatus.IN_PROGRESS) {
            return user.getRole() == Role.AGENT
                    && ticket.getAssignedTo() != null
                    && ticket.getAssignedTo().getId().equals(user.getId());
        }

        // RESOLVED: the customer decides whether it is closed or needs more work
        return user.getRole() == Role.CUSTOMER
                && ticket.getCreatedBy().getId().equals(user.getId());
    }

    // Finds a ticket, but only if the user is allowed to see it (otherwise 404)
    private Ticket findTicketForUser(Long id, User user) {
        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found"));

        if (!canView(ticket, user)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ticket not found");
        }
        return ticket;
    }

    private boolean canView(Ticket ticket, User user) {
        if (user.getRole() == Role.ADMIN) {
            return true;
        }

        if (user.getRole() == Role.AGENT) {
            return ticket.getAssignedTo() == null
                    || ticket.getAssignedTo().getId().equals(user.getId());
        }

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
