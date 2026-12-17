package com.diwakar.ticketdesk.entity;

// The kinds of events we record in a ticket's history.
public enum HistoryAction {
    CREATED,
    ASSIGNED,
    STATUS_CHANGED,
    EDITED,
    AI_CLASSIFIED,   // NEW: the AI result was applied (or was stored but not applied)
    AI_FAILED        // NEW: the AI could not classify the ticket and we gave up
}
