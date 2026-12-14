package com.diwakar.ticketdesk.repository;

import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.TicketHistory;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TicketHistoryRepository extends JpaRepository<TicketHistory, Long> {

    // Oldest first. The id is a tie-breaker for events that happen in the same millisecond.
    // @EntityGraph loads "performedBy" in the SAME query, so we avoid one extra query per row (the N+1 problem).
    @EntityGraph(attributePaths = {"performedBy"})
    List<TicketHistory> findByTicketOrderByCreatedAtAscIdAsc(Ticket ticket);

    // Used only when an admin deletes a whole ticket
    void deleteByTicket(Ticket ticket);
}
