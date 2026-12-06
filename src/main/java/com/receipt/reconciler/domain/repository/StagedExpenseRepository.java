package com.receipt.reconciler.domain.repository;

import com.receipt.reconciler.domain.entity.StagedExpense;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.receipt.reconciler.domain.enums.StagedExpenseStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;


public interface StagedExpenseRepository extends JpaRepository<StagedExpense, UUID> {

    @EntityGraph(attributePaths = {"category", "document", "agentRun"})
    List<StagedExpense> findByStatusOrderByCreatedAtDesc(
            StagedExpenseStatus status
    );

    @EntityGraph(attributePaths = {"category", "document", "agentRun"})
    Optional<StagedExpense> findByAgentRunId(UUID agentRunId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT se
            FROM StagedExpense se
            JOIN FETCH se.document
            LEFT JOIN FETCH se.category
            WHERE se.id = :id
            """)
    Optional<StagedExpense> findByIdForUpdate(@Param("id") UUID id);
}

