package com.diwakar.ticketdesk.entity;

// Where an AI classification is in its life.
public enum ClassificationStatus {
    PENDING,      // waiting for the AI (or being worked on right now)
    COMPLETED,    // the AI answered and the answer passed validation
    FAILED        // the last attempt failed (it may be retried later)
}
