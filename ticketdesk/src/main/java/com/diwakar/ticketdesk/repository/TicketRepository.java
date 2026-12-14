package com.diwakar.ticketdesk.repository;

import com.diwakar.ticketdesk.entity.Ticket;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

// JpaSpecificationExecutor lets us run queries built from the Specification pieces.
public interface TicketRepository extends JpaRepository<Ticket, Long>, JpaSpecificationExecutor<Ticket> {

    // We re-declare this method only to add @EntityGraph.
    // It loads createdBy and assignedTo in the SAME query as the tickets,
    // so a page of 10 tickets costs 1 query, not 1 + 10 (the N+1 problem).
    @Override
    @EntityGraph(attributePaths = {"createdBy", "assignedTo"})
    Page<Ticket> findAll(Specification<Ticket> spec, Pageable pageable);
}
