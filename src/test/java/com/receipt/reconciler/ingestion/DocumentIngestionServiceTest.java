package com.receipt.reconciler.ingestion;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.receipt.reconciler.domain.entity.Document;
import com.receipt.reconciler.ingestion.service.DocumentHashService;
import com.receipt.reconciler.ingestion.service.DocumentIngestionService;
import com.receipt.reconciler.ingestion.service.PiiRedactorService;
import com.receipt.reconciler.domain.repository.DocumentRepository;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DocumentIngestionServiceTest {

    @Mock
    private DocumentRepository documentRepository;

    @Test
    void ingestReturnsExistingDocumentWithoutSavingDuplicate() {
        Document existing = new Document();
        byte[] rawBytes = "receipt".getBytes(StandardCharsets.UTF_8);
        String fileHash = new DocumentHashService().sha256(rawBytes);
        when(documentRepository.findByFileHash(fileHash)).thenReturn(Optional.of(existing));
        DocumentIngestionService service = new DocumentIngestionService(
                documentRepository, new DocumentHashService(), new PiiRedactorService());

        var result = service.ingest("receipt.txt", rawBytes, "Invoice total: $12.00");

        assertTrue(result.duplicate());
        verify(documentRepository, never()).save(org.mockito.ArgumentMatchers.any(Document.class));
    }
}
