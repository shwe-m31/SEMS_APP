package com.sems.ml;

import com.sems.entity.MlModelMetadata;
import com.sems.repository.MlModelMetadataRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.tribuo.Model;
import org.tribuo.regression.Regressor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages Tribuo model persistence on disk (Protobuf) and metadata lifecycle in MySQL.
 */
@Service
public class ModelManagementService {

    private static final Logger log = LoggerFactory.getLogger(ModelManagementService.class);

    public static final String MODEL_TYPE_SALES_FORECAST = "SALES_FORECAST";
    public static final String ALGORITHM_RANDOM_FOREST = "RANDOM_FOREST_REGRESSION";

    private final MlModelMetadataRepository metadataRepository;
    private final SalesForecastProperties properties;
    private final Map<Long, Model<Regressor>> modelCache = new ConcurrentHashMap<>();

    public ModelManagementService(MlModelMetadataRepository metadataRepository,
                                  SalesForecastProperties properties) {
        this.metadataRepository = metadataRepository;
        this.properties = properties;
    }

    public record LoadedModel(MlModelMetadata metadata, Model<Regressor> model, String errorMessage) {
        public boolean isAvailable() {
            return metadata != null && model != null;
        }
    }

    public int nextVersion(Long organizationId, Long branchId, String modelType) {
        return metadataRepository
                .findTopByOrganizationIdAndBranchIdAndModelTypeOrderByModelVersionDesc(
                        organizationId, branchId, modelType)
                .map(m -> m.getModelVersion() + 1)
                .orElse(1);
    }

    public Path resolveArtifactPath(Long organizationId, Long branchId, int version) {
        Path base = Paths.get(properties.getStorageDir()).toAbsolutePath().normalize();
        return base.resolve("sales-forecast")
                .resolve("organization-" + organizationId)
                .resolve("branch-" + branchId)
                .resolve("model-v" + version + ".tribuo");
    }

    /**
     * Persists a newly approved Tribuo model using Protobuf serialization, archives any
     * previously approved model for the same branch, and saves metadata.
     */
    @Transactional
    public MlModelMetadata saveApprovedModel(Model<Regressor> model, MlModelMetadata metadata) throws IOException {
        Path artifactPath = resolveArtifactPath(
                metadata.getOrganizationId(),
                metadata.getBranchId(),
                metadata.getModelVersion()
        );
        Files.createDirectories(artifactPath.getParent());
        model.serializeToFile(artifactPath);

        // Archive previous approved models for rollback safety (keep their artifacts on disk)
        List<MlModelMetadata> existing = metadataRepository
                .findByOrganizationIdAndBranchIdAndModelTypeOrderByModelVersionDesc(
                        metadata.getOrganizationId(), metadata.getBranchId(), metadata.getModelType());
        for (MlModelMetadata prev : existing) {
            if (prev.getStatus() == MlModelMetadata.ModelStatus.APPROVED) {
                prev.setStatus(MlModelMetadata.ModelStatus.ARCHIVED);
                metadataRepository.save(prev);
                modelCache.remove(prev.getId());
            }
        }

        metadata.setArtifactPath(artifactPath.toString());
        metadata.setStatus(MlModelMetadata.ModelStatus.APPROVED);
        MlModelMetadata saved = metadataRepository.save(metadata);
        modelCache.put(saved.getId(), model);
        log.info("Promoted Tribuo sales forecast model v{} for org={}, branch={} at {}",
                saved.getModelVersion(), saved.getOrganizationId(), saved.getBranchId(), artifactPath);
        return saved;
    }

    @Transactional
    public MlModelMetadata saveNonPromotedMetadata(MlModelMetadata metadata) {
        return metadataRepository.save(metadata);
    }

    public Optional<MlModelMetadata> getApprovedMetadata(Long organizationId, Long branchId) {
        return metadataRepository.findTopByOrganizationIdAndBranchIdAndModelTypeAndStatusOrderByModelVersionDesc(
                organizationId, branchId, MODEL_TYPE_SALES_FORECAST, MlModelMetadata.ModelStatus.APPROVED);
    }

    public Optional<MlModelMetadata> getLatestMetadata(Long organizationId, Long branchId) {
        return metadataRepository.findTopByOrganizationIdAndBranchIdAndModelTypeOrderByModelVersionDesc(
                organizationId, branchId, MODEL_TYPE_SALES_FORECAST);
    }

    /**
     * Loads the currently approved Tribuo model for a branch from cache or Protobuf file.
     * Never throws for missing or incompatible artifacts; reports unavailability cleanly.
     */
    public LoadedModel loadApprovedModel(Long organizationId, Long branchId) {
        Optional<MlModelMetadata> approvedOpt = getApprovedMetadata(organizationId, branchId);
        if (approvedOpt.isEmpty()) {
            return new LoadedModel(null, null, "No approved ML model exists for this branch yet.");
        }

        MlModelMetadata metadata = approvedOpt.get();
        if (!SalesFeatureService.FEATURE_SCHEMA_VERSION.equals(metadata.getFeatureSchemaVersion())) {
            String msg = "Approved model v" + metadata.getModelVersion()
                    + " uses incompatible feature schema " + metadata.getFeatureSchemaVersion()
                    + " (expected " + SalesFeatureService.FEATURE_SCHEMA_VERSION + ").";
            log.warn(msg);
            return new LoadedModel(metadata, null, msg);
        }

        Model<Regressor> cached = modelCache.get(metadata.getId());
        if (cached != null) {
            return new LoadedModel(metadata, cached, null);
        }

        if (metadata.getArtifactPath() == null || metadata.getArtifactPath().isBlank()) {
            return new LoadedModel(metadata, null, "Model artifact path is missing in metadata.");
        }

        Path path = Paths.get(metadata.getArtifactPath());
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            String msg = "Model artifact file is missing at " + path;
            log.warn(msg);
            return new LoadedModel(metadata, null, msg);
        }

        try {
            Model<?> rawModel = Model.deserializeFromFile(path);
            if (!rawModel.validate(Regressor.class)) {
                String msg = "Deserialized model at " + path + " is not a valid Regression model.";
                log.warn(msg);
                return new LoadedModel(metadata, null, msg);
            }
            Model<Regressor> typedModel = rawModel.castModel(Regressor.class);
            modelCache.put(metadata.getId(), typedModel);
            return new LoadedModel(metadata, typedModel, null);
        } catch (Exception ex) {
            String msg = "Failed to load Tribuo model artifact from " + path + ": " + ex.getMessage();
            log.error(msg, ex);
            return new LoadedModel(metadata, null, msg);
        }
    }

    public void evictCache() {
        modelCache.clear();
    }
}
