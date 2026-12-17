package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.AiClassificationResponse;
import com.diwakar.ticketdesk.dto.AssignTicketRequest;
import com.diwakar.ticketdesk.dto.ChangeStatusRequest;
import com.diwakar.ticketdesk.dto.CreateTicketRequest;
import com.diwakar.ticketdesk.dto.HistoryResponse;
import com.diwakar.ticketdesk.dto.PagedResponse;
import com.diwakar.ticketdesk.dto.TicketResponse;
import com.diwakar.ticketdesk.dto.UpdateTicketRequest;
import com.diwakar.ticketdesk.entity.AiClassification;
import com.diwakar.ticketdesk.entity.Category;
import com.diwakar.ticketdesk.entity.HistoryAction;
import com.diwakar.ticketdesk.entity.Priority;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.TicketStatus;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.exception.InvalidStatusTransitionException;
import com.diwakar.ticketdesk.exception.TicketNotFoundException;
import com.diwakar.ticketdesk.repository.AiClassificationRepository;
import com.diwakar.ticketdesk.repository.TicketRepository;
import com.diwakar.ticketdesk.repository.TicketSpecifications;
import com.diwakar.ticketdesk.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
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
    private final AiClassificationRepository classificationRepository;
    private final ApplicationEventPublisher eventPublisher;

    public TicketService(TicketRepository ticketRepository,
                         UserRepository userRepository,
                         CurrentUserService currentUserService,
                         TicketHistoryService historyService,
                         AiClassificationRepository classificationRepository,
                         ApplicationEventPublisher eventPublisher) {
        this.ticketRepository = ticketRepository;
        this.userRepository = userRepository;
        this.currentUserService = currentUserService;
        this.historyService = historyService;
        this.classificationRepository = classificationRepository;
        this.eventPublisher = eventPublisher;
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
        historyService.record(saved, HistoryAction.CREATED, null, saved.getTitle(), currentUser);

        // Remember that this ticket still has to be classified (status PENDING). It is saved in the SAME
        // transaction as the ticket, so it survives even if the app restarts before the AI has run.
        AiClassification classification = classificationRepository.save(new AiClassification(saved));

        // The event is delivered only AFTER this transaction commits (see AiClassificationListener).
        // We do NOT wait for the AI here: the customer gets the answer right away.
        eventPublisher.publishEvent(new TicketCreatedEvent(classification.getId()));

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
    public PagedResponse<TicketResponse> getTickets(TicketStatus status,
                                                    Priority priority,
                                                    Category category,
                                                    int page,
                                                    int size,
                                                    String sortBy,
                                                    String direction) {
        User currentUser = currentUserService.getCurrentUser();

        if (!SORTABLE_FIELDS.contains(sortBy)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "sortBy must be one of: " + String.join(", ", SORTABLE_FIELDS));
        }

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);

        Sort.Direction sortDirection = "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort sort = Sort.by(sortDirection, sortBy).and(Sort.by(Sort.Direction.ASC, "id"));
        Pageable pageable = PageRequest.of(safePage, safeSize, sort);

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

    @Transactional(readOnly = true)
    public List<HistoryResponse> getHistory(Long id) {
        User currentUser = currentUserService.getCurrentUser();
        Ticket ticket = findTicketForUser(id, currentUser);
        return historyService.getHistory(ticket);
    }

    // What the AI suggested for this ticket. Agents and admins only.
    @Transactional(readOnly = true)
    public AiClassificationResponse getClassification(Long id) {
        User currentUser = currentUserService.getCurrentUser();
        Ticket ticket = findTicketForUser(id, currentUser);

        if (currentUser.getRole() == Role.CUSTOMER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only agents and admins can see the AI classification");
        }

        AiClassification classification = classificationRepository.findByTicket(ticket)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "This ticket has no AI classification"));

        AiClassificationResponse response = new AiClassificationResponse();
        response.setTicketId(ticket.getId());
        response.setStatus(classification.getStatus());
        response.setCategory(classification.getCategory());
        response.setPriority(classification.getPriority());
        response.setSummary(classification.getSummary());
        response.setConfidence(classification.getConfidence());
        response.setModelName(classification.getModelName());
        response.setApplied(classification.isApplied());
        response.setAttempts(classification.getAttempts());
        response.setFailureReason(classification.getFailureReason());
        response.setCreatedAt(classification.getCreatedAt());
        response.setUpdatedAt(classification.getUpdatedAt());
        return response;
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

        String oldText = describe(ticket);

        ticket.setTitle(request.getTitle().trim());
        ticket.setDescription(request.getDescription().trim());

        String newText = describe(ticket);

        Ticket saved = ticketRepository.save(ticket);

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

        // Rows that point at the ticket must go first
        classificationRepository.deleteByTicket(ticket);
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

        if (next == TicketStatus.ASSIGNED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Use the assign endpoint (PATCH /api/tickets/{id}/assign) to assign a ticket");
        }

        if (!current.canMoveTo(next)) {
            throw new InvalidStatusTransitionException(current, next);
        }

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
        response.setNeedsReview(ticket.isNeedsReview());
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
