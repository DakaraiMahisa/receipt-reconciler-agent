package com.receipt.reconciler.ingestion.dto;

import jakarta.validation.constraints.NotBlank;

public record TextIngestRequest(
        @NotBlank String fileName,
        @NotBlank String rawText) {
}