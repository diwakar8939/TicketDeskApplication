package com.diwakar.ticketdesk.exception;

import java.time.LocalDateTime;

// Every error we send back has this same shape, so the frontend always knows what to expect.
public class ApiError {

    private int status;
    private String message;
    private String timestamp;

    public ApiError(int status, String message) {
        this.status = status;
        this.message = message;
        this.timestamp = LocalDateTime.now().toString();
    }

    public int getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }

    public String getTimestamp() {
        return timestamp;
    }
}
