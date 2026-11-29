package com.diwakar.ticketdesk.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

// A simple starting version. On Day 5 we will add JWT and role rules here.
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // The tool that hashes passwords. BCrypt is the standard choice.
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // Decides which URLs are open to everyone and which need login
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable())   // not needed for an API that uses tokens
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/auth/**").permitAll()                                  // register and login
                .requestMatchers("/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll() // Swagger
                .requestMatchers("/error").permitAll()  
                .anyRequest().authenticated()                                                 // everything else needs login
            );
        return http.build();
    }
}
