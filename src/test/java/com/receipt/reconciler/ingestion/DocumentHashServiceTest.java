package com.receipt.reconciler.ingestion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.receipt.reconciler.ingestion.service.DocumentHashService;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class DocumentHashServiceTest {

    private final DocumentHashService service = new DocumentHashService();

    @Test
    void sha256ReturnsDeterministicHexDigest() {
        byte[] content = "hello".getBytes(StandardCharsets.UTF_8);

        assertEquals(
                "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
                service.sha256(content));
        assertEquals(service.sha256(content), service.sha256(content));
    }

    @Test
    void sha256RejectsEmptyContent() {
        assertThrows(IllegalArgumentException.class, () -> service.sha256(new byte[0]));
    }
}
