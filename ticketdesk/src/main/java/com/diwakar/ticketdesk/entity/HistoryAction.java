package com.diwakar.ticketdesk.entity;

// The kinds of events we record in a ticket's history.
public enum HistoryAction {
    CREATED,
    ASSIGNED,
    STATUS_CHANGED,
    EDITED
}
