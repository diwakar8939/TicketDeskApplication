package com.diwakar.ticketdesk.service;

// "A ticket was created and its classification is waiting."
// It carries only the id of the classification row, nothing else.
public record TicketCreatedEvent(Long classificationId) {
}
