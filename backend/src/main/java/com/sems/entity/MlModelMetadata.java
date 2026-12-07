package com.sems.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
    name = "ml_model_metadata",
    indexes = {
        @Index(name = "idx_ml_model_org_branch_type_status", columnList = "organization_id, branch_id, model_type, status"),
        @Index(name = "idx_ml_model_org_branch_version", columnList = "organization_id, branch_id, model_type, model_version")
    }
)
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MlModelMetadata {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "organization_id", nullable = false)
    private Long organizationId;

    @Column(name = "branch_id")
    private Long branchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "model_scope", nullable = false, length = 32)
    private ModelScope modelScope;

    @Column(name = "model_type", nullable = false, length = 64)
    private String modelType;

    @Column(name = "algorithm", nullable = false, length = 64)
    private String algorithm;

    @Column(name = "model_version", nullable = false)
    private Integer modelVersion;

    @Column(name = "artifact_path", length = 512)
    private String artifactPath;

    @Column(name = "training_start_date")
    private LocalDate trainingStartDate;

    @Column(name = "training_end_date")
    private LocalDate trainingEndDate;

    @Column(name = "validation_start_date")
    private LocalDate validationStartDate;

    @Column(name = "validation_end_date")
    private LocalDate validationEndDate;

    @Column(name = "training_record_count")
    private Integer trainingRecordCount;

    @Column(name = "validation_record_count")
    private Integer validationRecordCount;

    @Column(name = "mae", precision = 14, scale = 4)
    private BigDecimal mae;

    @Column(name = "rmse", precision = 14, scale = 4)
    private BigDecimal rmse;

    @Column(name = "wape", precision = 10, scale = 4)
    private BigDecimal wape;

    @Column(name = "forecast_bias", precision = 14, scale = 4)
    private BigDecimal forecastBias;

    @Column(name = "baseline_mae", precision = 14, scale = 4)
    private BigDecimal baselineMae;

    @Column(name = "baseline_rmse", precision = 14, scale = 4)
    private BigDecimal baselineRmse;

    @Column(name = "baseline_wape", precision = 10, scale = 4)
    private BigDecimal baselineWape;

    @Column(name = "baseline_method", length = 128)
    private String baselineMethod;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private ModelStatus status;

    @Column(name = "status_reason", columnDefinition = "TEXT")
    private String statusReason;

    @Column(name = "feature_schema_version", nullable = false, length = 32)
    private String featureSchemaVersion;

    @Column(name = "last_trained_at")
    private LocalDateTime lastTrainedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    public enum ModelScope {
        BRANCH, ORGANIZATION
    }

    public enum ModelStatus {
        APPROVED, REJECTED, ARCHIVED, FAILED, INSUFFICIENT_DATA
    }
}
