# Receipt Reconciler — Engineering & Spring AI Rules

## Stack & Framework Conventions
- Java 21+ with Spring Boot 4.x (`jakarta.persistence.*`) and Spring AI (`ollama` and `google-genai` starters only — do NOT import OpenAI classes).
- Use constructor injection exclusively; never use field `@Autowired`.
- Write standard Java classes without Lombok unless explicitly requested.
- Database schema is owned exclusively by Flyway in `src/main/resources/db/migration`. Keep `spring.jpa.hibernate.ddl-auto=validate` and `spring.jpa.open-in-view=false`.

## Agent & Security Guardrails
- Keep deterministic ingestion (`ingestion` package) completely decoupled from Spring AI `ChatClient` logic (`agent` package).
- Define agent tools with Spring AI `@Tool` and `@ToolParam` annotations and validate all arguments before persistence.
- Agent tools may ONLY insert into `staged_expenses` (`status='PENDING'`) or mark `documents` as `NEEDS_REVIEW`. Never write to `expenses` from a `@Tool` method.
- Enforce `app.agent.max-steps` in the orchestration loop.

## Data Types & Testing
- Use `BigDecimal` (mapped to `NUMERIC(12,2)`) for all monetary amounts and `NUMERIC(3,2)` for confidence scores.
- Generate JUnit 5 + Mockito unit tests for every new service and `@Tool` component.