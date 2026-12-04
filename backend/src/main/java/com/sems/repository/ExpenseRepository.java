package com.sems.repository;

import com.sems.entity.Expense;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

@Repository
public interface ExpenseRepository extends JpaRepository<Expense, Long> {
    List<Expense> findByBranchId(Long branchId);
    List<Expense> findByBranchIdOrderByExpenseDateDesc(Long branchId);
    List<Expense> findByBranchIdInOrderByExpenseDateDesc(Collection<Long> branchIds);
    List<Expense> findByBranchIdAndExpenseDateBetween(Long branchId, LocalDate startDate, LocalDate endDate);
    List<Expense> findByBranchIdInAndExpenseDateBetween(Collection<Long> branchIds, LocalDate startDate, LocalDate endDate);
}
