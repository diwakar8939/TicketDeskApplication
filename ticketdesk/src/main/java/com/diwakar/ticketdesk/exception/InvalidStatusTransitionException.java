package com.diwakar.ticketdesk.exception;

import com.diwakar.ticketdesk.entity.TicketStatus;

// Thrown when someone tries a status change the workflow does not allow, like OPEN -> CLOSED.
public class InvalidStatusTransitionException extends RuntimeException {

    public InvalidStatusTransitionException(TicketStatus from, TicketStatus to) {
        super("Cannot move a ticket from " + from + " to " + to);
    }
}
