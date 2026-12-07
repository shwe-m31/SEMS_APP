package com.sems.ml;

import com.sems.entity.Branch;
import com.sems.entity.MlModelMetadata;
import com.sems.security.AccessControlService;
import org.springframework.stereotype.Service;
import org.tribuo.Model;
import org.tribuo.Prediction;
import org.tribuo.regression.Regressor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * Generates future daily sales forecasts using approved Tribuo Random Forest models
 * with strict multi-tenant isolation via {@link AccessControlService}.
 */
@Service
public class SalesPredictionService {

    public static final String METHOD_TRIBUO_RF = "TRIBUO_RANDOM_FOREST_REGRESSION";
    public static final String METHOD_UNAVAILABLE = "UNAVAILABLE";

    private final AccessControlService accessControl;
    private final SalesFeatureService featureService;
    private final ModelManagementService modelManagementService;

    public SalesPredictionService(AccessControlService accessControl,
                                  SalesFeatureService featureService,
                                  ModelManagementService modelManagementService) {
        this.accessControl = accessControl;
        this.featureService = featureService;
        this.modelManagementService = modelManagementService;
    }

    public Map<String, Object> getSalesForecast(Long requestedBranchId, Integer horizonDays) {
        int horizon = horizonDays == null ? 7 : Math.max(1, Math.min(30, horizonDays));
        List<Branch> branches = accessControl.resolveBranches(requestedBranchId);

        if (branches.isEmpty()) {
            return unavailableResponse(null, null, "NO_BRANCHES",
                    "No branches are accessible for this account.", horizon);
        }

        if (branches.size() == 1) {
            return forecastSingleBranch(branches.get(0), horizon);
        }

        // Organization-wide aggregation across branches that have an approved Tribuo model
        Map<LocalDate, BigDecimal> aggregatedForecasts = new TreeMap<>();
        List<Map<String, Object>> branchSummaries = new ArrayList<>();
        int approvedBranches = 0;

        for (Branch branch : branches) {
            Map<String, Object> branchForecast = forecastSingleBranch(branch, horizon);
            boolean available = Boolean.TRUE.equals(branchForecast.get("available"));
            if (available) {
                approvedBranches++;
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> dailyList = (List<Map<String, Object>>) branchForecast.get("forecasts");
                if (dailyList != null) {
                    for (Map<String, Object> day : dailyList) {
                        LocalDate d = LocalDate.parse((String) day.get("date"));
                        BigDecimal rev = (BigDecimal) day.get("predictedRevenue");
                        aggregatedForecasts.merge(d, rev, BigDecimal::add);
                    }
                }
            }
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("branchId", branch.getId());
            summary.put("branchName", branch.getName());
            summary.put("available", available);
            summary.put("status", branchForecast.get("status"));
            summary.put("modelVersion", branchForecast.get("modelVersion"));
            summary.put("message", branchForecast.get("message"));
            branchSummaries.add(summary);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("scope", "ORGANIZATION_AGGREGATED");
        response.put("organizationId", branches.get(0).getOrganization().getId());
        response.put("horizonDays", horizon);
        response.put("totalBranches", branches.size());
        response.put("branchesWithApprovedModel", approvedBranches);
        response.put("branchSummaries", branchSummaries);

        if (approvedBranches == 0) {
            response.put("available", false);
            response.put("status", "NO_APPROVED_MODEL");
            response.put("predictionMethod", METHOD_UNAVAILABLE);
            response.put("message", "No branches in this organization have an approved Tribuo ML sales model yet. Train a model or use the statistical trend fallback.");
            response.put("forecasts", List.of());
            return response;
        }

        List<Map<String, Object>> forecasts = aggregatedForecasts.entrySet().stream()
                .map(e -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("date", e.getKey().toString());
                    item.put("predictedRevenue", e.getValue().setScale(2, RoundingMode.HALF_UP));
                    item.put("predictionMethod", METHOD_TRIBUO_RF);
                    return item;
                }).toList();

        response.put("available", true);
        response.put("status", approvedBranches == branches.size() ? "APPROVED" : "PARTIAL_APPROVED");
        response.put("predictionMethod", METHOD_TRIBUO_RF);
        response.put("algorithm", ModelManagementService.ALGORITHM_RANDOM_FOREST);
        response.put("message", approvedBranches + " of " + branches.size()
                + " branches have approved Tribuo Random Forest models.");
        response.put("forecasts", forecasts);
        return response;
    }

    public Map<String, Object> forecastSingleBranch(Branch branch, int horizon) {
        Long orgId = branch.getOrganization().getId();
        Long branchId = branch.getId();

        LocalDate lastCompleteDay = LocalDate.now().minusDays(1);
        SalesFeatureService.PreparedSalesDataset dataset =
                featureService.prepareDatasetForBranch(branchId, lastCompleteDay);

        ModelManagementService.LoadedModel loaded = modelManagementService.loadApprovedModel(orgId, branchId);
        Optional<MlModelMetadata> latestMetaOpt = modelManagementService.getLatestMetadata(orgId, branchId);

        if (!loaded.isAvailable()) {
            String status = "NO_APPROVED_MODEL";
            String message = loaded.errorMessage();
            if (!dataset.eligible()) {
                status = "INSUFFICIENT_DATA";
                message = dataset.reason();
            } else if (latestMetaOpt.isPresent()
                    && latestMetaOpt.get().getStatus() == MlModelMetadata.ModelStatus.REJECTED) {
                status = "REJECTED_FALLBACK";
                message = latestMetaOpt.get().getStatusReason();
            } else if (loaded.metadata() != null) {
                status = "MODEL_UNAVAILABLE";
            }

            Map<String, Object> res = unavailableResponse(branch, latestMetaOpt.orElse(loaded.metadata()),
                    status, message, horizon);
            res.put("dataSufficiency", dataSufficiencyPayload(dataset));
            return res;
        }

        MlModelMetadata meta = loaded.metadata();
        Model<Regressor> model = loaded.model();

        // Build rolling daily series including today if any, or up to yesterday, and predict forward
        Map<LocalDate, Double> rollingSeries = new LinkedHashMap<>(dataset.dailyRevenueSeries());
        LocalDate forecastStart = LocalDate.now().plusDays(1);
        // Ensure any gap between lastCompleteDay and forecastStart (i.e. today) is filled with recent avg or 0 if not present
        if (!rollingSeries.containsKey(LocalDate.now())) {
            SalesFeatureService.DailyFeatureRow todayRow =
                    featureService.buildFeatureRow(LocalDate.now(), 0.0, rollingSeries);
            double todayPred = Math.max(0.0, model.predict(todayRow.toPredictionExample()).getOutput().getValues()[0]);
            rollingSeries.put(LocalDate.now(), todayPred);
        }

        List<Map<String, Object>> forecasts = new ArrayList<>();
        for (int i = 0; i < horizon; i++) {
            LocalDate targetDate = forecastStart.plusDays(i);
            SalesFeatureService.DailyFeatureRow row = featureService.buildFeatureRow(targetDate, 0.0, rollingSeries);
            Prediction<Regressor> prediction = model.predict(row.toPredictionExample());
            double predictedVal = Math.max(0.0, prediction.getOutput().getValues()[0]);
            rollingSeries.put(targetDate, predictedVal);

            Map<String, Object> point = new LinkedHashMap<>();
            point.put("date", targetDate.toString());
            point.put("predictedRevenue", BigDecimal.valueOf(predictedVal).setScale(2, RoundingMode.HALF_UP));
            point.put("predictionMethod", METHOD_TRIBUO_RF);
            forecasts.add(point);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("available", true);
        response.put("scope", "BRANCH");
        response.put("status", MlModelMetadata.ModelStatus.APPROVED.name());
        response.put("message", "Forecast generated by trained Tribuo Random Forest Regression model.");
        response.put("predictionMethod", METHOD_TRIBUO_RF);
        response.put("algorithm", meta.getAlgorithm());
        response.put("modelId", meta.getId());
        response.put("modelVersion", meta.getModelVersion());
        response.put("featureSchemaVersion", meta.getFeatureSchemaVersion());
        response.put("organizationId", orgId);
        response.put("branchId", branchId);
        response.put("branchName", branch.getName());
        response.put("horizonDays", horizon);
        response.put("dataHistoryStart", dataset.historyStartDate() != null ? dataset.historyStartDate().toString() : null);
        response.put("dataHistoryEnd", dataset.historyEndDate() != null ? dataset.historyEndDate().toString() : null);
        response.put("trainingRecordCount", meta.getTrainingRecordCount());
        response.put("dataSufficiency", dataSufficiencyPayload(dataset));
        response.put("evaluation", evaluationPayload(meta));
        response.put("forecasts", forecasts);
        return response;
    }

    public Map<String, Object> getModelStatus(Long requestedBranchId) {
        List<Branch> branches = accessControl.resolveBranches(requestedBranchId);
        List<Map<String, Object>> branchStatuses = new ArrayList<>();

        for (Branch branch : branches) {
            Long orgId = branch.getOrganization().getId();
            Long branchId = branch.getId();
            Optional<MlModelMetadata> approved = modelManagementService.getApprovedMetadata(orgId, branchId);
            Optional<MlModelMetadata> latest = modelManagementService.getLatestMetadata(orgId, branchId);
            ModelManagementService.LoadedModel loaded = modelManagementService.loadApprovedModel(orgId, branchId);
            SalesFeatureService.PreparedSalesDataset dataset =
                    featureService.prepareDatasetForBranch(branchId, LocalDate.now().minusDays(1));

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("branchId", branchId);
            item.put("branchName", branch.getName());
            item.put("organizationId", orgId);
            item.put("modelAvailable", loaded.isAvailable());
            item.put("dataSufficiency", dataSufficiencyPayload(dataset));
            item.put("approvedModel", approved.map(this::metadataSummary).orElse(null));
            item.put("latestRun", latest.map(this::metadataSummary).orElse(null));
            if (!loaded.isAvailable()) {
                item.put("unavailableReason", loaded.errorMessage());
            }
            branchStatuses.add(item);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("branches", branchStatuses);
        response.put("totalBranches", branches.size());
        return response;
    }

    public Map<String, Object> getModelMetrics(Long requestedBranchId) {
        List<Branch> branches = accessControl.resolveBranches(requestedBranchId);
        List<Map<String, Object>> metrics = new ArrayList<>();

        for (Branch branch : branches) {
            Long orgId = branch.getOrganization().getId();
            Long branchId = branch.getId();
            Optional<MlModelMetadata> target = modelManagementService.getApprovedMetadata(orgId, branchId)
                    .or(() -> modelManagementService.getLatestMetadata(orgId, branchId));

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("branchId", branchId);
            item.put("branchName", branch.getName());
            if (target.isPresent()) {
                MlModelMetadata meta = target.get();
                item.put("modelId", meta.getId());
                item.put("modelVersion", meta.getModelVersion());
                item.put("status", meta.getStatus().name());
                item.put("statusReason", meta.getStatusReason());
                item.put("algorithm", meta.getAlgorithm());
                item.put("evaluation", evaluationPayload(meta));
            } else {
                item.put("status", "NOT_TRAINED");
                item.put("evaluation", null);
            }
            metrics.add(item);
        }

        return Map.of("branches", metrics);
    }

    private Map<String, Object> unavailableResponse(Branch branch, MlModelMetadata meta,
                                                    String status, String message, int horizon) {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("available", false);
        res.put("scope", "BRANCH");
        res.put("status", status);
        res.put("message", message);
        res.put("predictionMethod", METHOD_UNAVAILABLE);
        res.put("horizonDays", horizon);
        if (branch != null) {
            res.put("branchId", branch.getId());
            res.put("branchName", branch.getName());
            res.put("organizationId", branch.getOrganization().getId());
        }
        if (meta != null) {
            res.put("modelId", meta.getId());
            res.put("modelVersion", meta.getModelVersion());
            res.put("algorithm", meta.getAlgorithm());
            res.put("featureSchemaVersion", meta.getFeatureSchemaVersion());
            res.put("trainingRecordCount", meta.getTrainingRecordCount());
            res.put("evaluation", evaluationPayload(meta));
        }
        res.put("forecasts", List.of());
        return res;
    }

    private Map<String, Object> dataSufficiencyPayload(SalesFeatureService.PreparedSalesDataset dataset) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("eligible", dataset.eligible());
        map.put("reason", dataset.reason());
        map.put("operationalDays", dataset.totalOperationalDays());
        map.put("nonZeroSalesDays", dataset.nonZeroSalesDays());
        map.put("featureRows", dataset.featureRows().size());
        map.put("historyStartDate", dataset.historyStartDate() != null ? dataset.historyStartDate().toString() : null);
        map.put("historyEndDate", dataset.historyEndDate() != null ? dataset.historyEndDate().toString() : null);
        return map;
    }

    private Map<String, Object> evaluationPayload(MlModelMetadata meta) {
        Map<String, Object> eval = new LinkedHashMap<>();
        eval.put("mae", meta.getMae());
        eval.put("rmse", meta.getRmse());
        eval.put("wape", meta.getWape());
        eval.put("forecastBias", meta.getForecastBias());
        eval.put("baselineMae", meta.getBaselineMae());
        eval.put("baselineRmse", meta.getBaselineRmse());
        eval.put("baselineWape", meta.getBaselineWape());
        eval.put("baselineMethod", meta.getBaselineMethod());
        eval.put("trainingStartDate", meta.getTrainingStartDate() != null ? meta.getTrainingStartDate().toString() : null);
        eval.put("trainingEndDate", meta.getTrainingEndDate() != null ? meta.getTrainingEndDate().toString() : null);
        eval.put("validationStartDate", meta.getValidationStartDate() != null ? meta.getValidationStartDate().toString() : null);
        eval.put("validationEndDate", meta.getValidationEndDate() != null ? meta.getValidationEndDate().toString() : null);
        eval.put("trainingRecordCount", meta.getTrainingRecordCount());
        eval.put("validationRecordCount", meta.getValidationRecordCount());
        eval.put("lastTrainedAt", meta.getLastTrainedAt() != null ? meta.getLastTrainedAt().toString() : null);
        return eval;
    }

    private Map<String, Object> metadataSummary(MlModelMetadata meta) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("modelId", meta.getId());
        map.put("modelVersion", meta.getModelVersion());
        map.put("status", meta.getStatus().name());
        map.put("statusReason", meta.getStatusReason());
        map.put("algorithm", meta.getAlgorithm());
        map.put("featureSchemaVersion", meta.getFeatureSchemaVersion());
        map.put("lastTrainedAt", meta.getLastTrainedAt() != null ? meta.getLastTrainedAt().toString() : null);
        map.put("evaluation", evaluationPayload(meta));
        return map;
    }
}
