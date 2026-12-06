package com.receipt.reconciler.ingestion.service;

import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

@Service
public class PiiRedactorService {

    private static final Pattern CARD_PATTERN =
            Pattern.compile("\\b(?:\\d{4}[ -]?){3}\\d{1,4}\\b|\\b\\d{13,19}\\b");

    private static final Pattern ACCOUNT_PATTERN =
            Pattern.compile("(?i)\\b(?:acct|account|a/c)\\s*(?:no\\.?|number|#|:)?\\s*[A-Z0-9-]{6,20}\\b");

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b");

    public String redact(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return "";
        }
        String sanitized = CARD_PATTERN.matcher(rawText).replaceAll("[REDACTED_CARD]");
        sanitized = ACCOUNT_PATTERN.matcher(sanitized).replaceAll("[REDACTED_ACCOUNT]");
        sanitized = EMAIL_PATTERN.matcher(sanitized).replaceAll("[REDACTED_EMAIL]");
        return sanitized;
    }
}