package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.AssignTicketRequest;
import com.diwakar.ticketdesk.dto.ChangeStatusRequest;
import com.diwakar.ticketdesk.dto.CreateTicketRequest;
import com.diwakar.ticketdesk.dto.HistoryResponse;
import com.diwakar.ticketdesk.dto.PagedResponse;
import com.diwakar.ticketdesk.dto.TicketResponse;
import com.diwakar.ticketdesk.dto.UpdateTicketRequest;
import com.diwakar.ticketdesk.entity.Category;
import com.diwakar.ticketdesk.entity.HistoryAction;
import com.diwakar.ticketdesk.entity.Priority;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.TicketStatus;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.exception.InvalidStatusTransitionException;
import com.diwakar.ticketdesk.exception.TicketNotFoundException;
import com.diwakar.ticketdesk.repository.TicketRepository;
import com.diwakar.ticketdesk.repository.TicketSpecifications;
import com.diwakar.ticketdesk.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

@Service
public class TicketService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final List<String> SORTABLE_FIELDS = List.of("createdAt", "updatedAt", "title");

    private final TicketRepository ticketRepository;
    private final UserRepository userRepository;
    private final CurrentUserService currentUserService;
    private final TicketHistoryService historyService;

    public TicketService(TicketRepository ticketRepository,
                         UserRepository userRepository,
                         CurrentUserService currentUserService,
                         TicketHistoryService historyService) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.currentUserService = currentUserService;
        this.historyService = historyService;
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

        // History is written in the SAME transaction as the ticket
        historyService.record(saved, HistoryAction.CREATED, null, saved.getTitle(), currentUser);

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

    // The list: filtered, sorted and split into pages.
    @Transactional(readOnly = true)
    public PagedResponse<TicketResponse> getTickets(TicketStatus status,
                                                    Priority priority,
                                                    Category category,
                                                    int page,
                                                    int size,
                                                    String sortBy,
                                                    String direction) {
        User currentUser = currentUserService.getCurrentUser();

        // Only allow sorting by fields we have chosen (never trust a field name from the client)
        if (!SORTABLE_FIELDS.contains(sortBy)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "sortBy must be one of: " + String.join(", ", SORTABLE_FIELDS));
        }

        // Keep the page numbers sensible: page >= 0 and 1 <= size <= 50
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        Sort.Direction sortDirection = "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC;
        // The extra "id" sort keeps the order stable when two tickets have the same createdAt
        Sort sort = Sort.by(sortDirection, sortBy).and(Sort.by(Sort.Direction.ASC, "id"));
        Pageable pageable = PageRequest.of(safePage, safeSize, sort);

        // Snap the conditions together: "what I may see" AND each filter that was given
        Specification<Ticket> spec = Specification.where(TicketSpecifications.visibleTo(currentUser))
                .and(TicketSpecifications.hasStatus(status))
                .and(TicketSpecifications.hasPriority(priority))
                .and(TicketSpecifications.hasCategory(category));

        Page<Ticket> result = ticketRepository.findAll(spec, pageable);

        List<TicketResponse> content = new ArrayList<>();
        for (Ticket ticket : result.getContent()) {
            content.add(toResponse(ticket));
        }

        return new PagedResponse<>(content,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages(),
                result.isLast());
    }

    // The timeline of a ticket. Visible to everyone who is allowed to see the ticket itself.
    @Transactional(readOnly = true)
    public List<HistoryResponse> getHistory(Long id) {
        User currentUser = currentUserService.getCurrentUser();
        Ticket ticket = findTicketForUser(id, currentUser);
        return historyService.getHistory(ticket);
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

        String oldText = describe(ticket);   // remember what it looked like BEFORE the change

        ticket.setTitle(request.getTitle().trim());
        ticket.setDescription(request.getDescription().trim());

        String newText = describe(ticket);

        Ticket saved = ticketRepository.save(ticket);

        // Only log it if something really changed
        if (!oldText.equals(newText)) {
            historyService.record(saved, HistoryAction.EDITED, oldText, newText, currentUser);
        }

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
                .orElseThrow(TicketNotFoundException::new);

        // History rows point at the ticket, so they must go first
        historyService.deleteHistory(ticket);
        ticketRepository.delete(ticket);
    }

    // ---------------------------------------------------------------
    // Assign: OPEN -> ASSIGNED
    // ---------------------------------------------------------------
    @Transactional
    public TicketResponse assignTicket(Long id, AssignTicketRequest request) {
        User currentUser = currentUserService.getCurrentUser();
        Ticket ticket = findTicketForUser(id, currentUser);

        if (currentUser.getRole() == Role.CUSTOMER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only agents and admins can assign tickets");
        }

        // The workflow rule lives in the enum
        if (!ticket.getStatus().canMoveTo(TicketStatus.ASSIGNED)) {
            throw new InvalidStatusTransitionException(ticket.getStatus(), TicketStatus.ASSIGNED);
        }

        User agent;
        if (currentUser.getRole() == Role.AGENT) {
            agent = currentUser;
        } else {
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
        historyService.record(saved, HistoryAction.ASSIGNED, null, agent.getEmail(), currentUser);

        return toResponse(saved);
    }

    // ---------------------------------------------------------------
    // Change status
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

        // Rule 2: is this move allowed at all? (the enum decides)
        if (!current.canMoveTo(next)) {
            throw new InvalidStatusTransitionException(current, next);
        }

        // Rule 3: is THIS user allowed to make the move?
        if (!canChangeStatus(ticket, currentUser)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not allowed to make this change");
        }

        ticket.setStatus(next);

        Ticket saved = ticketRepository.save(ticket);
        historyService.record(saved, HistoryAction.STATUS_CHANGED, current.name(), next.name(), currentUser);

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

        return user.getRole() == Role.CUSTOMER
                && ticket.getCreatedBy().getId().equals(user.getId());
    }

    // Finds a ticket, but only if the user is allowed to see it (otherwise 404)
    private Ticket findTicketForUser(Long id, User user) {
        Ticket ticket = ticketRepository.findById(id)
                .orElseThrow(TicketNotFoundException::new);

        if (!canView(ticket, user)) {
            throw new TicketNotFoundException();
        }
        return ticket;
    }

    // Same rules as TicketSpecifications.visibleTo. If you change one, change the other.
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

    private String describe(Ticket ticket) {
        return "Title: " + ticket.getTitle() + " | Description: " + ticket.getDescription();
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
