package com.diwakar.ticketdesk.controller;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// TEMPORARY controller just to test security. We will delete it later.
@RestController
public class TestController {

    // Any logged-in user
    @GetMapping("/api/me")
    public String me(Authentication authentication) {
        return "You are logged in as " + authentication.getName() + " with " + authentication.getAuthorities();
    }

    // AGENT or ADMIN only
    @GetMapping("/api/agent/hello")
    public String agentHello() {
        return "Hello agent area";
    }

    // ADMIN only
    @GetMapping("/api/admin/hello")
    public String adminHello() {
        return "Hello admin area";
    }
}
