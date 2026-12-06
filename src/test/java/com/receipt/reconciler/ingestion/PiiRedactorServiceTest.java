package com.receipt.reconciler.ingestion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.receipt.reconciler.ingestion.service.PiiRedactorService;
import org.junit.jupiter.api.Test;

class PiiRedactorServiceTest {

    private final PiiRedactorService service = new PiiRedactorService();

    @Test
    void redactMasksCardAccountAndEmailButPreservesDatesAndAmounts() {
        String input = "Card 4111111111111111, Acct: 123456789, contact "
                + "person@example.com. Invoice date: 2025-03-17, total: $123.45.";

        String result = service.redact(input);

        assertTrue(result.contains("[REDACTED_CARD]"));
        assertTrue(result.contains("[REDACTED_ACCOUNT]"));
        assertTrue(result.contains("[REDACTED_EMAIL]"));
        assertFalse(result.contains("4111111111111111"));
        assertFalse(result.contains("123456789"));
        assertFalse(result.contains("person@example.com"));
        assertTrue(result.contains("2025-03-17"));
        assertTrue(result.contains("$123.45"));
    }
}
