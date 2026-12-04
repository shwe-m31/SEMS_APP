package com.sems.repository;

import com.sems.entity.InventoryTransaction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Repository
public interface InventoryTransactionRepository extends JpaRepository<InventoryTransaction, Long> {
    List<InventoryTransaction> findByBranchIdOrderByCreatedAtDesc(Long branchId);
    List<InventoryTransaction> findByInventoryIdOrderByCreatedAtDesc(Long inventoryId);
    List<InventoryTransaction> findByInventoryIdAndCreatedAtAfterOrderByCreatedAtDesc(Long inventoryId, LocalDateTime after);
    List<InventoryTransaction> findByBranchIdInAndCreatedAtBetween(Collection<Long> branchIds, LocalDateTime from, LocalDateTime to);
}
