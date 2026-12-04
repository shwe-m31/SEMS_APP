package com.sems.controller;

import com.sems.service.DashboardService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/owner")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<?> getOwnerDashboard(
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        Map<String, Object> dashboard = dashboardService.getOwnerDashboard(branchId, from, to);
        if (dashboard != null) {
            return ResponseEntity.ok(dashboard);
        }
        return ResponseEntity.badRequest().body(Map.of("message", "No organization is linked to this owner account"));
    }

    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> getAdminDashboard() {
        Map<String, Object> dashboard = dashboardService.getAdminDashboard();
        if (dashboard != null) {
            return ResponseEntity.ok(dashboard);
        }
        return ResponseEntity.badRequest().body(Map.of("message", "No branch is linked to this admin account"));
    }

    @GetMapping("/worker")
    @PreAuthorize("hasRole('WORKER')")
    public ResponseEntity<?> getWorkerDashboard() {
        Map<String, Object> dashboard = dashboardService.getWorkerDashboard();
        if (dashboard != null) {
            return ResponseEntity.ok(dashboard);
        }
        return ResponseEntity.badRequest().body(Map.of("message", "No worker profile is linked to this account"));
    }
}
