package com.diwakar.ticketdesk.dto;

import com.diwakar.ticketdesk.entity.TicketStatus;
import jakarta.validation.constraints.NotNull;

// Used when moving a ticket to a new status.
public class ChangeStatusRequest {

    @NotNull(message = "Status is required")
    private TicketStatus status;

    public TicketStatus getStatus() {
        return status;
    }

    public void setStatus(TicketStatus status) {
        this.status = status;
    }
}
