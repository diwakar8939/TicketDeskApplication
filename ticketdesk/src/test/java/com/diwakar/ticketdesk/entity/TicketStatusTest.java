package com.diwakar.ticketdesk.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// The workflow rules are plain Java, so these tests need no Spring, no database and no mocks.
class TicketStatusTest {

    // Every allowed move. Anything NOT in this table must be rejected.
    private static final Map<TicketStatus, Set<TicketStatus>> ALLOWED = Map.of(
            TicketStatus.OPEN, Set.of(TicketStatus.ASSIGNED),
            TicketStatus.ASSIGNED, Set.of(TicketStatus.IN_PROGRESS),
            TicketStatus.IN_PROGRESS, Set.of(TicketStatus.RESOLVED),
            TicketStatus.RESOLVED, Set.of(TicketStatus.CLOSED, TicketStatus.IN_PROGRESS),
            TicketStatus.CLOSED, Set.of()
    );

    // One test run for each allowed move
    @ParameterizedTest
    @CsvSource({
            "OPEN, ASSIGNED",
            "ASSIGNED, IN_PROGRESS",
            "IN_PROGRESS, RESOLVED",
            "RESOLVED, CLOSED",
            "RESOLVED, IN_PROGRESS"
    })
    void validMovesAreAccepted(TicketStatus from, TicketStatus to) {
        assertTrue(from.canMoveTo(to), from + " -> " + to + " should be allowed");
    }

    // For every status, try EVERY other status and check the answer matches the table above
    @ParameterizedTest
    @EnumSource(TicketStatus.class)
    void everyMoveNotInTheTableIsRejected(TicketStatus from) {
        for (TicketStatus to : TicketStatus.values()) {
            boolean expected = ALLOWED.get(from).contains(to);
            assertEquals(expected, from.canMoveTo(to), from + " -> " + to);
        }
    }

    @Test
    void closedTicketCannotMoveAnywhere() {
        for (TicketStatus to : TicketStatus.values()) {
            assertFalse(TicketStatus.CLOSED.canMoveTo(to), "CLOSED -> " + to);
        }
    }

    @Test
    void openTicketCannotSkipAhead() {
        assertFalse(TicketStatus.OPEN.canMoveTo(TicketStatus.CLOSED));
        assertFalse(TicketStatus.OPEN.canMoveTo(TicketStatus.RESOLVED));
        assertFalse(TicketStatus.OPEN.canMoveTo(TicketStatus.IN_PROGRESS));
    }
}
