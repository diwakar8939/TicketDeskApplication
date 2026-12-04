package com.diwakar.ticketdesk.controller;

import com.diwakar.ticketdesk.dto.RegisterRequest;
import com.diwakar.ticketdesk.dto.UserResponse;
import com.diwakar.ticketdesk.service.UserService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Everything under /api/admin/** is ADMIN-only. SecurityConfig already enforces that.
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final UserService userService;

    public AdminController(UserService userService) {
        this.userService = userService;
    }

    // POST /api/admin/agents
    @PostMapping("/agents")
    public ResponseEntity<UserResponse> createAgent(@Valid @RequestBody RegisterRequest request) {
        UserResponse created = userService.createAgent(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}
