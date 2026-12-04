package com.sems.service;

import com.sems.entity.Branch;
import com.sems.entity.Sales;
import com.sems.repository.SalesRepository;
import com.sems.security.AccessControlService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Service
public class SalesService {
    
    private final SalesRepository salesRepository;
    private final AccessControlService accessControl;
    
    public SalesService(SalesRepository salesRepository, AccessControlService accessControl) {
        this.salesRepository = salesRepository;
        this.accessControl = accessControl;
    }
    
    public List<Sales> getSalesByBranch(Long branchId) {
        return salesRepository.findByBranchId(branchId);
    }

    public List<Sales> getAllAccessibleSales(LocalDate startDate, LocalDate endDate) {
        List<Long> branchIds = accessControl.resolveBranches(null).stream()
                .map(Branch::getId).toList();
        if (branchIds.isEmpty()) return List.of();
        if (startDate != null && endDate != null) {
            return salesRepository.findByBranchIdInAndSaleDateBetweenOrderBySaleDateDesc(branchIds, startDate, endDate);
        }
        return salesRepository.findByBranchIdInOrderBySaleDateDesc(branchIds);
    }

    public BigDecimal getTotalAccessibleSales(LocalDate startDate, LocalDate endDate) {
        return getAllAccessibleSales(startDate, endDate).stream()
                .map(Sales::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
    
    public List<Sales> getSalesByBranchAndDateRange(Long branchId, LocalDate startDate, LocalDate endDate) {
        return salesRepository.findByBranchIdAndSaleDateBetween(branchId, startDate, endDate);
    }
    
    public List<Sales> getSalesByDateRange(LocalDate startDate, LocalDate endDate) {
        return salesRepository.findBySaleDateBetween(startDate, endDate);
    }
    
    public BigDecimal getTotalSalesByBranch(Long branchId, LocalDate startDate, LocalDate endDate) {
        List<Sales> sales = salesRepository.findByBranchIdAndSaleDateBetween(branchId, startDate, endDate);
        return sales.stream()
            .map(Sales::getAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
