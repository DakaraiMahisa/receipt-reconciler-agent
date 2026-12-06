package com.receipt.reconciler.domain.repository;

import com.receipt.reconciler.domain.entity.Document;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.receipt.reconciler.domain.enums.DocumentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DocumentRepository extends JpaRepository<Document, UUID> {

    Optional<Document> findByFileHash(String fileHash);
    List<Document> findByStatusOrderByCreatedAtAsc(DocumentStatus status);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Document d
            SET d.status = com.receipt.reconciler.domain.enums.DocumentStatus.PROCESSING,
                d.updatedAt = CURRENT_TIMESTAMP
            WHERE d.id = :id
              AND d.status IN :allowedStatuses
            """)
    int claimForProcessing(
            @Param("id") UUID id,
            @Param("allowedStatuses") Collection<DocumentStatus> allowedStatuses);

}
