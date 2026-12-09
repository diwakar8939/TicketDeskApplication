package com.diwakar.ticketdesk.repository;

import com.diwakar.ticketdesk.entity.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;

// Spring writes the code for this interface. We already get save(), findById(), findAll() and delete().
// On Day 2 we will add our own methods here (for example, finding tickets by customer).
public interface TicketRepository extends JpaRepository<Ticket, Long> {
}
