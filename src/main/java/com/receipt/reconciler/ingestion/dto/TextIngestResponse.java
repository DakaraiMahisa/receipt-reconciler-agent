package com.receipt.reconciler.ingestion.dto;

import java.util.UUID;

public record TextIngestResponse(
        UUID documentId,
        String status,
        boolean duplicate,
        String sanitizedText) {
}