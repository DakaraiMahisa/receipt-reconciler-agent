package com.receipt.reconciler.ingestion.dto;

import com.receipt.reconciler.domain.entity.Document;

public record IngestionResult(Document document, boolean duplicate) {
}