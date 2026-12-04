package com.sems.controller;

import com.sems.entity.Logistics;
import com.sems.security.AccessControlService;
import com.sems.service.LogisticsService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.math.BigDecimal;
import java.time.LocalDate;
@RestController
@RequestMapping("/api/logistics")
public class LogisticsController {
    
    private final LogisticsService logisticsService;
    private final AccessControlService accessControl;
    
    public LogisticsController(LogisticsService logisticsService, AccessControlService accessControl) {
        this.logisticsService = logisticsService;
        this.accessControl = accessControl;
    }
    
    @GetMapping("/branch/{branchId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<Logistics>> getLogisticsByBranch(@PathVariable Long branchId) {
        accessControl.checkBranch(branchId);
        return ResponseEntity.ok(logisticsService.getLogisticsByBranch(branchId));
    }
    
    @GetMapping("/branch/{branchId}/status/{status}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<List<Logistics>> getLogisticsByBranchAndStatus(
            @PathVariable Long branchId,
            @PathVariable Logistics.LogisticsStatus status) {
        accessControl.checkBranch(branchId);
        return ResponseEntity.ok(logisticsService.getLogisticsByBranchAndStatus(branchId, status));
    }
    
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN', 'WORKER')")
    public ResponseEntity<Logistics> getLogisticsById(@PathVariable Long id) {
        Logistics logistics = logisticsService.getLogisticsById(id);
        if (logistics != null) {
            accessControl.checkBranch(logistics.getBranch().getId());
            return ResponseEntity.ok(logistics);
        }
        return ResponseEntity.notFound().build();
    }
    
    @PostMapping
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Logistics> createLogistics(@RequestBody Map<String, Object> logisticsData) {
        Logistics logistics = new Logistics();
        logistics.setItemName((String) logisticsData.get("itemName"));
        logistics.setSource((String) logisticsData.get("source"));
        logistics.setDestination((String) logisticsData.get("destination"));
        logistics.setQuantity(new BigDecimal(logisticsData.get("quantity").toString()));
        logistics.setUnit((String) logisticsData.get("unit"));
        logistics.setStatus(Logistics.LogisticsStatus.valueOf((String) logisticsData.get("status")));
        
        if (logisticsData.get("expectedDate") != null) {
            logistics.setExpectedDate(LocalDate.parse((String) logisticsData.get("expectedDate")));
        }
        
        logistics.setNotes((String) logisticsData.get("notes"));
        if (logisticsData.get("sourceBranchId") != null) {
            Long sourceBranchId = Long.valueOf(logisticsData.get("sourceBranchId").toString());
            accessControl.checkBranch(sourceBranchId);
            logistics.setSourceBranchId(sourceBranchId);
        }
        
        if (logisticsData.get("branchId") == null) {
            throw new IllegalArgumentException("branchId is required");
        }
        Long branchId = accessControl.requireWritableBranch(
                Long.valueOf(logisticsData.get("branchId").toString()));
        Logistics createdLogistics = logisticsService.createLogistics(logistics, branchId);
        
        if (createdLogistics != null) {
            return ResponseEntity.ok(createdLogistics);
        }
        return ResponseEntity.badRequest().build();
    }
    
    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Logistics> updateLogistics(@PathVariable Long id, @RequestBody Logistics logistics) {
        Logistics existing = logisticsService.getLogisticsById(id);
        if (existing == null) return ResponseEntity.notFound().build();
        accessControl.checkBranch(existing.getBranch().getId());
        Logistics updatedLogistics = logisticsService.updateLogistics(id, logistics);
        if (updatedLogistics != null) {
            return ResponseEntity.ok(updatedLogistics);
        }
        return ResponseEntity.notFound().build();
    }
    
    @PostMapping("/{id}/dispatch")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Logistics> dispatch(@PathVariable Long id) {
        Logistics existing = logisticsService.getLogisticsById(id);
        if (existing == null) return ResponseEntity.notFound().build();
        if (existing.getSourceBranchId() != null) {
            accessControl.checkBranch(existing.getSourceBranchId());
        }
        return ResponseEntity.ok(logisticsService.dispatch(id));
    }

    @PostMapping("/{id}/receive")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Logistics> receive(@PathVariable Long id) {
        Logistics existing = logisticsService.getLogisticsById(id);
        if (existing == null) return ResponseEntity.notFound().build();
        accessControl.checkBranch(existing.getBranch().getId());
        return ResponseEntity.ok(logisticsService.receive(id));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Void> deleteLogistics(@PathVariable Long id) {
        Logistics existing = logisticsService.getLogisticsById(id);
        if (existing == null) return ResponseEntity.notFound().build();
        accessControl.checkBranch(existing.getBranch().getId());
        logisticsService.deleteLogistics(id);
        return ResponseEntity.ok().build();
    }
}
