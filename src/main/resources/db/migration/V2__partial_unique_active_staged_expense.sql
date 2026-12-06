ALTER TABLE staged_expenses
DROP CONSTRAINT IF EXISTS staged_expenses_document_id_key;

CREATE UNIQUE INDEX uq_staged_expenses_active_document
    ON staged_expenses (document_id)
    WHERE status IN ('PENDING', 'APPROVED');