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

    // Writes one history row, in the same transaction as the change it describes.
    // performedBy can be null: that means "the system" (for example, the AI).
    @Transactional
    public void record(Ticket ticket, HistoryAction action, String oldValue, String newValue, User performedBy) {
        TicketHistory entry = new TicketHistory(ticket, action, shorten(oldValue), shorten(newValue), performedBy);
        historyRepository.save(entry);
    }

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

            User performer = entry.getPerformedBy();
            if (performer == null) {
                response.setPerformedByName("System");     // no person did this
            } else {
                response.setPerformedByName(performer.getName());
                response.setPerformedByEmail(performer.getEmail());
            }

            response.setCreatedAt(entry.getCreatedAt());
            responses.add(response);
        }
        return responses;
    }

    @Transactional
    public void deleteHistory(Ticket ticket) {
        historyRepository.deleteByTicket(ticket);
    }

    private String shorten(String text) {
        if (text == null || text.length() <= MAX_LENGTH) {
            return text;
        }
        return text.substring(0, MAX_LENGTH - 3) + "...";
    }
}
