package com.diwakar.ticketdesk.exception;

// Thrown when a ticket does not exist OR the user is not allowed to see it.
// Both cases use the same message on purpose, so nobody can discover which ticket ids exist.
public class TicketNotFoundException extends RuntimeException {

    public TicketNotFoundException() {
        super("Ticket not found");
    }
}
