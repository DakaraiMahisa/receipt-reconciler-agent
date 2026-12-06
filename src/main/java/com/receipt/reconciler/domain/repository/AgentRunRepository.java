package com.receipt.reconciler.domain.repository;

import com.receipt.reconciler.domain.entity.AgentRun;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentRunRepository extends JpaRepository<AgentRun, UUID> {

    List<AgentRun> findByDocumentIdOrderByCreatedAtDesc(UUID documentId);
}
