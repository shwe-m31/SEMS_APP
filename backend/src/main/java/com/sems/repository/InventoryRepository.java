package com.sems.repository;

import com.sems.entity.Inventory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface InventoryRepository extends JpaRepository<Inventory, Long> {
    List<Inventory> findByBranchId(Long branchId);
    List<Inventory> findByBranchIdIn(Collection<Long> branchIds);
    List<Inventory> findByBranchIdAndCategory(Long branchId, Inventory.InventoryCategory category);
    java.util.Optional<Inventory> findFirstByBranchIdAndNameIgnoreCase(Long branchId, String name);
    
    @Query("SELECT i FROM Inventory i WHERE i.branch.id = :branchId AND i.quantity < i.minimumStockLevel")
    List<Inventory> findByBranchIdAndQuantityLessThanMinimumStockLevel(@Param("branchId") Long branchId);

    @Query("SELECT i FROM Inventory i WHERE i.branch.id IN :branchIds AND i.quantity <= i.minimumStockLevel")
    List<Inventory> findLowStockByBranchIdIn(@Param("branchIds") Collection<Long> branchIds);
}
