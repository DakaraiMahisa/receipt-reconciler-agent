# Receipt & Expense Reconciler

A hybrid deterministic-and-agentic backend application built with **Java 21**, **Spring Boot**, **Spring AI**, and **PostgreSQL**. It ingests unstructured receipts and invoices (PDFs and images), deduplicates files, redacts sensitive personal identifiers, and uses a bounded **ReAct** agent loop—backed by local **Ollama** and cloud **Google GenAI** models—to normalize vendor names, match historical categories, and stage expense entries for human approval.

---

## Core Architecture

Unlike pure script wrappers or unconstrained autonomous bots, this service isolates deterministic infrastructure from probabilistic LLM reasoning:

| Layer | Components | Responsibility | Execution Mode |
| :--- | :--- | :--- | :--- |
| **1. Ingestion & Redaction** | `UploadController`, `HashService`, `TextExtractor`, `PiiRedactor` | Computes SHA-256 file hashes to block exact binary duplicates, extracts raw text, masks card/account identifiers, and persists `NEW` documents. | Deterministic |
| **2. Model Routing** | `ModelRouter`, Ollama & Google GenAI `ChatClient`s | Routes routine or sensitive receipts to local **Ollama** by default and escalates complex multi-line invoices to **Google GenAI**. | Deterministic Policy |
| **3. Bounded Agent Runtime** | `ReconcilerAgentLoop`, `SystemPromptBuilder`, `StepTracker` | Executes the Observe–Reason–Act loop within a hard step budget (`max-steps: 6`), recording latency, token usage, and full `JSONB` tool traces. | Probabilistic Core |
| **4. Tool Sandbox** | `ExpenseReadTools`, `ExpenseStagingTools` | Exposes strictly typed `@Tool` methods with Jakarta Bean Validation; separates read queries from staging-only writes. | Deterministic Contracts |
| **5. Persistence & Approval** | JPA Repositories, `ApprovalService` | Manages state transitions (`NEW` → `PROCESSING` → `STAGED` → `APPROVED` / `NEEDS_REVIEW`) and commits approved rows to `expenses`. | Deterministic |

### Package Layout

```text
src/main/java/com/example/reconciler/
├── ingestion/          # SHA-256 hashing, PDF/OCR extraction, regex PII redaction
├── domain/             # JPA entities (Document, AgentRun, StagedExpense, Expense, Category) & repositories
├── agent/
│   ├── tools/          # @Tool beans split into ExpenseReadTools and ExpenseStagingTools
│   └── loop/           # Bounded ReconcilerAgentLoop and step-cap enforcement
└── web/                # Receipt upload endpoints and human-in-the-loop approval queue API/UI