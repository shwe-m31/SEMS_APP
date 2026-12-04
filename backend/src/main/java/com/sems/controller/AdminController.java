package com.sems.controller;

import com.sems.entity.Admin;
import com.sems.security.AccessControlService;
import com.sems.service.AdminService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admins")
public class AdminController {

    private final AdminService adminService;
    private final AccessControlService accessControl;

    public AdminController(AdminService adminService, AccessControlService accessControl) {
        this.adminService = adminService;
        this.accessControl = accessControl;
    }

    @GetMapping
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<List<Admin>> getAllAdmins() {
        return ResponseEntity.ok(adminService.getAdminsForOwner());
    }

    @GetMapping("/branch/{branchId}")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<List<Admin>> getAdminsByBranch(@PathVariable Long branchId) {
        accessControl.checkBranch(branchId);
        return ResponseEntity.ok(adminService.getAdminsByBranch(branchId));
    }

    @PostMapping
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<?> createAdmin(@RequestBody Map<String, Object> body) {
        try {
            Long branchId = Long.valueOf(body.get("branchId").toString());
            accessControl.checkBranch(branchId);
            Map<String, Object> result = adminService.createAdmin(
                (String) body.get("name"),
                (String) body.get("email"),
                (String) body.get("phone"),
                branchId,
                (String) body.get("designation")
            );
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<?> updateAdmin(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        try {
            Admin existing = accessControl.checkAdmin(id);
            Long branchId = body.get("branchId") != null ? Long.valueOf(body.get("branchId").toString()) : null;
            if (branchId != null) accessControl.checkBranch(branchId);
            Admin admin = adminService.updateAdmin(id, (String) body.get("designation"), branchId);
            return ResponseEntity.ok(admin);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<?> deleteAdmin(@PathVariable Long id) {
        accessControl.checkAdmin(id);
        adminService.deleteAdmin(id);
        return ResponseEntity.ok(Map.of("success", true));
    }

    @PostMapping("/{id}/reset-password")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<?> resetAdminPassword(@PathVariable Long id) {
        accessControl.checkAdmin(id);
        try {
            return ResponseEntity.ok(adminService.resetAdminPassword(id));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
}
