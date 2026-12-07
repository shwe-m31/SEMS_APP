package com.sems.ml;

import com.sems.entity.Branch;
import com.sems.entity.MlModelMetadata;
import com.sems.repository.BranchRepository;
import com.sems.security.AccessControlService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.tribuo.Example;
import org.tribuo.Model;
import org.tribuo.MutableDataset;
import org.tribuo.Prediction;
import org.tribuo.common.tree.RandomForestTrainer;
import org.tribuo.provenance.SimpleDataSourceProvenance;
import org.tribuo.regression.RegressionFactory;
import org.tribuo.regression.Regressor;
import org.tribuo.regression.ensemble.AveragingCombiner;
import org.tribuo.regression.rtree.CARTRegressionTrainer;
import org.tribuo.regression.rtree.impurity.MeanSquaredError;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Trains, evaluates, and promotes/rejects Tribuo Random Forest Regression models
 * for branch-level daily sales forecasting.
 */
@Service
public class SalesTrainingService {

    private static final Logger log = LoggerFactory.getLogger(SalesTrainingService.class);
    private static final String BASELINE_METHOD = "7-Day Moving Average Baseline";

    private final AccessControlService accessControl;
    private final BranchRepository branchRepository;
    private final SalesFeatureService featureService;
    private final ModelManagementService modelManagementService;
    private final SalesForecastProperties properties;

    private final Map<Long, AtomicBoolean> activeBranchTraining = new ConcurrentHashMap<>();

    public SalesTrainingService(AccessControlService accessControl,
                                BranchRepository branchRepository,
                                SalesFeatureService featureService,
                                ModelManagementService modelManagementService,
                                SalesForecastProperties properties) {
        this.accessControl = accessControl;
        this.branchRepository = branchRepository;
        this.featureService = featureService;
        this.modelManagementService = modelManagementService;
        this.properties = properties;
    }

    public record EvaluationMetrics(
            BigDecimal mae,
            BigDecimal rmse,
            BigDecimal wape,
            BigDecimal forecastBias
    ) {}

    public record TrainingResult(
            boolean trained,
            boolean promoted,
            String status,
            String message,
            Long organizationId,
            Long branchId,
            String branchName,
            Integer modelVersion,
            Integer trainingRecordCount,
            Integer validationRecordCount,
            EvaluationMetrics modelMetrics,
            EvaluationMetrics baselineMetrics
    ) {}

    /**
     * Authorized training entrypoint for OWNERs.
     */
    public List<TrainingResult> trainForOwner(Long requestedBranchId) {
        AccessControlService.Actor actor = accessControl.current();
        if (!actor.isOwner()) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Only organization owners can trigger ML model training.");
        }
        List<Branch> branches = accessControl.resolveBranches(requestedBranchId);
        List<TrainingResult> results = new ArrayList<>();
        for (Branch branch : branches) {
            results.add(trainBranchInternal(branch.getOrganization().getId(), branch.getId(), branch.getName()));
        }
        return results;
    }

    /**
     * Internal training method used by both authorized owner requests and the scheduled job.
     * Guarded against concurrent duplicate runs per branch.
     */
    public TrainingResult trainBranchInternal(Long organizationId, Long branchId, String branchName) {
        AtomicBoolean lock = activeBranchTraining.computeIfAbsent(branchId, id -> new AtomicBoolean(false));
        if (!lock.compareAndSet(false, true)) {
            return new TrainingResult(
                    false, false, "TRAINING_IN_PROGRESS",
                    "Training is already running for branch " + branchName + ".",
                    organizationId, branchId, branchName, null, 0, 0, null, null
            );
        }

        try {
            if (branchName == null) {
                branchName = branchRepository.findById(branchId).map(Branch::getName).orElse("Branch #" + branchId);
            }

            // Exclude incomplete current day so training only observes completed calendar days.
            LocalDate cutoffDate = LocalDate.now().minusDays(1);
            SalesFeatureService.PreparedSalesDataset prepared =
                    featureService.prepareDatasetForBranch(branchId, cutoffDate);

            int nextVersion = modelManagementService.nextVersion(
                    organizationId, branchId, ModelManagementService.MODEL_TYPE_SALES_FORECAST);

            if (!prepared.eligible()) {
                MlModelMetadata meta = baseMetadata(organizationId, branchId, nextVersion);
                meta.setTrainingStartDate(prepared.historyStartDate());
                meta.setTrainingEndDate(prepared.historyEndDate());
                meta.setTrainingRecordCount(prepared.featureRows().size());
                meta.setValidationRecordCount(0);
                meta.setStatus(MlModelMetadata.ModelStatus.INSUFFICIENT_DATA);
                meta.setStatusReason(prepared.reason());
                meta.setLastTrainedAt(LocalDateTime.now());
                modelManagementService.saveNonPromotedMetadata(meta);

                return new TrainingResult(
                        false, false, MlModelMetadata.ModelStatus.INSUFFICIENT_DATA.name(),
                        prepared.reason(),
                        organizationId, branchId, branchName, null,
                        prepared.featureRows().size(), 0, null, null
                );
            }

            List<SalesFeatureService.DailyFeatureRow> rows = prepared.featureRows();
            SalesForecastProperties.SalesForecast cfg = properties.getSalesForecast();

            int valCount = Math.max(cfg.getMinValidationSamples(),
                    (int) Math.round(rows.size() * cfg.getValidationRatio()));
            if (rows.size() - valCount < cfg.getMinTrainingSamples()) {
                valCount = Math.max(1, rows.size() - cfg.getMinTrainingSamples());
            }
            int trainCount = rows.size() - valCount;

            List<SalesFeatureService.DailyFeatureRow> trainRows = rows.subList(0, trainCount);
            List<SalesFeatureService.DailyFeatureRow> valRows = rows.subList(trainCount, rows.size());

            RegressionFactory factory = new RegressionFactory();
            List<Example<Regressor>> trainExamples = trainRows.stream()
                    .map(SalesFeatureService.DailyFeatureRow::toTribuoExample)
                    .toList();

            SimpleDataSourceProvenance provenance = new SimpleDataSourceProvenance(
                    "SEMS branch " + branchId + " daily sales", factory);
            MutableDataset<Regressor> trainDataset = new MutableDataset<>(trainExamples, provenance, factory);

            CARTRegressionTrainer treeTrainer = new CARTRegressionTrainer(
                    cfg.getMaxDepth(),
                    cfg.getMinChildWeight(),
                    0.0f,
                    cfg.getFeatureSubsampleFraction(),
                    false,
                    new MeanSquaredError(),
                    cfg.getSeed()
            );
            RandomForestTrainer<Regressor> rfTrainer = new RandomForestTrainer<>(
                    treeTrainer,
                    new AveragingCombiner(),
                    cfg.getNumTrees(),
                    cfg.getSeed()
            );

            Model<Regressor> model = rfTrainer.train(trainDataset);

            double[] actuals = new double[valRows.size()];
            double[] rfPreds = new double[valRows.size()];
            double[] baselinePreds = new double[valRows.size()];

            for (int i = 0; i < valRows.size(); i++) {
                SalesFeatureService.DailyFeatureRow row = valRows.get(i);
                actuals[i] = row.targetRevenue();
                Prediction<Regressor> prediction = model.predict(row.toPredictionExample());
                double predictedVal = prediction.getOutput().getValues()[0];
                rfPreds[i] = Math.max(0.0, predictedVal);
                baselinePreds[i] = Math.max(0.0, row.prev7dAvgRevenue());
            }

            EvaluationMetrics rfMetrics = computeMetrics(actuals, rfPreds);
            EvaluationMetrics baselineMetrics = computeMetrics(actuals, baselinePreds);

            boolean beatsOrMatchesBaseline =
                    rfMetrics.rmse().compareTo(baselineMetrics.rmse()) <= 0
                            && rfMetrics.mae().compareTo(baselineMetrics.mae().multiply(BigDecimal.valueOf(1.05))) <= 0;

            MlModelMetadata meta = baseMetadata(organizationId, branchId, nextVersion);
            meta.setTrainingStartDate(trainRows.get(0).date());
            meta.setTrainingEndDate(trainRows.get(trainRows.size() - 1).date());
            meta.setValidationStartDate(valRows.get(0).date());
            meta.setValidationEndDate(valRows.get(valRows.size() - 1).date());
            meta.setTrainingRecordCount(trainRows.size());
            meta.setValidationRecordCount(valRows.size());
            meta.setMae(rfMetrics.mae());
            meta.setRmse(rfMetrics.rmse());
            meta.setWape(rfMetrics.wape());
            meta.setForecastBias(rfMetrics.forecastBias());
            meta.setBaselineMae(baselineMetrics.mae());
            meta.setBaselineRmse(baselineMetrics.rmse());
            meta.setBaselineWape(baselineMetrics.wape());
            meta.setBaselineMethod(BASELINE_METHOD);
            meta.setLastTrainedAt(LocalDateTime.now());

            if (beatsOrMatchesBaseline) {
                meta.setStatusReason("Promoted: Tribuo Random Forest outperformed or matched the " + BASELINE_METHOD
                        + " on unseen chronological validation data (RMSE " + rfMetrics.rmse()
                        + " vs baseline " + baselineMetrics.rmse() + ").");
                MlModelMetadata saved = modelManagementService.saveApprovedModel(model, meta);
                return new TrainingResult(
                        true, true, MlModelMetadata.ModelStatus.APPROVED.name(),
                        saved.getStatusReason(),
                        organizationId, branchId, branchName, saved.getModelVersion(),
                        trainRows.size(), valRows.size(), rfMetrics, baselineMetrics
                );
            } else {
                meta.setStatus(MlModelMetadata.ModelStatus.REJECTED);
                meta.setStatusReason("Not promoted: Tribuo Random Forest did not outperform the " + BASELINE_METHOD
                        + " on validation data (RMSE " + rfMetrics.rmse()
                        + " vs baseline " + baselineMetrics.rmse()
                        + ", MAE " + rfMetrics.mae() + " vs baseline " + baselineMetrics.mae()
                        + "). Retaining previous approved model or statistical fallback.");
                modelManagementService.saveNonPromotedMetadata(meta);
                log.info("Rejected Tribuo sales model v{} for org={}, branch={}: {}",
                        nextVersion, organizationId, branchId, meta.getStatusReason());
                return new TrainingResult(
                        true, false, MlModelMetadata.ModelStatus.REJECTED.name(),
                        meta.getStatusReason(),
                        organizationId, branchId, branchName, nextVersion,
                        trainRows.size(), valRows.size(), rfMetrics, baselineMetrics
                );
            }
        } catch (Exception ex) {
            log.error("Sales ML training failed for org={}, branch={}: {}", organizationId, branchId, ex.getMessage(), ex);
            try {
                int nextVersion = modelManagementService.nextVersion(
                        organizationId, branchId, ModelManagementService.MODEL_TYPE_SALES_FORECAST);
                MlModelMetadata failedMeta = baseMetadata(organizationId, branchId, nextVersion);
                failedMeta.setStatus(MlModelMetadata.ModelStatus.FAILED);
                failedMeta.setStatusReason("Training error: " + ex.getMessage());
                failedMeta.setLastTrainedAt(LocalDateTime.now());
                modelManagementService.saveNonPromotedMetadata(failedMeta);
            } catch (Exception nested) {
                log.warn("Could not persist FAILED metadata for branch {}: {}", branchId, nested.getMessage());
            }
            return new TrainingResult(
                    false, false, MlModelMetadata.ModelStatus.FAILED.name(),
                    "Training failed safely without affecting existing predictions: " + ex.getMessage(),
                    organizationId, branchId, branchName, null, 0, 0, null, null
            );
        } finally {
            lock.set(false);
        }
    }

    public EvaluationMetrics computeMetrics(double[] actuals, double[] predictions) {
        int n = actuals.length;
        if (n == 0) {
            return new EvaluationMetrics(BigDecimal.ZERO, BigDecimal.ZERO, null, BigDecimal.ZERO);
        }
        double sumAbsErr = 0.0;
        double sumSqErr = 0.0;
        double sumErr = 0.0;
        double sumActual = 0.0;

        for (int i = 0; i < n; i++) {
            double err = predictions[i] - actuals[i];
            sumAbsErr += Math.abs(err);
            sumSqErr += err * err;
            sumErr += err;
            sumActual += Math.abs(actuals[i]);
        }

        BigDecimal mae = BigDecimal.valueOf(sumAbsErr / n).setScale(2, RoundingMode.HALF_UP);
        BigDecimal rmse = BigDecimal.valueOf(Math.sqrt(sumSqErr / n)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal bias = BigDecimal.valueOf(sumErr / n).setScale(2, RoundingMode.HALF_UP);
        BigDecimal wape = sumActual > 0.0
                ? BigDecimal.valueOf((sumAbsErr / sumActual) * 100.0).setScale(2, RoundingMode.HALF_UP)
                : null;

        return new EvaluationMetrics(mae, rmse, wape, bias);
    }

    private MlModelMetadata baseMetadata(Long organizationId, Long branchId, int version) {
        MlModelMetadata meta = new MlModelMetadata();
        meta.setOrganizationId(organizationId);
        meta.setBranchId(branchId);
        meta.setModelScope(MlModelMetadata.ModelScope.BRANCH);
        meta.setModelType(ModelManagementService.MODEL_TYPE_SALES_FORECAST);
        meta.setAlgorithm(ModelManagementService.ALGORITHM_RANDOM_FOREST);
        meta.setModelVersion(version);
        meta.setFeatureSchemaVersion(SalesFeatureService.FEATURE_SCHEMA_VERSION);
        return meta;
    }
}
