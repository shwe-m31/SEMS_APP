package com.sems.controller;

import com.sems.ml.SalesPredictionService;
import com.sems.ml.SalesTrainingService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ai/ml")
public class MlForecastController {

    private final SalesPredictionService predictionService;
    private final SalesTrainingService trainingService;

    public MlForecastController(SalesPredictionService predictionService,
                                SalesTrainingService trainingService) {
        this.predictionService = predictionService;
        this.trainingService = trainingService;
    }

    @GetMapping("/sales-forecast")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getSalesForecast(
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false, defaultValue = "7") Integer horizonDays) {
        return ResponseEntity.ok(predictionService.getSalesForecast(branchId, horizonDays));
    }

    @GetMapping("/model-status")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getModelStatus(
            @RequestParam(required = false) Long branchId) {
        return ResponseEntity.ok(predictionService.getModelStatus(branchId));
    }

    @GetMapping("/model-metrics")
    @PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getModelMetrics(
            @RequestParam(required = false) Long branchId) {
        return ResponseEntity.ok(predictionService.getModelMetrics(branchId));
    }

    @PostMapping("/train")
    @PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<Map<String, Object>> trainSalesModel(
            @RequestParam(required = false) Long branchId) {
        List<SalesTrainingService.TrainingResult> results = trainingService.trainForOwner(branchId);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("results", results);
        response.put("totalBranchesProcessed", results.size());
        return ResponseEntity.ok(response);
    }
}
