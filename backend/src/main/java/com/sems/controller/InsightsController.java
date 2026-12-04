package com.sems.controller;

import com.sems.service.InsightsService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/ai")
public class InsightsController {

    private final InsightsService insightsService;

    public InsightsController(InsightsService insightsService) {
        this.insightsService = insightsService;
    }

    /**
     * Business intelligence from recorded operations. Owners may request any branch in
     * their organization (or all); admins are pinned to their own branch by the service.
     */
    @GetMapping("/insights")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> insights(
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false, defaultValue = "30") Integer days) {
        return ResponseEntity.ok(insightsService.buildInsights(branchId, days));
    }
}
