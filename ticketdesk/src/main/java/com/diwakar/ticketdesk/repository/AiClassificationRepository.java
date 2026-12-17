package com.diwakar.ticketdesk.repository;

import com.diwakar.ticketdesk.entity.AiClassification;
import com.diwakar.ticketdesk.entity.ClassificationStatus;
import com.diwakar.ticketdesk.entity.Ticket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AiClassificationRepository extends JpaRepository<AiClassification, Long> {

    Optional<AiClassification> findByTicket(Ticket ticket);

    Optional<AiClassification> findByTicketId(Long ticketId);

    // Used by the retry job: rows in a given status that have been tried fewer than "attempts" times
    // and have not been touched since "updatedAt" (so rows being worked on right now are left alone)
    List<AiClassification> findByStatusAndAttemptsLessThanAndUpdatedAtBefore(ClassificationStatus status,
                                                                             int attempts,
                                                                             LocalDateTime updatedAt);

    // Used when an admin deletes a ticket
    void deleteByTicket(Ticket ticket);
}
