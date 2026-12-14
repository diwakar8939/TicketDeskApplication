package com.diwakar.ticketdesk.service;

import com.diwakar.ticketdesk.dto.HistoryResponse;
import com.diwakar.ticketdesk.entity.HistoryAction;
import com.diwakar.ticketdesk.entity.Ticket;
import com.diwakar.ticketdesk.entity.TicketHistory;
import com.diwakar.ticketdesk.entity.User;
import com.diwakar.ticketdesk.repository.TicketHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

@Service
public class TicketHistoryService {

    private static final int MAX_LENGTH = 1000;

    private final TicketHistoryRepository historyRepository;

    public TicketHistoryService(TicketHistoryRepository historyRepository) {
        this.historyRepository = historyRepository;
    }

    // Writes one history row.
    // This is called from TicketService methods that already started a transaction.
    // @Transactional here JOINS that transaction (it does not start a new one), so the ticket change and
    // the history row are saved together or not at all. If saving the history fails, the ticket change is undone.
    @Transactional
    public void record(Ticket ticket, HistoryAction action, String oldValue, String newValue, User performedBy) {
        TicketHistory entry = new TicketHistory(ticket, action, shorten(oldValue), shorten(newValue), performedBy);
        historyRepository.save(entry);
    }

    // The timeline of one ticket, oldest event first
    @Transactional(readOnly = true)
    public List<HistoryResponse> getHistory(Ticket ticket) {
        List<TicketHistory> entries = historyRepository.findByTicketOrderByCreatedAtAscIdAsc(ticket);

        List<HistoryResponse> responses = new ArrayList<>();
        for (TicketHistory entry : entries) {
            HistoryResponse response = new HistoryResponse();
            response.setId(entry.getId());
            response.setAction(entry.getAction());
            response.setOldValue(entry.getOldValue());
            response.setNewValue(entry.getNewValue());
            response.setPerformedByName(entry.getPerformedBy().getName());
            response.setPerformedByEmail(entry.getPerformedBy().getEmail());
            response.setCreatedAt(entry.getCreatedAt());
            responses.add(response);
        }
        return responses;
    }

    // Only used when an admin deletes the whole ticket (a history row cannot exist without its ticket)
    @Transactional
    public void deleteHistory(Ticket ticket) {
        historyRepository.deleteByTicket(ticket);
    }

    // Keeps long texts (like descriptions) inside the column size
    private String shorten(String text) {
        if (text == null || text.length() <= MAX_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_LENGTH - 3) + "...";
    }
}
