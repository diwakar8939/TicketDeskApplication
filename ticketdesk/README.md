# TicketDesk

A support ticket system. Customers create tickets, agents work on them, admins manage users.
AI will categorize and prioritize tickets (Week 3).

## Tech
Java 17, Spring Boot 3.3, Spring Security + JWT, Spring Data JPA, MySQL, Swagger, JUnit + Mockito

## Run
1. Install Java 17, Maven and MySQL.
2. Open `src/main/resources/application.properties` and set your MySQL password.
3. Run `TicketDeskApplication` from your IDE (or `mvn spring-boot:run`).
4. Open http://localhost:8080/swagger-ui.html

## Progress
- [x] Day 1: Project setup
- [x] Day 2: User entity, Role, UserRepository
- [ ] Day 3: Registration
- [ ] Day 4: JWT login
- [ ] Day 5: Securing requests
- [ ] Day 6: Admin features and errors
- [ ] Day 7: Tests
