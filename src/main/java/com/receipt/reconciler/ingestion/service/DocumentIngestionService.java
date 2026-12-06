package com.receipt.reconciler.ingestion.service;



import com.receipt.reconciler.domain.entity.Document;
import com.receipt.reconciler.domain.repository.DocumentRepository;
import com.receipt.reconciler.domain.enums.DocumentStatus;
import com.receipt.reconciler.ingestion.dto.IngestionResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DocumentIngestionService {

    private final DocumentRepository documentRepository;
    private final DocumentHashService hashService;
    private final PiiRedactorService piiRedactorService;

    @Transactional
    public IngestionResult ingest(String fileName, byte[] rawBytes, String extractedText) {
        if (extractedText == null || extractedText.isBlank()) {
            throw new IllegalArgumentException("Extracted receipt text must not be blank");
        }

        String fileHash = hashService.sha256(rawBytes);

        return documentRepository.findByFileHash(fileHash)
                .map(existing -> new IngestionResult(existing, true))
                .orElseGet(() -> {
                    Document document = new Document();
                    document.setFileName(fileName != null && !fileName.isBlank() ? fileName : "untitled-receipt.txt");
                    document.setFileHash(fileHash);
                    document.setRawText(piiRedactorService.redact(extractedText));
                    document.setStatus(DocumentStatus.NEW);
                    Document saved = documentRepository.save(document);
                    return new IngestionResult(saved, false);
                });
    }
}