package com.diwakar.ticketdesk.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

// This filter runs on EVERY request, before the controller.
// Its job: look for a token, and if the token is good, tell Spring Security who the user is.
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {

        // 1. Read the header. It should look like:  Authorization: Bearer eyJhbGci...
        String header = request.getHeader("Authorization");

        if (header != null && header.startsWith("Bearer ")) {

            // 2. Cut off the word "Bearer " to get only the token
            String token = header.substring(7);

            // 3. If the token is real and not expired, log the user in for this request
            if (jwtService.isTokenValid(token)) {
                String email = jwtService.extractEmail(token);
                String role = jwtService.extractRole(token);

                // Spring Security expects role names to start with "ROLE_"
                SimpleGrantedAuthority authority = new SimpleGrantedAuthority("ROLE_" + role);

                UsernamePasswordAuthenticationToken authentication =
                        new UsernamePasswordAuthenticationToken(email, null, List.of(authority));

                // "This request belongs to this user"
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }

        // 4. Always continue to the next step, whether we logged the user in or not.
        //    If we did not, Spring Security will block protected URLs later.
        filterChain.doFilter(request, response);
    }
}
