package com.diwakar.ticketdesk.repository;

import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TicketRepository extends JpaRepository<Ticket, Long> {

    // Customer: only their own tickets, newest first
    List<Ticket> findByCreatedByOrderByCreatedAtDesc(User createdBy);

    // Agent: tickets assigned to them, plus tickets with no agent yet
    // SQL: WHERE assigned_to_id = ? OR assigned_to_id IS NULL
    List<Ticket> findByAssignedToOrAssignedToIsNullOrderByCreatedAtDesc(User assignedTo);

    // Admin: everything
    List<Ticket> findAllByOrderByCreatedAtDesc();
}
