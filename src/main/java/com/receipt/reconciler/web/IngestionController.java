package com.receipt.reconciler.web;

import com.receipt.reconciler.ingestion.dto.IngestionResult;
import com.receipt.reconciler.ingestion.dto.TextIngestRequest;
import com.receipt.reconciler.ingestion.dto.TextIngestResponse;
import com.receipt.reconciler.ingestion.service.DocumentIngestionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;


@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
public class IngestionController {

    private final DocumentIngestionService ingestionService;

    @PostMapping("/ingest")
    public ResponseEntity<TextIngestResponse> ingestText(@Valid @RequestBody TextIngestRequest request) {
        byte[] contentBytes = request.rawText().getBytes(StandardCharsets.UTF_8);
        IngestionResult result = ingestionService.ingest(
                request.fileName(),
                contentBytes,
                request.rawText()
        );

        TextIngestResponse response = new TextIngestResponse(
                result.document().getId(),
                result.document().getStatus().name(),
                result.duplicate(),
                result.document().getRawText()
        );

        HttpStatus httpStatus = result.duplicate() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(httpStatus).body(response);
    }
}