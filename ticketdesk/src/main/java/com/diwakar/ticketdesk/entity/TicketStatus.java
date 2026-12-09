package com.diwakar.ticketdesk.entity;

// Where a ticket is in its life. The rules for moving between these come on Day 4.
public enum TicketStatus {
    OPEN,
    ASSIGNED,
    IN_PROGRESS,
    RESOLVED,
    CLOSED
}
