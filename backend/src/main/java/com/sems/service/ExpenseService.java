package com.sems.service;

import com.sems.entity.Expense;
import com.sems.entity.Branch;
import com.sems.repository.ExpenseRepository;
import com.sems.repository.BranchRepository;
import com.sems.security.AccessControlService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
public class ExpenseService {
    
    private final ExpenseRepository expenseRepository;
    private final BranchRepository branchRepository;
    private final AccessControlService accessControl;
    
    public ExpenseService(ExpenseRepository expenseRepository, BranchRepository branchRepository,
                          AccessControlService accessControl) {
        this.expenseRepository = expenseRepository;
        this.branchRepository = branchRepository;
        this.accessControl = accessControl;
    }
    
    public List<Expense> getExpensesByBranch(Long branchId) {
        return expenseRepository.findByBranchIdOrderByExpenseDateDesc(branchId);
    }

    public List<Expense> getAllAccessibleExpenses() {
        List<Long> branchIds = accessControl.resolveBranches(null).stream()
                .map(Branch::getId).toList();
        if (branchIds.isEmpty()) return List.of();
        return expenseRepository.findByBranchIdInOrderByExpenseDateDesc(branchIds);
    }
    
    public Expense getExpenseById(Long id) {
        return expenseRepository.findById(id).orElse(null);
    }
    
    @Transactional
    public Expense createExpense(Expense expense, Long branchId) {
        Branch branch = branchRepository.findById(branchId).orElse(null);
        if (branch == null) return null;
        
        expense.setBranch(branch);
        return expenseRepository.save(expense);
    }
    
    @Transactional
    public Expense updateExpense(Long id, Expense expenseDetails) {
        Expense expense = expenseRepository.findById(id).orElse(null);
        if (expense == null) return null;
        
        expense.setCategory(expenseDetails.getCategory());
        expense.setAmount(expenseDetails.getAmount());
        expense.setDescription(expenseDetails.getDescription());
        expense.setExpenseDate(expenseDetails.getExpenseDate());
        
        return expenseRepository.save(expense);
    }
    
    @Transactional
    public void deleteExpense(Long id) {
        expenseRepository.deleteById(id);
    }
}
