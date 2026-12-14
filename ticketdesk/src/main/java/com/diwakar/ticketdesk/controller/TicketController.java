package com.diwakar.ticketdesk.controller;

import com.diwakar.ticketdesk.dto.AssignTicketRequest;
import com.diwakar.ticketdesk.dto.ChangeStatusRequest;
import com.diwakar.ticketdesk.dto.CreateTicketRequest;
import com.diwakar.ticketdesk.dto.HistoryResponse;
import com.diwakar.ticketdesk.dto.PagedResponse;
import com.diwakar.ticketdesk.dto.TicketResponse;
import com.diwakar.ticketdesk.dto.UpdateTicketRequest;
import com.diwakar.ticketdesk.entity.Category;
import com.diwakar.ticketdesk.entity.Priority;
import com.diwakar.ticketdesk.entity.TicketStatus;
import com.diwakar.ticketdesk.service.TicketService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    // POST /api/tickets  (CUSTOMER only)
    @PostMapping
    public ResponseEntity<TicketResponse> createTicket(@Valid @RequestBody CreateTicketRequest request) {
        TicketResponse created = ticketService.createTicket(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    // GET /api/tickets?status=OPEN&priority=HIGH&category=BUG&page=0&size=10&sortBy=createdAt&direction=desc
    // Every parameter is optional.
    @GetMapping
    public ResponseEntity<PagedResponse<TicketResponse>> getTickets(
            @RequestParam(required = false) TicketStatus status,
            @RequestParam(required = false) Priority priority,
            @RequestParam(required = false) Category category,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdAt") String sortBy,
            @RequestParam(defaultValue = "desc") String direction) {

        return ResponseEntity.ok(
                ticketService.getTickets(status, priority, category, page, size, sortBy, direction));
    }

    // GET /api/tickets/5
    @GetMapping("/{id}")
    public ResponseEntity<TicketResponse> getTicket(@PathVariable Long id) {
        return ResponseEntity.ok(ticketService.getTicket(id));
    }

    // GET /api/tickets/5/history
    @GetMapping("/{id}/history")
    public ResponseEntity<List<HistoryResponse>> getHistory(@PathVariable Long id) {
        return ResponseEntity.ok(ticketService.getHistory(id));
    }

    // PUT /api/tickets/5  (edit title and description)
    @PutMapping("/{id}")
    public ResponseEntity<TicketResponse> updateTicket(@PathVariable Long id,
                                                       @Valid @RequestBody UpdateTicketRequest request) {
        return ResponseEntity.ok(ticketService.updateTicket(id, request));
    }

    // DELETE /api/tickets/5  (ADMIN only)
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteTicket(@PathVariable Long id) {
        ticketService.deleteTicket(id);
        return ResponseEntity.noContent().build();
    }

    // PATCH /api/tickets/5/assign  (an agent sends no body, an admin sends {"agentId": 3})
    @PatchMapping("/{id}/assign")
    public ResponseEntity<TicketResponse> assignTicket(@PathVariable Long id,
                                                       @RequestBody(required = false) AssignTicketRequest request) {
        return ResponseEntity.ok(ticketService.assignTicket(id, request));
    }

    // PATCH /api/tickets/5/status   body: {"status": "IN_PROGRESS"}
    @PatchMapping("/{id}/status")
    public ResponseEntity<TicketResponse> changeStatus(@PathVariable Long id,
                                                       @Valid @RequestBody ChangeStatusRequest request) {
        return ResponseEntity.ok(ticketService.changeStatus(id, request));
    }
}
