CREATE TABLE categories (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    description TEXT
);

INSERT INTO categories (name, description) VALUES
    ('Software & Cloud', 'SaaS subscriptions, cloud hosting, domain registrations, developer tools'),
    ('Office Supplies', 'Stationery, hardware accessories, workspace equipment'),
    ('Travel & Meals', 'Flights, transit, fuel, lodging, client or business meals'),
    ('Utilities & Telecom', 'Internet, mobile plans, electricity, water'),
    ('Professional Services', 'Accounting, legal, consulting, contractor invoices'),
    ('Uncategorized', 'Fallback category when receipt details are ambiguous');

CREATE TABLE documents (
    id UUID PRIMARY KEY,
    file_name VARCHAR(255) NOT NULL,
    file_hash VARCHAR(64) NOT NULL UNIQUE,
    raw_text TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'NEW',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_documents_status CHECK (
        status IN ('NEW', 'PROCESSING', 'STAGED', 'APPROVED', 'NEEDS_REVIEW')
        )
);

CREATE TABLE agent_runs (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL REFERENCES documents(id) ON DELETE CASCADE,
    model_provider VARCHAR(32) NOT NULL,
    model_name VARCHAR(100) NOT NULL,
    step_count INT NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL,
    tool_trace JSONB NOT NULL DEFAULT '[]'::jsonb,
    prompt_tokens INT,
    completion_tokens INT,
    latency_ms BIGINT,
    error_message TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_agent_runs_provider CHECK (
        model_provider IN ('OLLAMA', 'GOOGLE_GENAI')
        ),
    CONSTRAINT chk_agent_runs_status CHECK (
        status IN ('RUNNING', 'COMPLETED', 'MAX_STEPS_EXCEEDED', 'FAILED')
        )
);

CREATE TABLE staged_expenses (
    id UUID PRIMARY KEY,
    document_id UUID NOT NULL UNIQUE REFERENCES documents(id) ON DELETE CASCADE,
    agent_run_id UUID NOT NULL REFERENCES agent_runs(id),
    vendor_raw VARCHAR(255),
    vendor_normalized VARCHAR(255) NOT NULL,
    expense_date DATE,
    total_amount NUMERIC(12, 2) NOT NULL,
    tax_amount NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    category_id BIGINT REFERENCES categories(id),
    confidence_score NUMERIC(3, 2),
    reasoning_note TEXT NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_staged_expenses_status CHECK (
        status IN ('PENDING', 'APPROVED', 'REJECTED')
        )
);

CREATE TABLE expenses (
    id UUID PRIMARY KEY,
    staged_expense_id UUID UNIQUE REFERENCES staged_expenses(id),
    vendor_normalized VARCHAR(255) NOT NULL,
    expense_date DATE NOT NULL,
    total_amount NUMERIC(12, 2) NOT NULL,
    tax_amount NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    currency VARCHAR(3) NOT NULL DEFAULT 'USD',
    category_id BIGINT NOT NULL REFERENCES categories(id),
    approved_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_documents_status ON documents(status);
CREATE INDEX idx_agent_runs_document_id ON agent_runs(document_id);
CREATE INDEX idx_staged_expenses_status ON staged_expenses(status);
CREATE INDEX idx_expenses_vendor_normalized ON expenses(vendor_normalized);
CREATE INDEX idx_expenses_expense_date ON expenses(expense_date DESC);