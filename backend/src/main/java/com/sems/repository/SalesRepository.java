package com.sems.repository;

import com.sems.entity.Sales;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Repository
public interface SalesRepository extends JpaRepository<Sales, Long> {
    List<Sales> findByBranchId(Long branchId);
    List<Sales> findByBranchIdInOrderBySaleDateDesc(Collection<Long> branchIds);
    List<Sales> findByBranchIdAndSaleDateBetween(Long branchId, LocalDate startDate, LocalDate endDate);
    List<Sales> findBySaleDateBetween(LocalDate startDate, LocalDate endDate);
    List<Sales> findByBranchIdInAndSaleDateBetween(Collection<Long> branchIds, LocalDate startDate, LocalDate endDate);
    List<Sales> findByBranchIdInAndSaleDateBetweenOrderBySaleDateDesc(Collection<Long> branchIds, LocalDate startDate, LocalDate endDate);
    List<Sales> findByBillId(Long billId);
    void deleteByBillId(Long billId);

    @org.springframework.data.jpa.repository.Query("SELECT s.productName as productName, SUM(s.quantity) as totalQuantity, SUM(s.amount) as totalSales FROM Sales s WHERE s.branch.organization.id = :organizationId GROUP BY s.productName ORDER BY SUM(s.quantity) DESC")
    List<java.util.Map<String, Object>> findTopSellingProductsByOrganization(@org.springframework.data.repository.query.Param("organizationId") Long organizationId);

    @org.springframework.data.jpa.repository.Query("SELECT s.productName as productName, SUM(s.quantity) as totalQuantity, SUM(s.amount) as totalSales FROM Sales s WHERE s.branch.id = :branchId GROUP BY s.productName ORDER BY SUM(s.quantity) DESC")
    List<java.util.Map<String, Object>> findTopSellingProductsByBranch(@org.springframework.data.repository.query.Param("branchId") Long branchId);
}
