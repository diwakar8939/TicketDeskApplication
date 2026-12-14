package com.diwakar.ticketdesk.repository;

import com.diwakar.ticketdesk.entity.Category;
import com.diwakar.ticketdesk.entity.Priority;
import com.diwakar.ticketdesk.entity.Role;
import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.TicketStatus;
import com.diwakar.ticketdesk.entity.User;
import org.springframework.data.jpa.domain.Specification;

// Small building blocks for the WHERE part of a query.
// Each method returns ONE condition. We snap the ones we need together in TicketService.
// A condition that returns null means "no restriction", so empty filters are simply skipped.
public class TicketSpecifications {

    private TicketSpecifications() {
    }

    // Which tickets this user is allowed to see (same rules as canView in TicketService)
    public static Specification<Ticket> visibleTo(User user) {
        return (root, query, cb) -> {
            if (user.getRole() == Role.ADMIN) {
                return null;   // admins see everything
            }
            if (user.getRole() == Role.AGENT) {
                // assigned to this agent OR not assigned to anyone
                return cb.or(
                        cb.equal(root.get("assignedTo"), user),
                        cb.isNull(root.get("assignedTo")));
            }
            // customers: only their own
            return cb.equal(root.get("createdBy"), user);
        };
    }

    public static Specification<Ticket> hasStatus(TicketStatus status) {
        return (root, query, cb) -> status == null ? null : cb.equal(root.get("status"), status);
    }

    public static Specification<Ticket> hasPriority(Priority priority) {
        return (root, query, cb) -> priority == null ? null : cb.equal(root.get("priority"), priority);
    }

    public static Specification<Ticket> hasCategory(Category category) {
        return (root, query, cb) -> category == null ? null : cb.equal(root.get("category"), category);
    }
}
