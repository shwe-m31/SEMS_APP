package com.sems.repository;

import com.sems.entity.Bill;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Repository
public interface BillRepository extends JpaRepository<Bill, Long> {
    List<Bill> findByBranchId(Long branchId);
    List<Bill> findByBranchIdOrderByCreatedAtDesc(Long branchId);
    List<Bill> findByBranchIdInOrderByCreatedAtDesc(Collection<Long> branchIds);
    long countByBranchId(Long branchId);
    List<Bill> findByBranchIdAndCreatedAtBetween(Long branchId, LocalDate startDate, LocalDate endDate);
    List<Bill> findByBranchIdInAndCreatedAtBetween(Collection<Long> branchIds, LocalDateTime from, LocalDateTime to);
}
