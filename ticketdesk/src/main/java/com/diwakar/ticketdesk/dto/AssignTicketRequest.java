package com.diwakar.ticketdesk.dto;

// Used when assigning a ticket.
// - An AGENT does not need to send anything: the ticket is assigned to themselves.
// - An ADMIN must send the id of the agent who should get the ticket.
public class AssignTicketRequest {

    private Long agentId;

    public Long getAgentId() {
        return agentId;
    }

    public void setAgentId(Long agentId) {
        this.agentId = agentId;
    }
}
