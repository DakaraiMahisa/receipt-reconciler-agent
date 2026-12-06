package com.receipt.reconciler.domain.repository;

import com.receipt.reconciler.domain.entity.Expense;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseRepository extends JpaRepository<Expense, UUID> {

    List<Expense> findByVendorNormalizedContainingIgnoreCaseOrderByExpenseDateDesc(
            String vendorKeyword, Pageable pageable);

    @EntityGraph(attributePaths = "category")
    List<Expense> findTop50ByOrderByApprovedAtDesc();
}
