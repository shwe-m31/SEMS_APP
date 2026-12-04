package com.sems.controller;

import com.sems.entity.Expense;
import com.sems.security.AccessControlService;
import com.sems.service.ExpenseService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.math.BigDecimal;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/expenses")
public class ExpenseController {
    
    private final ExpenseService expenseService;
    private final AccessControlService accessControl;
    
    public ExpenseController(ExpenseService expenseService, AccessControlService accessControl) {
        this.expenseService = expenseService;
        this.accessControl = accessControl;
    }
    
    @GetMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<List<Expense>> getAllExpenses() {
        return ResponseEntity.ok(expenseService.getAllAccessibleExpenses());
    }

    @GetMapping("/branch/{branchId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<List<Expense>> getExpensesByBranch(@PathVariable Long branchId) {
        accessControl.checkBranch(branchId);
        return ResponseEntity.ok(expenseService.getExpensesByBranch(branchId));
    }
    
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Expense> getExpenseById(@PathVariable Long id) {
        Expense expense = expenseService.getExpenseById(id);
        if (expense != null) {
            accessControl.checkBranch(expense.getBranch().getId());
            return ResponseEntity.ok(expense);
        }
        return ResponseEntity.notFound().build();
    }
    
    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Expense> createExpense(@RequestBody Map<String, Object> expenseData) {
        if (expenseData.get("branchId") == null) {
            throw new IllegalArgumentException("branchId is required");
        }
        Long branchId = accessControl.requireWritableBranch(
                Long.valueOf(expenseData.get("branchId").toString()));
        BigDecimal amount = new BigDecimal(expenseData.get("amount").toString());
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Expense amount must be greater than zero");
        }
        Expense expense = new Expense();
        expense.setCategory(Expense.ExpenseCategory.valueOf(
                expenseData.get("category").toString().toUpperCase()));
        expense.setAmount(amount);
        expense.setDescription((String) expenseData.get("description"));
        expense.setExpenseDate(LocalDate.parse((String) expenseData.get("expenseDate")));
        expense.setCreatedBy(accessControl.currentUserId());
        
        Expense createdExpense = expenseService.createExpense(expense, branchId);
        
        if (createdExpense != null) {
            return ResponseEntity.ok(createdExpense);
        }
        return ResponseEntity.badRequest().build();
    }
    
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Expense> updateExpense(@PathVariable Long id, @RequestBody Expense expense) {
        Expense existing = expenseService.getExpenseById(id);
        if (existing == null) return ResponseEntity.notFound().build();
        accessControl.checkBranch(existing.getBranch().getId());
        Expense updatedExpense = expenseService.updateExpense(id, expense);
        if (updatedExpense != null) {
            return ResponseEntity.ok(updatedExpense);
        }
        return ResponseEntity.notFound().build();
    }
    
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Void> deleteExpense(@PathVariable Long id) {
        Expense existing = expenseService.getExpenseById(id);
        if (existing == null) return ResponseEntity.notFound().build();
        accessControl.checkBranch(existing.getBranch().getId());
        expenseService.deleteExpense(id);
        return ResponseEntity.ok().build();
    }
}
