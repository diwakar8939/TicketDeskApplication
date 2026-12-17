package com.diwakar.ticketdesk.entity;

// What kind of problem the ticket is about.
public enum Category {
    BILLING,
    BUG,
    ACCOUNT,
    FEATURE_REQUEST,
    GENERAL,
    UNCLASSIFIED    // NEW: "nobody (not even the AI) has chosen a category yet"
}
