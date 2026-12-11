package com.diwakar.ticketdesk.entity;

// Where a ticket is in its life.
// The rules for moving from one status to another live HERE, in one place.
public enum TicketStatus {
    OPEN,
    ASSIGNED,
    IN_PROGRESS,
    RESOLVED,
    CLOSED;

    // Is it allowed to move from THIS status to the "next" status?
    //
    //   OPEN -> ASSIGNED -> IN_PROGRESS -> RESOLVED -> CLOSED
    //                            ^              |
    //                            +--------------+   (customer says "not fixed")
    //
    public boolean canMoveTo(TicketStatus next) {
        switch (this) {
            case OPEN:
                return next == ASSIGNED;
            case ASSIGNED:
                return next == IN_PROGRESS;
            case IN_PROGRESS:
                return next == RESOLVED;
            case RESOLVED:
                return next == CLOSED || next == IN_PROGRESS;
            default:
                return false;   // CLOSED is the end: nothing can follow it
        }
    }
}
