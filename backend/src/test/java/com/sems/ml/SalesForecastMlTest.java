package com.sems.ml;

import com.sems.entity.Branch;
import com.sems.entity.MlModelMetadata;
import com.sems.entity.Organization;
import com.sems.entity.Sales;
import com.sems.entity.User;
import com.sems.repository.BranchRepository;
import com.sems.repository.MlModelMetadataRepository;
import com.sems.repository.SalesRepository;
import com.sems.security.AccessControlService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SalesForecastMlTest {

    @TempDir
    Path tempDir;

    @Mock
    private SalesRepository salesRepository;
    @Mock
    private MlModelMetadataRepository metadataRepository;
    @Mock
    private BranchRepository branchRepository;
    @Mock
    private AccessControlService accessControl;

    private SalesForecastProperties properties;
    private SalesFeatureService featureService;
    private ModelManagementService modelManagementService;
    private SalesTrainingService trainingService;
    private SalesPredictionService predictionService;

    private Organization org1;
    private Branch branch1;

    @BeforeEach
    void setUp() {
        properties = new SalesForecastProperties();
        properties.setStorageDir(tempDir.toString());

        featureService = new SalesFeatureService(salesRepository, properties);
        modelManagementService = new ModelManagementService(metadataRepository, properties);
        trainingService = new SalesTrainingService(
                accessControl, branchRepository, featureService, modelManagementService, properties);
        predictionService = new SalesPredictionService(
                accessControl, featureService, modelManagementService);

        org1 = new Organization();
        org1.setId(1L);
        org1.setName("Org One");

        branch1 = new Branch();
        branch1.setId(10L);
        branch1.setName("Main Branch");
        branch1.setOrganization(org1);
    }

    private List<Sales> buildSeasonalSales(Branch branch, int days, LocalDate endDate) {
        List<Sales> list = new ArrayList<>();
        LocalDate start = endDate.minusDays(days - 1L);
        for (int i = 0; i < days; i++) {
            LocalDate d = start.plusDays(i);
            DayOfWeek dow = d.getDayOfWeek();
            double base = switch (dow) {
                case SATURDAY -> 18000.0;
                case SUNDAY -> 20000.0;
                case FRIDAY -> 14000.0;
                default -> 10000.0;
            };
            // Deterministic slight upward trend + weekday cycle
            double amount = base + (i * 25.0);
            Sales s1 = new Sales();
            s1.setBranch(branch);
            s1.setSaleDate(d);
            s1.setQuantity(BigDecimal.valueOf(5));
            s1.setAmount(BigDecimal.valueOf(amount * 0.6));

            Sales s2 = new Sales();
            s2.setBranch(branch);
            s2.setSaleDate(d);
            s2.setQuantity(BigDecimal.valueOf(3));
            s2.setAmount(BigDecimal.valueOf(amount * 0.4));

            list.add(s1);
            list.add(s2);
        }
        return list;
    }

    @Test
    void featurePreparation_aggregatesAndZeroFillsOperationalDaysWithoutLeakage() {
        LocalDate end = LocalDate.now().minusDays(1);
        LocalDate start = end.minusDays(49);
        List<Sales> sales = new ArrayList<>();

        // Populate 40 days of sales, leaving specific days with 0 sales
        for (int i = 0; i < 50; i++) {
            LocalDate d = start.plusDays(i);
            if (i == 35) continue; // Genuine zero-sales operational day
            Sales s = new Sales();
            s.setBranch(branch1);
            s.setSaleDate(d);
            s.setQuantity(BigDecimal.ONE);
            s.setAmount(BigDecimal.valueOf(1000 + i * 10));
            sales.add(s);
        }
        when(salesRepository.findByBranchId(10L)).thenReturn(sales);

        SalesFeatureService.PreparedSalesDataset prepared =
                featureService.prepareDatasetForBranch(10L, end);

        assertTrue(prepared.eligible());
        assertEquals(50, prepared.totalOperationalDays());
        assertEquals(49, prepared.nonZeroSalesDays());
        assertEquals(20, prepared.featureRows().size()); // 50 - 30 warmup

        // Verify zero-sales day is present and its prev1dRevenue matches day 34 (1000 + 34*10 = 1340)
        SalesFeatureService.DailyFeatureRow zeroDayRow = prepared.featureRows().stream()
                .filter(r -> r.date().equals(start.plusDays(35)))
                .findFirst()
                .orElseThrow();
        assertEquals(0.0, zeroDayRow.targetRevenue(), 0.001);
        assertEquals(1340.0, zeroDayRow.prev1dRevenue(), 0.001);
    }

    @Test
    void eligibilityCheck_rejectsInsufficientHistory() {
        LocalDate end = LocalDate.now().minusDays(1);
        List<Sales> shortSales = buildSeasonalSales(branch1, 20, end);
        when(salesRepository.findByBranchId(10L)).thenReturn(shortSales);

        SalesFeatureService.PreparedSalesDataset prepared =
                featureService.prepareDatasetForBranch(10L, end);

        assertFalse(prepared.eligible());
        assertTrue(prepared.reason().contains("Insufficient history"));
    }

    @Test
    void trainEvaluatePersistReloadAndPredict_endToEndWithTribuo() throws Exception {
        LocalDate end = LocalDate.now().minusDays(1);
        List<Sales> sales = buildSeasonalSales(branch1, 90, end);
        when(salesRepository.findByBranchId(10L)).thenReturn(sales);

        List<MlModelMetadata> savedMetadataStore = new ArrayList<>();
        when(metadataRepository.findTopByOrganizationIdAndBranchIdAndModelTypeOrderByModelVersionDesc(
                1L, 10L, ModelManagementService.MODEL_TYPE_SALES_FORECAST))
                .thenAnswer(inv -> savedMetadataStore.stream()
                        .max(Comparator.comparingInt(MlModelMetadata::getModelVersion)));
        when(metadataRepository.findByOrganizationIdAndBranchIdAndModelTypeOrderByModelVersionDesc(
                1L, 10L, ModelManagementService.MODEL_TYPE_SALES_FORECAST))
                .thenAnswer(inv -> savedMetadataStore.stream()
                        .sorted(Comparator.comparingInt(MlModelMetadata::getModelVersion).reversed())
                        .toList());
        when(metadataRepository.findTopByOrganizationIdAndBranchIdAndModelTypeAndStatusOrderByModelVersionDesc(
                1L, 10L, ModelManagementService.MODEL_TYPE_SALES_FORECAST, MlModelMetadata.ModelStatus.APPROVED))
                .thenAnswer(inv -> savedMetadataStore.stream()
                        .filter(m -> m.getStatus() == MlModelMetadata.ModelStatus.APPROVED)
                        .max(Comparator.comparingInt(MlModelMetadata::getModelVersion)));
        when(metadataRepository.save(any(MlModelMetadata.class))).thenAnswer(inv -> {
            MlModelMetadata m = inv.getArgument(0);
            if (m.getId() == null) {
                m.setId((long) (savedMetadataStore.size() + 1));
            }
            savedMetadataStore.removeIf(existing -> Objects.equals(existing.getId(), m.getId()));
            savedMetadataStore.add(m);
            return m;
        });

        SalesTrainingService.TrainingResult result =
                trainingService.trainBranchInternal(1L, 10L, "Main Branch");

        assertTrue(result.trained());
        assertTrue(result.promoted(), "Random Forest should beat 7-day average on seasonal data: " + result.message());
        assertEquals("APPROVED", result.status());
        assertEquals(1, result.modelVersion());
        assertNotNull(result.modelMetrics());
        assertNotNull(result.baselineMetrics());
        System.out.printf("TRIBUO_EVAL_METRICS: train=%d val=%d RF(MAE=%s, RMSE=%s, WAPE=%s%%, Bias=%s) Baseline(MAE=%s, RMSE=%s, WAPE=%s%%)%n",
                result.trainingRecordCount(), result.validationRecordCount(),
                result.modelMetrics().mae(), result.modelMetrics().rmse(), result.modelMetrics().wape(), result.modelMetrics().forecastBias(),
                result.baselineMetrics().mae(), result.baselineMetrics().rmse(), result.baselineMetrics().wape());
        assertTrue(result.modelMetrics().rmse().compareTo(result.baselineMetrics().rmse()) <= 0);

        MlModelMetadata approved = savedMetadataStore.get(0);
        Path artifact = Path.of(approved.getArtifactPath());
        assertTrue(Files.exists(artifact), "Protobuf .tribuo artifact should exist on disk");
        assertTrue(approved.getTrainingEndDate().isBefore(approved.getValidationStartDate()),
                "Chronological split must keep training strictly before validation");

        // Simulate backend restart by evicting in-memory model cache and reloading from Protobuf file
        modelManagementService.evictCache();
        when(accessControl.resolveBranches(10L)).thenReturn(List.of(branch1));

        Map<String, Object> forecast = predictionService.getSalesForecast(10L, 7);
        assertEquals(Boolean.TRUE, forecast.get("available"));
        assertEquals(SalesPredictionService.METHOD_TRIBUO_RF, forecast.get("predictionMethod"));
        assertEquals(1, forecast.get("modelVersion"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> days = (List<Map<String, Object>>) forecast.get("forecasts");
        assertEquals(7, days.size());
        for (Map<String, Object> day : days) {
            BigDecimal pred = (BigDecimal) day.get("predictedRevenue");
            assertTrue(pred.compareTo(BigDecimal.ZERO) > 0);
        }
    }

    @Test
    void missingOrCorruptArtifact_handledSafelyWithoutFakePredictions() throws Exception {
        MlModelMetadata meta = new MlModelMetadata();
        meta.setId(99L);
        meta.setOrganizationId(1L);
        meta.setBranchId(10L);
        meta.setModelType(ModelManagementService.MODEL_TYPE_SALES_FORECAST);
        meta.setModelVersion(1);
        meta.setStatus(MlModelMetadata.ModelStatus.APPROVED);
        meta.setFeatureSchemaVersion(SalesFeatureService.FEATURE_SCHEMA_VERSION);
        meta.setArtifactPath(tempDir.resolve("nonexistent.tribuo").toString());

        when(metadataRepository.findTopByOrganizationIdAndBranchIdAndModelTypeAndStatusOrderByModelVersionDesc(
                1L, 10L, ModelManagementService.MODEL_TYPE_SALES_FORECAST, MlModelMetadata.ModelStatus.APPROVED))
                .thenReturn(Optional.of(meta));

        ModelManagementService.LoadedModel missing = modelManagementService.loadApprovedModel(1L, 10L);
        assertFalse(missing.isAvailable());
        assertTrue(missing.errorMessage().contains("missing"));

        // Corrupt file
        Path corruptPath = tempDir.resolve("corrupt.tribuo");
        Files.writeString(corruptPath, "not-a-protobuf-model");
        meta.setArtifactPath(corruptPath.toString());

        ModelManagementService.LoadedModel corrupt = modelManagementService.loadApprovedModel(1L, 10L);
        assertFalse(corrupt.isAvailable());
        assertNotNull(corrupt.errorMessage());
    }

    @Test
    void trainForOwner_rejectsNonOwnerRole() {
        User adminUser = new User();
        adminUser.setId(5L);
        adminUser.setRole(User.Role.ADMIN);
        AccessControlService.Actor adminActor = new AccessControlService.Actor(
                adminUser, org1, branch1, null, null);
        when(accessControl.current()).thenReturn(adminActor);

        assertThrows(AccessDeniedException.class, () -> trainingService.trainForOwner(10L));
    }

    @Test
    void trainingFailure_recordsFailedStatusAndReleasesLock() {
        when(salesRepository.findByBranchId(10L)).thenThrow(new RuntimeException("Simulated DB timeout"));
        when(metadataRepository.findTopByOrganizationIdAndBranchIdAndModelTypeOrderByModelVersionDesc(
                1L, 10L, ModelManagementService.MODEL_TYPE_SALES_FORECAST)).thenReturn(Optional.empty());

        SalesTrainingService.TrainingResult failed =
                trainingService.trainBranchInternal(1L, 10L, "Main Branch");

        assertFalse(failed.trained());
        assertEquals("FAILED", failed.status());
        assertTrue(failed.message().contains("Simulated DB timeout"));

        // Verify lock was released so a subsequent run can proceed
        doReturn(List.of()).when(salesRepository).findByBranchId(10L);
        SalesTrainingService.TrainingResult second =
                trainingService.trainBranchInternal(1L, 10L, "Main Branch");
        assertEquals("INSUFFICIENT_DATA", second.status());
    }
}
